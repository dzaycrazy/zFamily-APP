package org.dzaycrazy.zfamily.next

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import org.dzaycrazy.zfamily.next.notify.Actions
import org.dzaycrazy.zfamily.next.ui.AppNav
import org.dzaycrazy.zfamily.next.ui.NavRequest
import org.dzaycrazy.zfamily.next.ui.NavRequests
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv
import org.dzaycrazy.zfamily.next.ui.media.MediaEnv
import org.dzaycrazy.zfamily.next.ui.theme.ZfTheme
import org.dzaycrazy.zfamily.next.ui.theme.ZfThemeMode
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var requests: NavRequests
    @Inject lateinit var mediaEnv: MediaEnv

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalMediaEnv provides mediaEnv) {
                ZfTheme(dark = ZfThemeMode.dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { AppNav() } }
            }
        }
        if (savedInstanceState == null) handle(intent) // xoay màn hình không xử lý lại cùng một Intent
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStop() {
        super.onStop()
        // chỉ hiện đè màn hình khoá trong lúc cuộc gọi vừa kéo màn hình lên
        setShowWhenLocked(false)
        setTurnScreenOn(false)
    }

    private fun handle(i: Intent?) {
        when (i?.action) {
            Actions.OPEN_CHAT -> i.getStringExtra(Actions.EXTRA_CID)?.let { requests.post(NavRequest.OpenChat(it)) }
            Actions.ANSWER_CALL -> { overLockScreen(); requests.post(NavRequest.AnswerCall) }
            Actions.SHOW_CALL -> overLockScreen()
        }
    }

    private fun overLockScreen() {
        setShowWhenLocked(true)
        setTurnScreenOn(true)
    }
}
