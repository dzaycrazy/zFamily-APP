package org.dzaycrazy.zfamily.next.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import org.dzaycrazy.zfamily.next.domain.model.AttKind
import org.dzaycrazy.zfamily.next.domain.model.ChatText
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.MsgExtra
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.dzaycrazy.zfamily.next.ui.icons.ZfIcons
import org.dzaycrazy.zfamily.next.ui.kit.zfFadeClickable
import org.dzaycrazy.zfamily.next.ui.media.AttachmentsView
import org.dzaycrazy.zfamily.next.ui.media.Avatar
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaEnv
import org.dzaycrazy.zfamily.next.ui.media.LocalMediaView
import org.dzaycrazy.zfamily.next.ui.media.MediaActions
import org.dzaycrazy.zfamily.next.ui.media.clock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// Màu lấy từ web (chat-part1.css) và ảnh v1.0.0.44; khung chat luôn tối
private val BubbleIn = Color(0xFF2C2C2E)
private val BubbleOut = Color(0xFF0A0A0A)
private val AvatarFill = Color(0xFF0B0B0B)
private val AiMine = Color(0x337F7F7F)
private val CardFill = Color(0xFF242526)
private val CardSub = Color(0xFFA8ABAF)
private val CardSoft = Color(0x1CFFFFFF)
private val MissedRed = Color(0xFFFF453A)
private val NameInk = Color.White.copy(alpha = 0.6f)
private val FaintInk = Color.White.copy(alpha = 0.5f)
private val SystemInk = Color.White.copy(alpha = 0.72f)
private val OfficialInk = Color(0xFF0B0B0B)
private val OfficialSub = Color(0xFF6B6B70)

private val PARAGRAPH = Regex("\n\\s*\n")
private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val HHMM_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm dd/MM/yy")
private fun at(ms: Long, format: DateTimeFormatter): String = format.format(Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()))

/** Hành động trong khung chat. [callBack] null = đoạn này không gọi lại được. */
internal class ChatActions(
    val media: MediaActions,
    val openProfile: (user: String) -> Unit,
    val openLocation: (MsgExtra.Location) -> Unit,
    val callBack: ((video: Boolean) -> Unit)?,
    val retry: (clientId: String) -> Unit,
    val discard: (clientId: String) -> Unit,
)

/** Ảnh, video, sticker, thiệp, vị trí, danh thiếp: web chừa thêm khoảng phía trên chúng và trên tin ngay sau. */
internal fun isMediaRow(row: ChatRow): Boolean {
    val m = (row as? ChatRow.Message)?.m ?: return false
    return when (m.extra) {
        is MsgExtra.Sticker, is MsgExtra.Card, is MsgExtra.Location, is MsgExtra.Contact -> true
        else -> m.atts.any { it.kind == AttKind.Image || it.kind == AttKind.Video }
    }
}

/** v1.0.0.92: một dòng của khung chat. [ai] = đoạn chat với AI (không avatar, tin của AI là chữ trần). */
@Composable
internal fun ChatRowView(row: ChatRow, me: String, ai: Boolean, roomy: Boolean, progress: Float?, actions: ChatActions) {
    Box(Modifier.fillMaxWidth().padding(top = if (roomy) 10.dp else 0.dp)) {
        when (row) {
            is ChatRow.Time -> TimeLine(row.label)
            is ChatRow.Message -> MessageRow(row, me, ai, actions)
            is ChatRow.Pending -> PendingRow(row.p, me, ai, progress, actions)
        }
    }
}

@Composable
private fun TimeLine(label: String) {
    Text(label, Modifier.fillMaxWidth().padding(top = 6.dp), color = FaintInk, fontSize = 12.sp, textAlign = TextAlign.Center)
}

@Composable
private fun SystemLine(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 12.dp), color = SystemInk, fontSize = 11.5.sp, textAlign = TextAlign.Center)
}

