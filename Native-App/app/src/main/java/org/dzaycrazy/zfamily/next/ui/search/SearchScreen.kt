package org.dzaycrazy.zfamily.next.ui.search

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.dzaycrazy.zfamily.next.ui.feed.PostCard
import org.dzaycrazy.zfamily.next.ui.kit.ZfButton
import org.dzaycrazy.zfamily.next.ui.kit.ZfEmpty
import org.dzaycrazy.zfamily.next.ui.kit.ZfLetter
import org.dzaycrazy.zfamily.next.ui.kit.ZfMediaBox
import org.dzaycrazy.zfamily.next.ui.sample.Sample

private val TABS = listOf("Nổi bật", "Mới nhất", "Mọi người", "Phương tiện")

/**
 * Tab Tìm kiếm (UI tĩnh). Ba trạng thái như web (`search-markup.html`): Gần đây (ô trống),
 * Gợi ý (đang gõ), Kết quả (có hàng tab Nổi bật / Mới nhất / Mọi người / Phương tiện).
 */
@Composable
fun SearchScreen(onOpenUser: (String) -> Unit = {}) {
    var input by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var tab by rememberSaveable { mutableStateOf(0) }
    val recent = remember { mutableStateListOf<String>().apply { addAll(Sample.recentSearches) } }

    fun run(q: String) {
        val k = q.trim()
        if (k.isEmpty()) return
        input = k; submitted = k; tab = 0
        recent.remove(k); recent.add(0, k)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it; if (it.trim() != submitted) submitted = "" },
                modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(10.dp),
                placeholder = { Text("Tìm kiếm") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { run(input) }),
                trailingIcon = if (input.isNotEmpty()) ({ TextButton({ input = ""; submitted = "" }) { Text("Xoá") } }) else null, colors = zfFieldColors(),
            )
            if (input.isNotEmpty()) TextButton({ input = ""; submitted = "" }) { Text("Huỷ") }
        }
        when {
            submitted.isNotEmpty() -> Results(tab, { tab = it }, onOpenUser)
            input.isNotBlank() -> Suggestions(Sample.suggestions(input)) { run(it) }
            else -> Recent(recent, onPick = { run(it) }, onFill = { input = it }, onRemove = { recent.remove(it) }, onClear = { recent.clear() })
        }
    }
}

@Composable
private fun Recent(list: List<String>, onPick: (String) -> Unit, onFill: (String) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit) {
    if (list.isEmpty()) { ZfEmpty("Chưa có tìm kiếm nào"); return }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Gần đây", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClear) { Text("Xoá hết") }
            }
        }
        items(list, key = { it }) { q ->
            Row(Modifier.fillMaxWidth().clickable { onPick(q) }.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(q, Modifier.weight(1f).padding(vertical = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                TextButton({ onFill(q) }) { Text("Điền") }
                TextButton({ onRemove(q) }) { Text("Xoá") }
            }
        }
    }
}

@Composable
private fun Suggestions(list: List<String>, onPick: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it }) { s ->
            Text(s, Modifier.fillMaxWidth().clickable { onPick(s) }.padding(horizontal = 16.dp, vertical = 14.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Results(tab: Int, onTab: (Int) -> Unit, onOpenUser: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth()) {
            TABS.forEachIndexed { i, label ->
                Column(Modifier.weight(1f).clickable { onTab(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        label, Modifier.padding(vertical = 12.dp), maxLines = 1, style = MaterialTheme.typography.labelLarge,
                        color = if (i == tab) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    HorizontalDivider(thickness = if (i == tab) 2.dp else 1.dp, color = if (i == tab) MaterialTheme.colorScheme.primary else Color.Transparent)
                }
            }
        }
        when (tab) {
            2 -> LazyColumn(Modifier.fillMaxSize()) {
                items(Sample.people, key = { it.user }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { onOpenUser(p.user) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ZfLetter(p.name, 44.dp, Modifier.padding(end = 12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("@" + p.user, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        ZfButton("Kết bạn", filled = false)
                    }
                }
            }
            3 -> LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                gridItems((1..12).toList()) { n -> ZfMediaBox(if (n % 4 == 0) "Video" else "Ảnh", Modifier.aspectRatio(1f)) }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                val list = if (tab == 1) Sample.posts.reversed() else Sample.posts
                items(list.size, key = { "sp-$tab-$it" }) { PostCard(list[it]) }
            }
        }
    }
}
