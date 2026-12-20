package org.dzaycrazy.zfamily.next.ui.web

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.BuildConfig
import org.dzaycrazy.zfamily.next.ui.NavRequest
import org.dzaycrazy.zfamily.next.ui.NavRequests

private const val START_PATH = "/home/"
private const val COOKIE_SYNC_MS = 20_000L

/** Hai lần web bị đẩy về /login trong khoảng này nghĩa là server không nhận cookie dù token app còn hạn: đăng xuất để vào lại bằng màn đăng nhập native. */
private const val LOGIN_LOOP_MS = 10_000L

/** Trên bố cục điện thoại, khung chat có nút quay lại của web; còn hiện thì bấm nó, không thì quay lại lịch sử, hết lịch sử thì đưa app xuống nền. */
private const val BACK_JS = "(function(){var b=document.querySelector('.chat-back-btn');if(b&&b.offsetParent!==null){b.click();return true;}return false;})()"

/** Cùng đường với bấm một đoạn chat ở trang Home: chuyển tab Chat rồi chọn đoạn khi danh sách đã tải xong. */
private fun openChatJs(cid: String) =
    "(function(c){try{if(typeof switchTab==='function')switchTab('chat',true);}catch(e){}" +
        "var n=0,t=setInterval(function(){n++;" +
        "if(typeof conversationsCache!=='undefined'&&conversationsCache.some(function(x){return x.id===c;})){clearInterval(t);selectConversation(c);}" +
        "else if(n>40)clearInterval(t);},150);})(" + org.json.JSONObject.quote(cid) + ")"

/** Trạng thái gắn với một WebView: các callback đang chờ kết quả hệ thống và view toàn màn hình của video. */
private class ShellState {
    var web: WebView? = null
    var chooser: ValueCallback<Array<Uri>>? = null
    var onPermissions: ((Boolean) -> Unit)? = null
    var custom by mutableStateOf<View?>(null)
    var customDone: WebChromeClient.CustomViewCallback? = null
    var lastLoginRedirect = 0L
}

private class ShellHooks(
    val host: String,
    val onPageFinished: (String) -> Unit,
    val onPageStarted: (WebView) -> Unit,
    val onMainFrameError: () -> Unit,
    val onLoginPage: () -> Unit,
    val onWebLogout: () -> Unit,
    val chooseFile: (ValueCallback<Array<Uri>>, Intent) -> Boolean,
    val askPermissions: (List<String>, (Boolean) -> Unit) -> Unit,
)

/**
 * Giao diện của app = trang web của server trong WebView. Phần chạy thật nằm ở app native:
 * đăng nhập và token ([WebShellViewModel] đặt cookie từ access token), dịch vụ nền SSE, thông báo, chuông cuộc gọi, FCM.
 */