@Composable
private fun MessageRow(row: ChatRow.Message, me: String, ai: Boolean, actions: ChatActions) {
    val m = row.m
    val mine = m.from == me
    val name = if (row.showName) m.from else null
    when (val e = m.extra) {
        is MsgExtra.SystemEvent -> SystemLine(ChatText.system(e, m.from, me))
        is MsgExtra.Official -> OfficialCard(m, e, actions.openProfile)
        is MsgExtra.GroupCall ->
            if (e.ended) SystemLine("Cuộc gọi nhóm đã kết thúc")
            else SideRow(m.from, mine, ai, actions, name) { GroupCallCard(e) }
        // Thẻ cuộc gọi của mình nằm sát mép phải, không kèm avatar (như web)
        is MsgExtra.CallLog -> SideRow(m.from, mine, ai, actions, name, avatar = !mine) { CallCard(m, e, actions.callBack) }
        else -> SideRow(m.from, mine, ai, actions, name, row.status) { MessageContent(m, mine, ai, actions) }
    }
}

/** Avatar ở cạnh người gửi, cột nội dung chiếm tối đa 86% bề ngang. */
@Composable
private fun SideRow(
    user: String,
    mine: Boolean,
    ai: Boolean,
    actions: ChatActions,
    name: String? = null,
    status: String? = null,
    avatar: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val width = if (!ai) 0.86f else if (mine) 0.88f else 1f
    val face = avatar && !ai
    Box(Modifier.fillMaxWidth(), if (mine) Alignment.TopEnd else Alignment.TopStart) {
        Row(Modifier.fillMaxWidth(width), Arrangement.spacedBy(10.dp, if (mine) Alignment.End else Alignment.Start)) {
            if (face && !mine) Face(user, actions.openProfile)
            Column(
                Modifier.weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
            ) {
                if (name != null) Text(name, Modifier.padding(horizontal = 4.dp), color = NameInk, fontSize = 10.6.sp, fontWeight = FontWeight.Bold)
                content()
                if (status != null) Text(status, Modifier.padding(horizontal = 4.dp), color = FaintInk, fontSize = 10.6.sp)
            }
            if (face && mine) Face(user, actions.openProfile)
        }
    }
}

@Composable
private fun Face(user: String, openProfile: (String) -> Unit) {
    val shape = RoundedCornerShape(9.dp)
    Avatar(user, user, 38.dp, Modifier.zfFadeClickable { openProfile(user) }, shape, AvatarFill, strong = true)
}

@Composable
private fun MessageContent(m: Msg, mine: Boolean, ai: Boolean, actions: ChatActions) {
    if (m.deleted) {
        MessageBubble(mine, ai, tail = true, Modifier.alpha(0.65f)) {
            Text("Tin nhắn đã bị gỡ", color = Color.White, fontSize = 14.7.sp, fontStyle = FontStyle.Italic)
        }
        return
    }
    when (val e = m.extra) {
        is MsgExtra.Sticker -> StickerImage(e)
        is MsgExtra.Card -> GreetingCard(e)
        is MsgExtra.Contact -> ContactCard(e.user, actions.openProfile)
        is MsgExtra.Location -> LocationCard(e, m.from, mine, actions.openLocation)
        else -> {
            // Ảnh và video đứng trần, chữ và tệp nằm trong bong bóng ngay dưới
            val (visual, others) = m.atts.partition { it.kind == AttKind.Image || it.kind == AttKind.Video }
            if (visual.isNotEmpty()) AttachmentsView(visual, Color.White, actions.media)
            if (others.isNotEmpty() || m.text.isNotEmpty()) {
                MessageBubble(mine, ai, tail = visual.isEmpty()) {
                    if (others.isNotEmpty()) AttachmentsView(others, Color.White, actions.media)
                    if (m.text.isNotEmpty()) BodyText(m.text, mine, ai)
                }
            }
        }
    }
}

