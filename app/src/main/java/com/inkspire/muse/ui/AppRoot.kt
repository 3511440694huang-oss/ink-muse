package com.inkspire.muse.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import com.inkspire.muse.data.SettingsStore
import com.inkspire.muse.ui.components.MuseFloatingNav
import com.inkspire.muse.ui.notes.NotesScreen
import com.inkspire.muse.ui.notes.SearchScreen
import com.inkspire.muse.ui.notes.TrashScreen
import com.inkspire.muse.ui.ai.AiChatScreen
import com.inkspire.muse.ui.ai.ProviderEditScreen
import com.inkspire.muse.ui.ai.ProvidersScreen
import com.inkspire.muse.ui.settings.AboutScreen
import com.inkspire.muse.ui.settings.SettingsScreen
import com.inkspire.muse.ui.todos.TodoDetailScreen
import com.inkspire.muse.ui.todos.TodoListScreen
import com.inkspire.muse.ui.todos.TodosScreen
import com.inkspire.muse.ui.notes.NoteEditorScreen
import com.inkspire.muse.ui.notes.FoldersScreen
import com.inkspire.muse.ui.theme.MuseMotion
import com.inkspire.muse.ui.theme.MuseSize
import com.inkspire.muse.ui.theme.MuseTheme
import com.inkspire.muse.ui.theme.palette

/**
 * 根 tab 的状态容器 key。只有三个固定值：列表滚动位置、筛选、排序这类「回到原处」的状态
 * 都挂在这三个 key 上；编辑器/详情/搜索不参与，避免按 id 无限增长或串状态。
 */
private fun rootTabKey(screen: Screen): String? = when (screen) {
    is Screen.Notes -> "tab:notes"
    is Screen.Todos -> "tab:todos"
    is Screen.Settings -> "tab:settings"
    // 搜索没有 id，只保留一份；从笔记返回时还能接着看上次的搜索结果
    is Screen.Search -> "screen:search"
    else -> null
}

/** 路由分发：与改造前逐项一致，只是抽成函数，好让根 tab 包上 SaveableStateProvider。 */
@Composable
private fun ScreenContent(nav: MuseNavigator, screen: Screen) {
    when (screen) {
        is Screen.Notes -> NotesScreen(nav)
        is Screen.Todos -> TodosScreen(nav)
        is Screen.Settings -> SettingsScreen(nav)
        is Screen.Editor -> NoteEditorScreen(nav, screen.noteId)
        is Screen.TodoListDetail -> TodoListScreen(nav, screen.listId)
        is Screen.TodoDetail -> TodoDetailScreen(nav, screen.todoId)
        is Screen.Search -> SearchScreen(nav)
        is Screen.Folders -> FoldersScreen(nav)
        is Screen.Trash -> TrashScreen(nav)
        is Screen.Providers -> ProvidersScreen(nav)
        is Screen.ProviderEdit -> ProviderEditScreen(nav, screen.providerId)
        is Screen.About -> AboutScreen(nav)
        is Screen.AiChat -> AiChatScreen(nav, screen.noteId)
    }
}

/**
 * 应用外壳：主题 + 字号缩放 + 路由分发 + 悬浮导航。
 * 每个屏幕的函数签名统一为 `XxxScreen(nav: MuseNavigator)`。
 */
