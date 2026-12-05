package com.inkspire.muse.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * 全应用路由。无第三方导航库：一个不可变栈 + mutableStateOf 足够，
 * 页面切换动画由 AppRoot 统一给（220ms 淡入淡出）。
 */
sealed interface Screen {
    data object Notes : Screen
    data object Todos : Screen
    data object Settings : Screen
    data class Editor(val noteId: String) : Screen
    data class TodoListDetail(val listId: String) : Screen
    data class TodoDetail(val todoId: String) : Screen
    data object Search : Screen
    data object Folders : Screen
    data object Trash : Screen
    data object Providers : Screen
    data class ProviderEdit(val providerId: String?) : Screen
    data object About : Screen
    data class AiChat(val noteId: String? = null) : Screen
}

class MuseNavigator internal constructor(initial: List<Screen>) {
    var stack by mutableStateOf(initial)
        private set

    val current: Screen get() = stack.lastOrNull() ?: Screen.Notes
    val canPop: Boolean get() = stack.size > 1

    fun push(screen: Screen) {
        if (screen == current) return
        stack = stack + screen
    }

    fun pop(): Boolean {
        if (!canPop) return false
        stack = stack.dropLast(1)
        return true
    }

    fun replace(screen: Screen) {
        stack = stack.dropLast(1) + screen
    }

    fun resetTo(screen: Screen) {
        stack = listOf(screen)
    }

    /** 深链（桌面小组件）：重置到根屏再打开目标，避免连续点击把编辑器叠起来。 */
    fun openFromWidget(root: Screen, target: Screen) {
        stack = if (root == target) listOf(root) else listOf(root, target)
    }

    /** 点到同 tab 的根屏时回退到根，而不是叠加。 */
    fun switchTab(screen: Screen) {
        val rootIndex = stack.indexOfFirst { it is Screen.Notes || it is Screen.Todos || it is Screen.Settings }
        stack = if (rootIndex >= 0) stack.take(rootIndex) + screen else listOf(screen)
    }
}

@Composable
fun rememberNavigator(): MuseNavigator = remember { MuseNavigator(listOf(Screen.Notes)) }
