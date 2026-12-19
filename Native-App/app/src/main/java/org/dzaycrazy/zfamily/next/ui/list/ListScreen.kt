package org.dzaycrazy.zfamily.next.ui.list

import org.dzaycrazy.zfamily.next.ui.skeleton.ListSkeleton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.UnreadText
import org.dzaycrazy.zfamily.next.ui.media.Avatar

@Composable
fun ListScreen(onOpen: (String) -> Unit, onFindPeople: () -> Unit, onNewGroup: () -> Unit, vm: ListViewModel = hiltViewModel()) {
    val convs by vm.convs.collectAsStateWithLifecycle()
    val connected by vm.connected.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tin nhắn", style = MaterialTheme.typography.titleLarge)
                if (!connected) Text("Đang kết nối lại", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onFindPeople) { Text("Tìm người") }
            TextButton(onNewGroup) { Text("Nhóm mới") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (loading && convs.isEmpty()) ListSkeleton(rows = 9, modifier = Modifier.weight(1f))
        else LazyColumn(Modifier.weight(1f)) {
            items(convs, key = { it.id }) { c -> ConvRow(c, me) { onOpen(c.id) } }
        }
    }
}

@Composable
private fun ConvRow(c: Conv, me: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(if (c.kind == "dm") c.members.firstOrNull { it != me } else null, c.name, 44.dp, Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                c.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium,
                fontWeight = if (c.unread > 0) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                c.lastText, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (c.unread > 0) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp)) {
                Text(
                    UnreadText.of(c.unread), color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}
