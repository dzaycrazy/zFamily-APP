package org.dzaycrazy.zfamily.next.ui

import org.dzaycrazy.zfamily.next.ui.brand.SplashScreen
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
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
import org.dzaycrazy.zfamily.next.ui.main.MainScreen
import org.dzaycrazy.zfamily.next.ui.login.LoginScreen
import org.dzaycrazy.zfamily.next.ui.media.ImageViewerScreen
import org.dzaycrazy.zfamily.next.ui.media.VideoViewerScreen
import org.dzaycrazy.zfamily.next.ui.people.CreateGroupScreen
import org.dzaycrazy.zfamily.next.ui.people.FindPeopleScreen
import org.dzaycrazy.zfamily.next.ui.profile.UserProfileScreen
import org.dzaycrazy.zfamily.next.ui.settings.DevicesScreen
import org.dzaycrazy.zfamily.next.ui.settings.EditProfileScreen
import org.dzaycrazy.zfamily.next.ui.settings.SettingsScreen

private const val LIST = "list"
private const val CHAT = "chat/{cid}"
private const val SETTINGS = "settings"
private const val DEVICES = "devices"
private const val EDIT_PROFILE = "profile/edit"
private const val USER = "user/{user}"
private const val FIND = "find"
private const val NEW_GROUP = "group/new"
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
            SessionState.Unknown -> SplashScreen()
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
                        MainScreen(
                            onOpenChat = { nav.navigate("chat/" + Uri.encode(it)) },
                            onEditProfile = { nav.navigate(EDIT_PROFILE) },
                            onFindPeople = { nav.navigate(FIND) },
                            onNewGroup = { nav.navigate(NEW_GROUP) },
                            onSettings = { nav.navigate(SETTINGS) },
                            onDevices = { nav.navigate(DEVICES) },
                            onLogout = session::logout,
                        )
                    }
                    composable(SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }, onDevices = { nav.navigate(DEVICES) }, onLogout = session::logout) }
                    composable(DEVICES) { DevicesScreen(onBack = { nav.popBackStack() }) }
                    composable(FIND) {
                        FindPeopleScreen(onBack = { nav.popBackStack() }, onOpenProfile = { nav.navigate("user/" + Uri.encode(it)) })
                    }
                    composable(NEW_GROUP) {
                        CreateGroupScreen(
                            onBack = { nav.popBackStack() },
                            onFindPeople = { nav.navigate(FIND) },
                            onCreated = { cid -> nav.navigate("chat/" + Uri.encode(cid)) { popUpTo(NEW_GROUP) { inclusive = true } } },
                        )
                    }
                    composable(EDIT_PROFILE) { EditProfileScreen(onBack = { nav.popBackStack() }) }
                    composable(USER) {
                        UserProfileScreen(
                            onBack = { nav.popBackStack() },
                            onEdit = { nav.navigate(EDIT_PROFILE) },
                            // Mở hồ sơ từ chính đoạn chat đó thì quay lại nó; không thì mở chat và bỏ hồ sơ khỏi ngăn xếp
                            onOpenChat = { cid ->
                                if (nav.previousBackStackEntry?.arguments?.getString("cid") == cid) nav.popBackStack()
                                else nav.navigate("chat/" + Uri.encode(cid)) { popUpTo(USER) { inclusive = true } }
                            },
                        )
                    }
                    composable(CHAT) {
                        ChatScreen(
                            onBack = { nav.popBackStack() },
                            onCall = { cid, peer, kind -> withPermissions(kind) { call.start(cid, kind, peer) } },
                            onImages = { ids, i -> nav.navigate("images/" + Uri.encode(ids.joinToString(",")) + "/" + i) },
                            onVideo = { nav.navigate("video/" + Uri.encode(it)) },
                            onProfile = { nav.navigate("user/" + Uri.encode(it)) },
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