/** Bong bóng có đuôi trỏ về avatar. Trong đoạn AI: tin của mình là khối mờ bo tròn, tin của AI là chữ trần. */
@Composable
private fun MessageBubble(mine: Boolean, ai: Boolean, tail: Boolean, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shaped = when {
        !ai -> modifier.bubble(if (mine) BubbleOut else BubbleIn, mine, tail).padding(horizontal = 12.dp, vertical = 9.dp)
        mine -> modifier.clip(RoundedCornerShape(18.dp)).background(AiMine).padding(horizontal = 15.dp, vertical = 10.dp)
        else -> modifier.padding(vertical = 2.dp)
    }
    Column(shaped, verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
}

private fun Modifier.bubble(color: Color, mine: Boolean, tail: Boolean): Modifier {
    val tailed = if (!tail) this else drawBehind {
        val edge = if (mine) size.width else 0f
        val tip = if (mine) edge + 6.dp.toPx() else edge - 6.dp.toPx()
        val path = Path().apply {
            moveTo(edge, 13.dp.toPx())
            lineTo(tip, 19.dp.toPx())
            lineTo(edge, 25.dp.toPx())
            close()
        }
        drawPath(path, color)
    }
    return tailed.clip(RoundedCornerShape(8.dp)).background(color)
}

@Composable
private fun BodyText(text: String, mine: Boolean, ai: Boolean) {
    val plain = ai && !mine
    Text(text, color = Color.White, fontSize = if (plain) 15.2.sp else 14.7.sp, lineHeight = if (plain) 24.sp else 21.sp)
}

/** Tin đang chờ gửi: ảnh/video đứng trần, còn lại trong bong bóng, dưới là tiến độ hoặc nút gửi lại. */
@Composable
private fun PendingRow(p: PendingMsg, me: String, ai: Boolean, progress: Float?, actions: ChatActions) {
    SideRow(me, true, ai, actions) {
        if (p.media.isNotEmpty()) {
            if (p.media.all { it.kind == AttKind.Image || it.kind == AttKind.Video }) LocalMediaView(p.media, progress, Color.White)
            else MessageBubble(true, ai, tail = true) { LocalMediaView(p.media, progress, Color.White) }
        }
        if (p.text.isNotEmpty()) MessageBubble(true, ai, tail = p.media.isEmpty()) { BodyText(p.text, true, ai) }
        if (p.failed) {
            Text(p.error ?: "Gửi không được", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
            Row {
                TextButton({ actions.retry(p.clientId) }) { Text("Gửi lại") }
                TextButton({ actions.discard(p.clientId) }) { Text("Bỏ") }
            }
        } else {
            val percent = progress?.let { " ${(it * 100).toInt()}%" }.orEmpty()
            Text("Đang gửi$percent", Modifier.padding(horizontal = 4.dp), color = FaintInk, fontSize = 10.6.sp)
        }
    }
}

@Composable
private fun CardShell(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.widthIn(max = 264.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardFill), content = content)
}

@Composable
private fun CardHead(icon: ImageVector, title: String, sub: String, alert: Boolean = false) {
    Row(
        Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 10.dp),
        Arrangement.spacedBy(12.dp),
        Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (alert) MissedRed.copy(alpha = 0.18f) else CardSoft), Alignment.Center) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (alert) MissedRed else Color.White)
        }
        Column {
            Text(title, color = if (alert) MissedRed else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = CardSub, fontSize = 13.sp)
        }
    }
}

