package com.inkspire.muse.ui.todos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.inkspire.muse.data.Repo
import com.inkspire.muse.ui.MuseNavigator
import com.inkspire.muse.ui.components.MuseEmptyState

/** 待办首页（tab②）：所有清单聚合。 */
@Composable
fun TodosScreen(nav: MuseNavigator) {
    TodoContent(
        nav = nav,
        listId = null,
        title = "待办",
        showListSwitcher = true,
    )
}

/** 单个清单详情（从清单浮层进入）。 */
@Composable
fun TodoListScreen(nav: MuseNavigator, listId: String) {
    val lists by Repo.lists.collectAsState()
    val list = lists.firstOrNull { it.id == listId }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }

    if (list == null) {
        MuseEmptyState(
            title = "这个清单已经不在了",
            description = "可能刚刚被删除，返回待办首页看看。",
            action = { com.inkspire.muse.ui.components.MuseButton(text = "返回", primary = false, onClick = { nav.pop() }) },
        )
        return
    }

    TodoContent(
        nav = nav,
        listId = listId,
        title = list.name,
        root = false,
        onBack = { nav.pop() },
        moreActions = listOf(
            TodoMenuAction("重命名清单") {
                draftName = list.name
                renaming = true
            },
            TodoMenuAction("删除清单") { deleting = true },
        ),
    )

    if (renaming) {
        TodoRenameDialog(
            initial = draftName,
            onConfirm = { newName ->
                if (newName.isNotBlank()) Repo.renameList(listId, newName)
                renaming = false
            },
            onDismiss = { renaming = false },
        )
    }
    if (deleting) {
        TodoConfirmDialog(
            title = "删除「${list.name}」？",
            body = "清单里的待办会一起删除，不能恢复。",
            confirmText = "删除",
            onConfirm = {
                Repo.deleteList(listId)
                deleting = false
                nav.pop()
            },
            onDismiss = { deleting = false },
        )
    }
}
