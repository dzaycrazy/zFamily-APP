package org.dzaycrazy.zfamily.next.ui.people

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.ui.graphics.Color
import org.dzaycrazy.zfamily.next.ui.skeleton.ListSkeleton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.GroupForm
import org.dzaycrazy.zfamily.next.domain.model.PeopleText
import org.dzaycrazy.zfamily.next.domain.model.ProfileForm
import org.dzaycrazy.zfamily.next.ui.media.AvatarUrl

/** Tạo nhóm: đặt tên và chọn bạn bè (server chỉ cho mời bạn bè). */
@Composable
fun CreateGroupScreen(onBack: () -> Unit, onFindPeople: () -> Unit, onCreated: (String) -> Unit, vm: CreateGroupViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.created.collect(onCreated) }
    val n = ProfileForm.length(ui.name.trim())

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Quay lại") }
            Text("Nhóm mới", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ vm.submit() }, enabled = ui.canCreate) { Text(if (ui.creating) "Đang tạo" else "Tạo") }
        }
        HorizontalDivider(color = Color.Transparent)
        OutlinedTextField(
            value = ui.name, onValueChange = vm::setName, label = { Text("Tên nhóm") }, singleLine = true,
            isError = n > GroupForm.NAME_MAX, supportingText = { Text("$n/${GroupForm.NAME_MAX}") },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), colors = zfFieldColors(),
        )
        OutlinedTextField(
            value = ui.filter, onValueChange = vm::setFilter, label = { Text("Lọc bạn bè") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), colors = zfFieldColors(),
        )
        Text(
            "Đã chọn ${ui.picked.size}", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ui.error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error) }

        when {
            !ui.loaded && ui.loading -> ListSkeleton(rows = 6)
            !ui.loaded -> TextButton({ vm.load() }, Modifier.padding(horizontal = 8.dp)) { Text("Tải lại") }
            ui.friends.isEmpty() -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Chưa có bạn bè để mời", color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onFindPeople) { Text("Tìm người") }
            }
            else -> LazyColumn(Modifier.weight(1f)) {
                items(ui.shown, key = { it.user }) { p ->
                    val on = p.user in ui.picked
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.toggle(p.user) }.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AvatarUrl(p.avatar, PeopleText.name(p), 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(PeopleText.name(p), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@" + p.user, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Checkbox(checked = on, onCheckedChange = { vm.toggle(p.user) })
                    }
                }
            }
        }
    }
}
