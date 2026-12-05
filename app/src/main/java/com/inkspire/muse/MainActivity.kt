package com.inkspire.muse

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.inkspire.muse.ui.AppRoot

class MainActivity : ComponentActivity() {

    private var deepNoteId by mutableStateOf<String?>(null)
    private var deepListId by mutableStateOf<String?>(null)
    private var widgetRoute by mutableStateOf<String?>(null)
    private var widgetTargetId by mutableStateOf<String?>(null)
    private var deepLinkSeq by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readIntent(intent)
        setContent {
            AppRoot(
                initialNoteId = deepNoteId,
                initialListId = deepListId,
                initialRoute = widgetRoute,
                initialTargetId = widgetTargetId,
                initialDeepLinkSeq = deepLinkSeq,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent?) {
        val i = intent ?: return
        deepNoteId = i.getStringExtra(EXTRA_NOTE_ID)
        deepListId = i.getStringExtra(EXTRA_LIST_ID)
        widgetRoute = i.getStringExtra(EXTRA_WIDGET_ROUTE)
        widgetTargetId = i.getStringExtra(EXTRA_WIDGET_TARGET_ID)
        // 同一条深链连点两次时，key 必须变化才能重新导航
        if (!widgetRoute.isNullOrBlank() || !deepNoteId.isNullOrBlank() || !deepListId.isNullOrBlank()) {
            deepLinkSeq++
        }
    }

    companion object {
        const val EXTRA_NOTE_ID = "com.inkspire.muse.extra.NOTE_ID"
        const val EXTRA_LIST_ID = "com.inkspire.muse.extra.LIST_ID"

        /** 小组件深链：note / todo / todos / notes / search */
        const val EXTRA_WIDGET_ROUTE = "com.inkspire.muse.extra.WIDGET_ROUTE"
        const val EXTRA_WIDGET_TARGET_ID = "com.inkspire.muse.extra.WIDGET_TARGET_ID"
    }
}
