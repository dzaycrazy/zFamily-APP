package org.dzaycrazy.zfamily.next.ui.status

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfSegmented
import org.dzaycrazy.zfamily.next.ui.sample.Sample

/**
 * "Người đã xem" tin của mình (web: `statusViewersBackdrop`): tab Đã xem / Cảm xúc / Chưa xem, dòng tóm tắt "N người đã xem trong M người có thể xem".
 * Dữ liệu mẫu; chỉ chủ tin mở được.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatusViewersSheet(onDismiss: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val seen = Sample.viewers
    val reacted = seen.filter { it.reaction.isNotEmpty() }
    val seenNames = seen.map { it.name }.toSet()
    val unseen = Sample.people.filter { it.name !in seenNames }
    val eligible = seen.size + unseen.size
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 8.dp)) {
            Text("Người đã xem", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            Text(
                "${seen.size} người đã xem trong $eligible người có thể xem", Modifier.padding(horizontal = 16.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ZfSegmented(listOf("Đã xem", "Cảm xúc", "Chưa xem"), tab, { tab = it })
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                when (tab) {
                    0 -> if (seen.isEmpty()) ZfEmpty("Chưa có ai xem") else seen.forEach { Person(it.name, it.time) }
                    1 -> if (reacted.isEmpty()) ZfEmpty("Chưa ai thả cảm xúc") else reacted.forEach { Person(it.name, it.reaction) }
                    else -> if (unseen.isEmpty()) ZfEmpty("Mọi người đều đã xem") else unseen.forEach { Person(it.name, "") }
                }
            }
        }
    }
}

@Composable
private fun Person(name: String, trailing: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        ZfLetter(name, 40.dp, Modifier.padding(end = 12.dp))
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