@Composable
fun ZfWebShell(vm: WebShellViewModel = hiltViewModel()) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val host = remember { Uri.parse(vm.origin).host.orEmpty() }
    val st = remember { ShellState() }
    val background = MaterialTheme.colorScheme.background

    var ready by remember { mutableStateOf(false) }
    var offline by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }

    // Cookie phải có trước khi tải trang đầu và được gia hạn trước khi access hết (15 phút).
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (vm.syncCookie()) ready = true
                delay(COOKIE_SYNC_MS)
            }
        }
    }

    val chooserLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        st.chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        st.chooser = null
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        val done = st.onPermissions
        st.onPermissions = null
        done?.invoke(r.isNotEmpty() && r.values.all { it })
    }

    val hooks = remember {
        ShellHooks(
            host = host,
            onPageStarted = { offline = false; BlobCapture.install(it) },
            onPageFinished = { loaded = true },
            onMainFrameError = { offline = true },
            onLoginPage = {
                scope.launch {
                    val now = System.currentTimeMillis()
                    val looping = now - st.lastLoginRedirect < LOGIN_LOOP_MS
                    st.lastLoginRedirect = now
                    if (looping) { vm.logout(); return@launch }
                    when (vm.recover()) {
                        Recovery.Recovered -> st.web?.loadUrl(vm.origin + START_PATH)
                        Recovery.SessionLost -> vm.clearCookie()
                        Recovery.Offline -> offline = true
                    }
                }
            },
            onWebLogout = vm::logout,
            chooseFile = { cb, intent ->
                st.chooser?.onReceiveValue(null)
                st.chooser = cb
                try { chooserLauncher.launch(intent); true } catch (e: ActivityNotFoundException) { st.chooser = null; false }
            },
            askPermissions = { perms, done ->
                st.onPermissions?.invoke(false)
                st.onPermissions = done
                permLauncher.launch(perms.toTypedArray())
            },
        )
    }

    // Bấm thông báo tin nhắn: chờ trang tải xong rồi mở đoạn chat trong web. Nút Trả lời cuộc gọi vẫn do AppNav xử lý (cuộc gọi chạy bằng lõi native).
    val request by vm.requests.pending.collectAsStateWithLifecycle()
    LaunchedEffect(request, loaded) {
        val r = request as? NavRequest.OpenChat ?: return@LaunchedEffect
        val web = st.web
        if (!loaded || web == null) return@LaunchedEffect
        web.evaluateJavascript(openChatJs(r.cid), null)
        vm.requests.consume(r)
    }

    BackHandler {
        val web = st.web
        val custom = st.custom
        if (custom != null) {
            st.customDone?.onCustomViewHidden()
            st.custom = null
        } else if (web == null) {
            (ctx as? Activity)?.moveTaskToBack(true)
        } else {
            web.evaluateJavascript(BACK_JS) { hit ->
                if (hit == "true") return@evaluateJavascript
                if (web.canGoBack()) web.goBack() else (ctx as? Activity)?.moveTaskToBack(true)
            }
        }
    }

    Box(Modifier.fillMaxSize().background(background)) {
        Box(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            if (ready) {
                val bg = background.toArgb()
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        buildWebView(c, st, hooks, bg, vm.requests).also {
                            st.web = it
                            it.loadUrl(vm.origin + START_PATH)
                        }
                    },
                    onRelease = { it.stopLoading(); it.destroy(); st.web = null },
                )
            }
            if (offline) OfflineNotice(onRetry = {
                scope.launch {
                    vm.syncCookie()
                    offline = false
                    st.web?.loadUrl(vm.origin + START_PATH)
                }
            })
        }
        st.custom?.let { v -> AndroidView(factory = { v }, modifier = Modifier.fillMaxSize().background(Color.Black)) }
    }
}

@Composable
private fun OfflineNotice(onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Không có kết nối", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        TextButton(onClick = onRetry) { Text("Thử lại") }
    }
}

// Web của chính server cần JavaScript và localStorage; mọi thứ khác giữ ở mức chặt nhất.
@SuppressLint("SetJavaScriptEnabled")
private fun buildWebView(c: Context, st: ShellState, h: ShellHooks, bg: Int, requests: NavRequests): WebView = WebView(c).apply {
    setBackgroundColor(bg)
    overScrollMode = View.OVER_SCROLL_NEVER
    WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
    val web = this
    CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(web, false) }
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportMultipleWindows(false)
        textZoom = 100 // cỡ chữ hệ thống không làm vỡ bố cục của web
        userAgentString = userAgentString + " ZFamilyApp/" + BuildConfig.VERSION_NAME
    }
    webViewClient = ShellClient(c, h)
    webChromeClient = ShellChrome(c, st, h)
    addJavascriptInterface(ZfBridge(c.applicationContext, requests), "ZFNative")
    setDownloadListener { url, ua, disposition, mime, _ ->
        if (url.startsWith("blob:")) {
            // Trang tự tạo blob từ chính origin của server (BlobCapture đã nhớ Blob lúc tạo URL); URL blob của origin khác không có trong bảng nên bị bỏ qua.
            web.evaluateJavascript(BlobCapture.saveJs(url, URLUtil.guessFileName(url, disposition, mime), mime.orEmpty()), null)
        } else {
            download(c, h.host, url, ua, disposition, mime)
        }
    }
}

