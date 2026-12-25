package org.dzaycrazy.zfamily.next.ui.people

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.PeopleText
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.model.Relation
import org.dzaycrazy.zfamily.next.ui.media.AvatarUrl

/** Hàng một người: avatar, tên, @user và nút theo quan hệ. Bấm vào hàng mở hồ sơ. */
@Composable
fun PersonRow(p: Person, busy: Boolean, onOpen: () -> Unit, onAct: (FriendAction) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AvatarUrl(p.avatar, PeopleText.name(p), 44.dp)
        Column(Modifier.weight(1f)) {
            Text(PeopleText.name(p), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(PeopleText.sub(p), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when (p.relation) {
            Relation.None -> Button({ onAct(FriendAction.Request) }, enabled = !busy) { Text("Kết bạn") }
            Relation.PendingOut -> FilledTonalButton({ onAct(FriendAction.Cancel) }, enabled = !busy) { Text("Huỷ lời mời") }
            Relation.PendingIn -> Row {
                Button({ onAct(FriendAction.Accept) }, enabled = !busy) { Text("Chấp nhận") }
                TextButton({ onAct(FriendAction.Reject) }, enabled = !busy) { Text("Từ chối") }
            }
            Relation.Friends -> Text("Bạn bè", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
