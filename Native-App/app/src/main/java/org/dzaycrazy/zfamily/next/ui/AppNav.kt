package org.dzaycrazy.zfamily.next.ui

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.dzaycrazy.zfamily.next.call.CallPhase
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.ui.call.CallScreen
import org.dzaycrazy.zfamily.next.ui.call.CallViewModel
import org.dzaycrazy.zfamily.next.ui.chat.ChatScreen
import org.dzaycrazy.zfamily.next.ui.list.ListScreen
import org.dzaycrazy.zfamily.next.ui.login.LoginScreen
import org.dzaycrazy.zfamily.next.ui.media.ImageViewerScreen
import org.dzaycrazy.zfamily.next.ui.media.VideoViewerScreen
import org.dzaycrazy.zfamily.next.ui.settings.SettingsScreen

private const val LIST = "list"
private const val CHAT = "chat/{cid}"
private const val SETTINGS = "settings"
private const val IMAGES = "images/{ids}/{index}"
private const val VIDEO = "video/{id}"

@Composable
fun AppNav(
    session: SessionViewModel = hiltViewModel(),
    call: CallViewModel = hiltViewModel(),
    navVm: NavViewModel = hiltViewModel(),
) {
    val s by session.session.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    // Xin quyền mic (và camera nếu gọi video) rồi mới chạy [run]
    var onGranted by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) onGranted?.invoke()
        onGranted = null
    }
    fun withPermissions(kind: CallKind, run: () -> Unit) {
        val need = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (kind == CallKind.Video) add(Manifest.permission.CAMERA)
        }.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) run() else { onGranted = run; launcher.launch(need.toTypedArray()) }
    }

    Box(Modifier.fillMaxSize()) {
        when (val st = s) {
            SessionState.Unknown -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            is SessionState.LoggedOut -> LoginScreen(st.reason)
            is SessionState.LoggedIn -> {
                val nav = rememberNavController()

                // Xin quyền thông báo (Android 13+) đúng một lần, ngay sau khi đăng nhập
                val askNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= 33 && !navVm.askedNotifications() &&
                        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        navVm.markAskedNotifications()
                        askNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }

                // Bấm thông báo hoặc nút Trả lời
                val req by navVm.requests.pending.collectAsStateWithLifecycle()
                val callUi by call.ui.collectAsStateWithLifecycle()
                LaunchedEffect(req) {
                    when (val r = req) {
                        is NavRequest.OpenChat -> {
                            nav.navigate("chat/" + Uri.encode(r.cid)) { launchSingleTop = true }
                            navVm.requests.consume(r)
                        }
                        NavRequest.AnswerCall -> {
                            // Nếu cuộc gọi đã kết thúc trước khi app kịp mở thì bỏ qua
                            if (callUi.phase == CallPhase.Incoming) withPermissions(callUi.kind) { call.accept() }
                            navVm.requests.consume(NavRequest.AnswerCall)
                        }
                        null -> Unit
                    }
                }

                NavHost(nav, startDestination = LIST) {
                    composable(LIST) {
                        ListScreen(
                            onOpen = { nav.navigate("chat/" + Uri.encode(it)) },
                            onSettings = { nav.navigate(SETTINGS) },
                        )
                    }
                    composable(SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }, onLogout = session::logout) }
                    composable(CHAT) {
                        ChatScreen(
                            onBack = { nav.popBackStack() },
                            onCall = { cid, peer, kind -> withPermissions(kind) { call.start(cid, kind, peer) } },
                            onImages = { ids, i -> nav.navigate("images/" + Uri.encode(ids.joinToString(",")) + "/" + i) },
                            onVideo = { nav.navigate("video/" + Uri.encode(it)) },
                        )
                    }
                    composable(IMAGES) { e ->
                        val ids = e.arguments?.getString("ids").orEmpty().split(',').filter { it.isNotEmpty() }
                        ImageViewerScreen(ids, e.arguments?.getString("index")?.toIntOrNull() ?: 0, onBack = { nav.popBackStack() })
                    }
                    composable(VIDEO) { e ->
                        VideoViewerScreen(e.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() })
                    }
                }
                CallScreen(call, onAccept = { kind -> withPermissions(kind) { call.accept() } })
            }
        }
    }
}