@Composable
private fun CardButton(label: String, onClick: () -> Unit) {
    Box(
        Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp).fillMaxWidth().heightIn(min = 38.dp)
            .zfFadeClickable(onClick = onClick).clip(RoundedCornerShape(12.dp)).background(CardSoft),
        Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CallCard(m: Msg, c: MsgExtra.CallLog, callBack: ((video: Boolean) -> Unit)?) {
    val missed = c.status == "missed"
    val sub = when {
        missed -> at(m.time, HHMM)
        c.status == "ended" -> clock(c.durationSec)
        c.video -> "Cuộc gọi video"
        else -> "Cuộc gọi thoại"
    }
    CardShell {
        CardHead(if (c.video) ZfIcons.Video else ZfIcons.Phone, ChatText.callTitle(c), sub, alert = missed || c.status == "busy")
        if (callBack != null) CardButton("Gọi lại") { callBack(c.video) }
    }
}

/** App chưa vào được cuộc gọi nhóm nên thẻ chỉ báo đang diễn ra, không có nút. */
@Composable
private fun GroupCallCard(g: MsgExtra.GroupCall) {
    CardShell { CardHead(if (g.video) ZfIcons.Video else ZfIcons.Phone, "Cuộc gọi nhóm", "Đang diễn ra") }
}

@Composable
private fun LocationCard(l: MsgExtra.Location, from: String, mine: Boolean, open: (MsgExtra.Location) -> Unit) {
    val ended = l.live && (l.ended || (l.expiresAt > 0 && l.expiresAt <= System.currentTimeMillis()))
    val who = if (mine) "Bạn" else from
    val sub = when {
        ended -> "Đã kết thúc chia sẻ"
        l.live -> "$who đã bắt đầu chia sẻ"
        else -> "$who đã chia sẻ vị trí"
    }
    CardShell {
        CardHead(ZfIcons.MapPin, if (l.live) "Live Location" else "Vị trí", sub)
        CardButton("Xem vị trí") { open(l) }
    }
}

@Composable
private fun ContactCard(user: String, openProfile: (String) -> Unit) {
    CardShell {
        Row(
            Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp, bottom = 10.dp),
            Arrangement.spacedBy(12.dp),
            Alignment.CenterVertically,
        ) {
            Avatar(user, user, 40.dp, fill = AvatarFill, strong = true)
            Column {
                Text(user, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Danh thiếp · @$user", color = CardSub, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        CardButton("Xem hồ sơ") { openProfile(user) }
    }
}

/** Thiệp: chỉ tiêu đề và lời chúc, chưa vẽ các mẫu trang trí của web. */
@Composable
private fun GreetingCard(c: MsgExtra.Card) {
    CardShell {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (c.title.isNotEmpty()) Text(c.title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (c.text.isNotEmpty()) Text(c.text, color = Color.White, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun StickerImage(s: MsgExtra.Sticker) {
    val env = LocalMediaEnv.current
    val side = if (LocalConfiguration.current.screenWidthDp <= 380) 116.dp else 136.dp
    AsyncImage(
        model = ImageRequest.Builder(LocalContext.current).data(env.urls.sticker(s.pack, s.id)).build(),
        contentDescription = "Sticker",
        imageLoader = env.imageLoader,
        modifier = Modifier.size(side),
    )
}

/** Thẻ thông báo trắng của đoạn zFamily: đầu thẻ, tiêu đề, thân bài ngắt đoạn theo dòng trống. */
@Composable
private fun OfficialCard(m: Msg, o: MsgExtra.Official, openProfile: (String) -> Unit) {
    Column(
        Modifier.fillMaxWidth(0.86f).padding(horizontal = 10.dp).clip(RoundedCornerShape(18.dp)).background(Color.White)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Row(Modifier.zfFadeClickable { openProfile(m.from) }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Avatar(m.from, m.from, 32.dp, shape = RoundedCornerShape(26), fill = AvatarFill, strong = true)
            Column {
                Text(m.from, color = OfficialInk, fontSize = 13.6.sp, fontWeight = FontWeight.Bold)
                Text((if (o.update) "Cập nhật mới" else "Lời cảm ơn") + " · " + at(m.time, HHMM_DATE), color = OfficialSub, fontSize = 11.sp)
            }
        }
        if (o.title.isNotEmpty()) Text(o.title, color = OfficialInk, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        m.text.split(PARAGRAPH).filter { it.isNotBlank() }.forEach {
            Text(it.trim(), color = OfficialInk, fontSize = 13.4.sp, lineHeight = 20.sp)
        }
    }
}
