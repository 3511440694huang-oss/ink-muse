package com.inkspire.muse.llm

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API Key 的加密存储（proposal-llm §6.1）。
 *
 * - AES/GCM/NoPadding，密钥在 AndroidKeyStore 里生成（alias `muse.llm.master`），永不导出；
 * - 落盘值格式 `v1:<base64(iv ‖ ciphertext)>`，GCM 自带认证，密文被改会抛 AEADBadTagException；
 * - 密钥库不可用（少数老机型 / 克隆 ROM）时 [isAvailable] 返回 false，调用方退回「本次会话内存」，
 *   并在 UI 明示「Key 不会被保存」，**绝不降级成明文落盘**。
 */
object SecretVault {

    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "muse.llm.master"
    private const val PREF = "muse_secrets"
    private const val PREFIX = "v1:"
    private const val IV_LEN = 12
    private const val TAG_BITS = 128

    private var prefs: SharedPreferences? = null
    private var available: Boolean? = null
    /** 进程内明文缓存：Keystore 解密是 Binder IPC，列表里每行都解一次会掉帧。 */
    private val cache = HashMap<String, String>()

    fun install(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        available = probe()
    }

    fun isAvailable(): Boolean {
        if (available == null) available = probe()
        return available == true
    }

    fun put(id: String, raw: String): Boolean {
        val p = prefs ?: return false
        if (raw.isBlank()) {
            p.edit().remove(id).apply()
            cache.remove(id)
            return true
        }
        val enc = encrypt(raw) ?: return false
        p.edit().putString(id, enc).apply()
        cache[id] = raw
        return true
    }

    fun get(id: String): String? {
        cache[id]?.let { return it }
        val p = prefs ?: return null
        val v = p.getString(id, null) ?: return null
        if (!v.startsWith(PREFIX)) return null
        val plain = decrypt(v) ?: return null
        cache[id] = plain
        return plain
    }

    fun delete(id: String) {
        cache.remove(id)
        prefs?.edit()?.remove(id)?.apply()
    }

    // ------------------------------------------------------------ 内部

    private fun probe(): Boolean = try {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        val key = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: createKey()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key)
        c.doFinal("ping".toByteArray())
        true
    } catch (t: Throwable) {
        false
    }

    private fun createKey(): SecretKey {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun key(): SecretKey? = try {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    } catch (t: Throwable) {
        null
    }

    private fun encrypt(raw: String): String? = try {
        val k = key() ?: createKey()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, k)
        val iv = c.iv
        val body = c.doFinal(raw.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(iv.size + body.size)
        System.arraycopy(iv, 0, packed, 0, iv.size)
        System.arraycopy(body, 0, packed, iv.size, body.size)
        PREFIX + Base64.encodeToString(packed, Base64.NO_WRAP)
    } catch (t: Throwable) {
        null
    }

    private fun decrypt(stored: String): String? {
        return try {
            val k = key()
            if (k == null) {
                null
            } else {
                val packed = Base64.decode(stored.substring(PREFIX.length), Base64.NO_WRAP)
                if (packed.size <= IV_LEN) {
                    null
                } else {
                    val iv = packed.copyOfRange(0, IV_LEN)
                    val body = packed.copyOfRange(IV_LEN, packed.size)
                    val c = Cipher.getInstance("AES/GCM/NoPadding")
                    c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(TAG_BITS, iv))
                    String(c.doFinal(body), Charsets.UTF_8)
                }
            }
        } catch (t: Throwable) {
            null
        }
    }
}
