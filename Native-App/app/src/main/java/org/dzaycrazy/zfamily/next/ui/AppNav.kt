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
import kotlinx.coroutines.delay
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import org.dzaycrazy.zfamily.next.call.CallPhase
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.SessionState
import org.dzaycrazy.zfamily.next.ui.call.CallScreen
import org.dzaycrazy.zfamily.next.ui.call.CallViewModel
import org.dzaycrazy.zfamily.next.ui.chat.ChatScreen
import org.dzaycrazy.zfamily.next.ui.feed.ComposePostScreen
import org.dzaycrazy.zfamily.next.ui.friends.FriendsScreen
import org.dzaycrazy.zfamily.next.ui.main.MainScreen
import org.dzaycrazy.zfamily.next.ui.notify.NotifyCenterScreen
import org.dzaycrazy.zfamily.next.ui.sample.Sample
import org.dzaycrazy.zfamily.next.ui.story.StoryComposeScreen
import org.dzaycrazy.zfamily.next.ui.story.StoryMutedScreen
import org.dzaycrazy.zfamily.next.ui.story.StorySettingsScreen
import org.dzaycrazy.zfamily.next.ui.story.StoryViewerScreen
import org.dzaycrazy.zfamily.next.ui.story.StoryViewersScreen
import org.dzaycrazy.zfamily.next.ui.login.LoginScreen
import org.dzaycrazy.zfamily.next.ui.media.ImageViewerScreen
import org.dzaycrazy.zfamily.next.ui.media.VideoViewerScreen
import org.dzaycrazy.zfamily.next.ui.people.CreateGroupScreen
import org.dzaycrazy.zfamily.next.ui.people.FindPeopleScreen
import org.dzaycrazy.zfamily.next.ui.profile.BirthdayScreen
import org.dzaycrazy.zfamily.next.ui.profile.CropScreen
import org.dzaycrazy.zfamily.next.ui.profile.ProfileZoomScreen
import org.dzaycrazy.zfamily.next.ui.profile.QrScanScreen
import org.dzaycrazy.zfamily.next.ui.profile.UserProfileScreen
import org.dzaycrazy.zfamily.next.ui.settings.DevicesScreen
import org.dzaycrazy.zfamily.next.ui.settings.EditProfileScreen
import org.dzaycrazy.zfamily.next.ui.settings.SettingsScreen
import org.dzaycrazy.zfamily.next.ui.settings.pages.SettingsHubScreen
import org.dzaycrazy.zfamily.next.ui.settings.pages.SettingsPageScreen
import org.dzaycrazy.zfamily.next.ui.theme.ZfDark
import org.dzaycrazy.zfamily.next.ui.theme.ZfTheme

private const val LIST = "list"
private const val CHAT = "chat/{cid}"
private const val SETTINGS = "settings"
private const val SETTINGS_PAGE = "settings/{page}"
private const val APP_SETTINGS = "app-settings"
private const val DEVICES = "devices"
private const val EDIT_PROFILE = "profile/edit"
private const val USER = "user/{user}"
private const val FIND = "find"
private const val NEW_GROUP = "group/new"
private const val IMAGES = "images/{ids}/{index}"
private const val VIDEO = "video/{id}"
private const val NOTIFY = "notifications"
private const val FRIENDS = "friends"
private const val STORY_NEW = "story/new"
private const val STORY_VIEW = "story/view/{group}"
private const val STORY_VIEWERS = "story/viewers"
private const val STORY_SETTINGS = "story/settings"
private const val STORY_MUTED = "story/muted"
private const val POST_NEW = "post/new/{photo}"
private const val POST_EDIT = "post/edit/{index}"
private const val QR_SCAN = "qr/scan"
private const val BIRTHDAY = "profile/birthday"
private const val CROP = "crop/{kind}"
private const val ZOOM = "zoom/{kind}?src={src}&name={name}"

/** Lần đầu của tiến trình, màn mở app ở lại tối thiểu từng này để xem hết animation chữ Z; các lần mở Activity sau trong cùng tiến trình thì vào thẳng. */
private const val SPLASH_MIN_MS = 1_300L

private object SplashGate { @Volatile var played = false }

