package org.dzaycrazy.zfamily.next.ui.people

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.ui.graphics.Color
import org.dzaycrazy.zfamily.next.ui.skeleton.ListSkeleton
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Tìm người theo tên đăng nhập; chưa gõ gì thì hiện lời mời đang chờ và gợi ý kết bạn. */
@Composable
fun FindPeopleScreen(onBack: () -> Unit, onOpenProfile: (String) -> Unit, vm: FindPeopleViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("Quay lại") }
            Text("Tìm người", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        }
        HorizontalDivider(color = Color.Transparent)
        OutlinedTextField(
            value = ui.query, onValueChange = vm::setQuery,
            label = { Text("Tên đăng nhập") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            trailingIcon = { if (ui.query.isNotEmpty()) TextButton({ vm.setQuery("") }) { Text("Xoá") } },
            modifier = Modifier.fillMaxWidth().padding(16.dp), colors = zfFieldColors(),
        )
        ui.error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.error) }

        LazyColumn(Modifier.weight(1f)) {
            if (ui.searchMode) {
                // Đang tìm từ khoá mới: kết quả cũ mờ đi; chưa có kết quả nào thì hiện hàng chờ
                if (ui.results.isEmpty() && ui.searching) item { ListSkeleton(rows = 4, trailing = true) }
                items(ui.results, key = { "r:" + it.user }) { p ->
                    Box(Modifier.alpha(if (ui.searching) 0.5f else 1f)) { PersonRow(p, p.user in ui.busy, { onOpenProfile(p.user) }) { vm.act(it, p) } }
                }
                if (ui.results.isEmpty() && !ui.searching) item { Hint("Không có kết quả") }
            } else {
                if (ui.incoming.isNotEmpty()) {
                    item { Label("Lời mời") }
                    items(ui.incoming, key = { "i:" + it.user }) { p -> PersonRow(p, p.user in ui.busy, { onOpenProfile(p.user) }) { vm.act(it, p) } }
                }
                if (ui.suggestions.isNotEmpty()) {
                    item { Label("Gợi ý") }
                    items(ui.suggestions, key = { "s:" + it.user }) { p -> PersonRow(p, p.user in ui.busy, { onOpenProfile(p.user) }) { vm.act(it, p) } }
                }
                if (ui.loading) item { ListSkeleton(rows = 6, trailing = true) }
                else if (ui.incoming.isEmpty() && ui.suggestions.isEmpty()) item { Hint("Chưa có gợi ý") }
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Hint(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