private fun isOwn(uri: Uri, host: String) = uri.scheme == "https" && uri.host == host

private class ShellClient(private val ctx: Context, private val h: ShellHooks) : WebViewClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url
        if (uri.scheme == "blob" || uri.scheme == "about") return false
        if (isOwn(uri, h.host)) {
            val p = uri.path.orEmpty()
            if (p.startsWith("/login") || p.startsWith("/register")) { h.onLoginPage(); return true }
            return false
        }
        openExternal(ctx, uri)
        return true
    }

    // Đăng xuất trong web = đăng xuất thiết bị này, không chỉ xoá cookie (xem WebShellViewModel.logout).
    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        val u = request.url
        if (request.method == "POST" && isOwn(u, h.host) && u.path == "/api/logout") view.post { h.onWebLogout() }
        return null
    }

    override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = h.onPageStarted(view)
    override fun onPageFinished(view: WebView, url: String) {
        BlobCapture.install(view) // onPageStarted có thể chạy trước khi tài liệu mới sẵn sàng; hook tự bỏ qua nếu đã gắn
        h.onPageFinished(url)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) h.onMainFrameError()
    }
}

private class ShellChrome(private val ctx: Context, private val st: ShellState, private val h: ShellHooks) : WebChromeClient() {
    override fun onShowFileChooser(view: WebView, callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        if (h.chooseFile(callback, params.createIntent())) return true
        callback.onReceiveValue(null)
        return false
    }

    // Gọi thoại/video trong web cần mic và camera: chỉ cấp cho chính server, và xin quyền Android trước.
    override fun onPermissionRequest(request: PermissionRequest) {
        if (request.origin.host != h.host) { request.deny(); return }
        val grant = request.resources.filter { it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE }
        if (grant.isEmpty()) { request.deny(); return }
        val need = grant.map { if (it == PermissionRequest.RESOURCE_AUDIO_CAPTURE) Manifest.permission.RECORD_AUDIO else Manifest.permission.CAMERA }
            .filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isEmpty()) { request.grant(grant.toTypedArray()); return }
        h.askPermissions(need) { ok -> if (ok) request.grant(grant.toTypedArray()) else request.deny() }
    }

    override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
        if (Uri.parse(origin).host != h.host) { callback.invoke(origin, false, false); return }
        val fine = Manifest.permission.ACCESS_FINE_LOCATION
        if (ContextCompat.checkSelfPermission(ctx, fine) == PackageManager.PERMISSION_GRANTED) { callback.invoke(origin, true, false); return }
        h.askPermissions(listOf(fine, Manifest.permission.ACCESS_COARSE_LOCATION)) { ok -> callback.invoke(origin, ok, false) }
    }

    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
        st.customDone?.onCustomViewHidden()
        st.customDone = callback
        st.custom = view
    }

    override fun onHideCustomView() {
        st.custom = null
        st.customDone = null
    }
}

private fun openExternal(ctx: Context, uri: Uri) {
    if (uri.scheme !in setOf("http", "https", "mailto", "tel")) return
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        // máy không có app mở được liên kết này (vd. không có trình duyệt): bỏ qua, trang hiện tại giữ nguyên
    }
}

// Chỉ tải tệp https của chính server, kèm cookie phiên. Tệp blob: do trang tự tạo đi đường BlobCapture.
private fun download(ctx: Context, host: String, url: String, ua: String, disposition: String?, mime: String?) {
    val uri = Uri.parse(url)
    if (!isOwn(uri, host)) {
        Toast.makeText(ctx, "Không tải được tệp này", Toast.LENGTH_SHORT).show()
        return
    }
    val name = URLUtil.guessFileName(url, disposition, mime)
    val req = DownloadManager.Request(uri)
        .addRequestHeader("Cookie", CookieManager.getInstance().getCookie(url).orEmpty())
        .addRequestHeader("User-Agent", ua)
        .setTitle(name)
        .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, name)
    if (!mime.isNullOrEmpty()) req.setMimeType(mime)
    (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
}