@Composable
fun AppRoot(
    initialNoteId: String? = null,
    initialListId: String? = null,
    initialRoute: String? = null,
    initialTargetId: String? = null,
    initialDeepLinkSeq: Int = 0,
) {
    val settings by SettingsStore.settings.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.themeMode) {
        1 -> false
        2 -> true
        else -> systemDark
    }
    MuseTheme(darkTheme = dark) {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density = density.density, fontScale = density.fontScale * settings.fontScale)
        ) {
            val nav = rememberNavigator()
            // 三个根 tab 的可保存状态：从编辑器 / 搜索 / 详情返回时，列表滚动位置与筛选原样恢复。
            // key 是 3 个固定字符串，不随 noteId/todoId 增长，所以不需要 removeState；
            // 详情页（编辑器、待办详情、搜索、供应商…）刻意不包，避免不同 id 之间串状态。
            val tabStateHolder = rememberSaveableStateHolder()
            val context = LocalContext.current
            LaunchedEffect(initialNoteId, initialListId, initialRoute, initialTargetId, initialDeepLinkSeq) {
                val route = initialRoute
                val target = initialTargetId
                when {
                    !initialNoteId.isNullOrBlank() ->
                        nav.openFromWidget(Screen.Notes, Screen.Editor(initialNoteId))
                    !initialListId.isNullOrBlank() ->
                        nav.openFromWidget(Screen.Todos, Screen.TodoListDetail(initialListId))
                    route == "note" && !target.isNullOrBlank() ->
                        if (com.inkspire.muse.data.Repo.note(target) != null) {
                            nav.openFromWidget(Screen.Notes, Screen.Editor(target))
                        } else {
                            nav.openFromWidget(Screen.Notes, Screen.Notes)
                            Toast.makeText(context, "这条笔记已被删除", Toast.LENGTH_SHORT).show()
                        }
                    route == "todo" && !target.isNullOrBlank() ->
                        if (com.inkspire.muse.data.Repo.todo(target) != null) {
                            nav.openFromWidget(Screen.Todos, Screen.TodoDetail(target))
                        } else {
                            nav.openFromWidget(Screen.Todos, Screen.Todos)
                            Toast.makeText(context, "这条待办已被删除", Toast.LENGTH_SHORT).show()
                        }
                    route == "todos" -> nav.openFromWidget(Screen.Todos, Screen.Todos)
                    route == "notes" -> nav.openFromWidget(Screen.Notes, Screen.Notes)
                    route == "search" -> nav.openFromWidget(Screen.Notes, Screen.Search)
                }
            }

            // 主题（含系统深浅色）变化后，桌面组件跟着换色
            LaunchedEffect(dark) {
                com.inkspire.muse.widget.WidgetSync.refreshAll(context)
            }
            // 状态栏/导航栏图标明暗跟随主题
            val view = LocalView.current
            if (!view.isInEditMode) {
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
            }
            val c = palette()
            Surface(modifier = Modifier.fillMaxSize(), color = c.page) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // 系统返回统一回上一屏；屏内自己的 BackHandler（编辑器先存再退等）优先
                    BackHandler(enabled = nav.canPop) { nav.pop() }
                    AnimatedContent(
                        targetState = nav.current,
                        transitionSpec = {
                            // Chromium fade-through + 一点点横向位移：旧页 90ms 加速淡出并左移一点，
                            // 新页等旧页退场后 210ms 淡入，总时长仍 300ms（由 enter 决定）。
                            // 位移只取屏宽的 1/40（约 9dp）与 1/60，给「翻过去」的方向感，不是整页推屏；
                            // 前进/后退共用一套，RTL 下 slideInHorizontally/slideOutHorizontally 自动镜像。
                            // 退场滑动的时长刻意和淡出一致：淡出结束后不能只剩一层不可见的旧页继续占着触摸层。
                            val exit = fadeOut(tween(90, easing = MuseMotion.Accelerate)) +
                                slideOutHorizontally(
                                    animationSpec = tween(90, easing = MuseMotion.Standard),
                                ) { -it / 60 }
                            val enter = fadeIn(tween(210, delayMillis = 90, easing = MuseMotion.Standard)) +
                                scaleIn(
                                    tween(210, delayMillis = 90, easing = MuseMotion.Standard),
                                    initialScale = 0.99f,
                                ) +
                                slideInHorizontally(
                                    animationSpec = tween(300, easing = MuseMotion.Standard),
                                ) { it / 40 }
                            enter togetherWith exit
                        },
                        label = "screen",
                    ) { screen ->
                        // 只有三个根 tab 进状态容器；其余屏按原样直接渲染（不保留可保存状态）。
                        val tabKey = rootTabKey(screen)
                        if (tabKey == null) {
                            ScreenContent(nav, screen)
                        } else {
                            tabStateHolder.SaveableStateProvider(tabKey) {
                                ScreenContent(nav, screen)
                            }
                        }
                    }
                    val isRoot = nav.current is Screen.Notes || nav.current is Screen.Todos || nav.current is Screen.Settings
                    // 退场动画期间 nav.current 已经不是根屏：用栈里最后一个根屏当退场内容，
                    // 否则导航指示器会在淡出的 140ms 里先跳回第一个 tab 再消失
                    val rootScreen = nav.stack.lastOrNull {
                        it is Screen.Notes || it is Screen.Todos || it is Screen.Settings
                    } ?: Screen.Notes
                    AnimatedVisibility(
                        visible = isRoot,
                        // 悬浮导航进出场：从底部滑入一半 + 220ms 淡入；退场 140ms，别让要离场的元素挡着人看新页面
                        enter = slideInVertically(
                            animationSpec = tween(MuseMotion.Page, easing = MuseMotion.Standard),
                        ) { it / 2 } + fadeIn(tween(MuseMotion.Page, easing = MuseMotion.Standard)),
                        exit = slideOutVertically(
                            animationSpec = tween(140, easing = MuseMotion.Standard),
                        ) { it / 3 } + fadeOut(tween(140)),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(bottom = MuseSize.NavInset),
                    ) {
                        MuseFloatingNav(
                            current = rootScreen,
                            onSelect = { nav.switchTab(it) },
                        )
                    }
                }
            }
        }
    }
}
