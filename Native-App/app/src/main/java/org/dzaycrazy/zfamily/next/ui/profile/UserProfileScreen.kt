package org.dzaycrazy.zfamily.next.ui.profile

import androidx.compose.ui.graphics.Color
import org.dzaycrazy.zfamily.next.ui.skeleton.ProfileSkeleton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.ProfileText
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.model.UserProfileText
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.settings.ProfileHeader

/** Hồ sơ người khác (hoặc của mình khi mở từ đoạn chat): thông tin công khai và các việc theo quan hệ bạn bè. */
@Composable
fun UserProfileScreen(
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onOpenChat: (String) -> Unit,
    onZoom: (kind: String, src: String, name: String) -> Unit = { _, _, _ -> },
    vm: UserProfileViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<FriendAction?>(null) }
    var more by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    LaunchedEffect(notice) { if (notice.isNotEmpty()) { delay(2200); notice = "" } }
    LaunchedEffect(Unit) { vm.chat.collect(onOpenChat) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onBack) { Text("Quay lại") }
                Text("@" + vm.user, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (ui.profile != null) TextButton({ vm.load() }, enabled = !ui.loading) { Text("Tải lại") }
                if (ui.profile != null) TextButton({ more = true }) { Text("Thêm") }
            }
            HorizontalDivider(color = Color.Transparent)

            val p = ui.profile
            when {
                p == null && ui.loading -> ProfileSkeleton()
                p == null -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ui.error ?: "Không tải được hồ sơ", color = MaterialTheme.colorScheme.error)
                    TextButton({ vm.load() }) { Text("Tải lại") }
                }
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    val shownName = ProfileText.nameOf(p.displayName, p.user)
                    ProfileHeader(
                        p.banner, p.bannerColor, p.avatar, shownName, ProfileText.handleOf(p.user, p.pronouns), p.bio,
                        onBannerClick = if (p.banner.isNotEmpty()) ({ onZoom("banner", p.banner, shownName) }) else null,
                        onAvatarClick = { onZoom("avatar", p.avatar, shownName) },
                    ) {
                        UserProfileText.stats(p).takeIf { it.isNotEmpty() }?.let {
                            Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (p.statusText.isNotBlank()) Text(p.statusText.trim(), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                    ui.actionError?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), color = MaterialTheme.colorScheme.error) }
                    Actions(p, busy = ui.busy, onEdit = onEdit, onMessage = vm::message, onAct = vm::act, onConfirm = { confirm = it })
                    ProfileTabsPane(shownName)
                }
            }
        }
        ZfNotice(notice, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }

    ui.profile?.let { p ->
        val shownName = ProfileText.nameOf(p.displayName, p.user)
        if (more) {
            ProfileMoreSheet(
                onDismiss = { more = false },
                onCopyName = { more = false; clipboard.setText(AnnotatedString(p.user)); notice = "Đã sao chép" },
                onShare = { more = false; share = true },
                onQr = { more = false; qr = true },
                onReport = { more = false; report = true },
            )
        }
        if (report) ReportSheet(onDismiss = { report = false }, onSend = { report = false; notice = "Đã gửi báo cáo" })
        if (share) ShareProfileSheet(p.user, onDismiss = { share = false }, onNotice = { notice = it })
        if (qr) QrSheet(p.user, shownName, onDismiss = { qr = false }, onNotice = { notice = it })
    }
    confirm?.let { a ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (a == FriendAction.Block) "Chặn @" + vm.user + "?" else "Huỷ kết bạn với @" + vm.user + "?") },
            confirmButton = { TextButton({ confirm = null; vm.act(a) }) { Text(if (a == FriendAction.Block) "Chặn" else "Huỷ kết bạn") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Không") } },
        )
    }
}

@Composable
private fun Actions(p: UserProfile, busy: Boolean, onEdit: () -> Unit, onMessage: () -> Unit, onAct: (FriendAction) -> Unit, onConfirm: (FriendAction) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            p.isMe -> Button(onEdit, Modifier.fillMaxWidth()) { Text("Sửa hồ sơ") }
            p.blockedMe -> Unit
            p.blockedByMe -> FilledTonalButton({ onAct(FriendAction.Unblock) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Bỏ chặn") }
            else -> {
                when (p.relation) {
                    Relation.None -> Button({ onAct(FriendAction.Request) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Kết bạn") }
                    Relation.PendingOut -> FilledTonalButton({ onAct(FriendAction.Cancel) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Huỷ lời mời") }
                    Relation.PendingIn -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({ onAct(FriendAction.Accept) }, Modifier.weight(1f), enabled = !busy) { Text("Chấp nhận") }
                        FilledTonalButton({ onAct(FriendAction.Reject) }, Modifier.weight(1f), enabled = !busy) { Text("Từ chối") }
                    }
                    Relation.Friends -> Unit
                }
                FilledTonalButton(onMessage, Modifier.fillMaxWidth(), enabled = !busy) { Text("Nhắn tin") }
                if (p.relation == Relation.Friends) TextButton({ onConfirm(FriendAction.Unfriend) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Huỷ kết bạn") }
                TextButton({ onConfirm(FriendAction.Block) }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Chặn") }
            }
        }
    }
}