@Composable
fun AppNav(
    session: SessionViewModel = hiltViewModel(),
    call: CallViewModel = hiltViewModel(),
    navVm: NavViewModel = hiltViewModel(),
) {
    val s by session.session.collectAsStateWithLifecycle()
    val langSettled by session.langSettled.collectAsStateWithLifecycle()
    val openedFromAlert by navVm.requests.pending.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    // Mở từ thông báo / cuộc gọi thì không giữ màn mở app. Chưa đăng nhập thì đợi biết ngôn ngữ (tối đa vài giây, xem AuthLangRepositoryImpl) để màn đăng nhập không nháy sai ngôn ngữ.
    var minShown by remember { mutableStateOf(SplashGate.played) }
    LaunchedEffect(Unit) {
        if (!minShown) { delay(SPLASH_MIN_MS); SplashGate.played = true; minShown = true }
    }
    val showSplash = s is SessionState.Unknown || (s is SessionState.LoggedOut && !langSettled) || !(minShown || openedFromAlert != null)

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
        if (showSplash) SplashScreen() else when (val st = s) {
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

                // Mở một mục của Cài đặt: dùng cho trang Cài đặt đứng riêng và cho tab Cài đặt ở thanh dưới
                val openSetting: (String) -> Unit = { key ->
                    when (key) {
                        "qr" -> nav.navigate(QR_SCAN)
                        "devices" -> nav.navigate(DEVICES)
                        "app" -> nav.navigate(APP_SETTINGS)
                        else -> nav.navigate("settings/" + Uri.encode(key))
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
                            onSettingsOpen = openSetting,
                            onDevices = { nav.navigate(DEVICES) },
                            onLogout = session::logout,
                            onNotifications = { nav.navigate(NOTIFY) },
                            onFriends = { nav.navigate(FRIENDS) },
                            onStoryNew = { nav.navigate(STORY_NEW) },
                            onStoryOpen = { nav.navigate("story/view/$it") },
                            onCompose = { photo -> nav.navigate("post/new/$photo") },
                            onEditPost = { nav.navigate("post/edit/$it") },
                            onScanQr = { nav.navigate(QR_SCAN) },
                            onBirthday = { nav.navigate(BIRTHDAY) },
                            onCrop = { nav.navigate("crop/$it") },
                            onZoom = { kind, src, name -> nav.navigate("zoom/$kind?src=${Uri.encode(src)}&name=${Uri.encode(name)}") },
                        )
                    }
                    // UI tĩnh (v51.121): dữ liệu mẫu, chưa nối server
                    composable(NOTIFY) { NotifyCenterScreen(onBack = { nav.popBackStack() }, onSettings = { nav.navigate("settings/notify") }) }
                    composable(FRIENDS) { FriendsScreen(onBack = { nav.popBackStack() }) }
                    composable(STORY_NEW) { StoryComposeScreen(onBack = { nav.popBackStack() }) }
                    composable(POST_NEW) { e ->
                        ComposePostScreen(onBack = { nav.popBackStack() }, openPicker = e.arguments?.getString("photo") == "true")
                    }
                    composable(QR_SCAN) { ZfDark { QrScanScreen(onBack = { nav.popBackStack() }) } }
                    composable(BIRTHDAY) { BirthdayScreen(onBack = { nav.popBackStack() }) }
                    composable(CROP) { e -> CropScreen(e.arguments?.getString("kind").orEmpty(), onBack = { nav.popBackStack() }) }
                    composable(
                        ZOOM,
                        arguments = listOf(
                            navArgument("src") { type = NavType.StringType; defaultValue = "" },
                            navArgument("name") { type = NavType.StringType; defaultValue = "" },
                        ),
                    ) { e ->
                        ProfileZoomScreen(
                            kind = e.arguments?.getString("kind").orEmpty(), src = e.arguments?.getString("src").orEmpty(),
                            name = e.arguments?.getString("name").orEmpty(), onClose = { nav.popBackStack() },
                        )
                    }
                    composable(POST_EDIT) { e ->
                        ComposePostScreen(onBack = { nav.popBackStack() }, editIndex = e.arguments?.getString("index")?.toIntOrNull() ?: -1)
                    }
                    composable(STORY_VIEW) { e ->
                        ZfDark {
                            StoryViewerScreen(
                                groups = Sample.stories, start = e.arguments?.getString("group")?.toIntOrNull() ?: 0,
                                onClose = { nav.popBackStack() },
                                onViewers = { nav.navigate(STORY_VIEWERS) },
                                onAddMore = { nav.navigate(STORY_NEW) },
                                onAudience = { nav.navigate(STORY_SETTINGS) },
                            )
                        }
                    }
                    composable(STORY_VIEWERS) { StoryViewersScreen(onBack = { nav.popBackStack() }, onAddMore = { nav.navigate(STORY_NEW) }) }
                    composable(STORY_SETTINGS) { StorySettingsScreen(onBack = { nav.popBackStack() }, onMuted = { nav.navigate(STORY_MUTED) }) }
                    composable(STORY_MUTED) { StoryMutedScreen(onBack = { nav.popBackStack() }) }
                    composable(SETTINGS) {
                        SettingsHubScreen(
                            onBack = { nav.popBackStack() },
                            onOpen = openSetting,
                        )
                    }
                    composable(SETTINGS_PAGE) { e ->
                        SettingsPageScreen(e.arguments?.getString("page").orEmpty(), onBack = { nav.popBackStack() })
                    }
                    // Cài đặt riêng của app native (giữ kết nối nền, pin, độ phân giải gọi video)
                    composable(APP_SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }, onDevices = { nav.navigate(DEVICES) }, onLogout = session::logout) }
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
                            onZoom = { kind, src, name -> nav.navigate("zoom/$kind?src=${Uri.encode(src)}&name=${Uri.encode(name)}") },
                        )
                    }
                    composable(CHAT) {
                        ZfDark {
                            ChatScreen(
                                onBack = { nav.popBackStack() },
                                onCall = { cid, peer, kind -> withPermissions(kind) { call.start(cid, kind, peer) } },
                                onImages = { ids, i -> nav.navigate("images/" + Uri.encode(ids.joinToString(",")) + "/" + i) },
                                onVideo = { nav.navigate("video/" + Uri.encode(it)) },
                                onProfile = { nav.navigate("user/" + Uri.encode(it)) },
                            )
                        }
                    }
                    composable(IMAGES) { e ->
                        val ids = e.arguments?.getString("ids").orEmpty().split(',').filter { it.isNotEmpty() }
                        ZfDark { ImageViewerScreen(ids, e.arguments?.getString("index")?.toIntOrNull() ?: 0, onBack = { nav.popBackStack() }) }
                    }
                    composable(VIDEO) { e ->
                        ZfDark { VideoViewerScreen(e.arguments?.getString("id").orEmpty(), onBack = { nav.popBackStack() }) }
                    }
                }
                ZfTheme(dark = true) { CallScreen(call, onAccept = { kind -> withPermissions(kind) { call.accept() } }) }
            }
        }
    }
}
