package com.inkspire.muse

import android.app.Application
import com.inkspire.muse.data.ProviderStore
import com.inkspire.muse.data.Repo
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.llm.AppContext
import com.inkspire.muse.llm.SecretVault
import com.inkspire.muse.widget.WidgetSync

class MuseApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SettingsStore.init(this)
        AppContext.install(this)
        SecretVault.install(this)
        Repo.init(this)
        ProviderStore.init(this)
        // App 内任意数据变化 → 刷新桌面组件（400ms debounce 后触发）
        Repo.onDataChanged = { WidgetSync.refreshAll(this) }
        WidgetSync.refreshAll(this)
    }
}
