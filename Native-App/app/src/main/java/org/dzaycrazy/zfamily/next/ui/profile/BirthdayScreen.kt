package org.dzaycrazy.zfamily.next.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.delay
import org.dzaycrazy.zfamily.next.ui.kit.ZfActionRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfChoiceRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfHint
import org.dzaycrazy.zfamily.next.ui.kit.ZfNotice
import org.dzaycrazy.zfamily.next.ui.kit.ZfSection
import org.dzaycrazy.zfamily.next.ui.kit.ZfSwitchRow
import org.dzaycrazy.zfamily.next.ui.kit.ZfTopBar

private val VISIBILITY = listOf("Bạn bè", "Mọi người", "Chỉ mình tôi")

/** Kiểm tra ngày sinh theo `profile.ed.*`: phải có cả ngày và tháng (năm bỏ trống được); trả về lời báo lỗi hoặc rỗng nếu hợp lệ. */
internal fun birthdayError(day: Int, month: Int, year: Int): String {
    if (day == 0 && month == 0) return if (year != 0) "Hãy chọn cả ngày và tháng sinh (năm có thể bỏ trống)." else ""
    if (day == 0 || month == 0) return "Hãy chọn cả ngày và tháng sinh (năm có thể bỏ trống)."
    // Không có năm thì kiểm theo năm nhuận để 29/02 vẫn hợp lệ
    val ym = YearMonth.of(if (year == 0) 2000 else year, month)
    if (day > ym.lengthOfMonth()) return "Ngày sinh không hợp lệ."
    if (year != 0 && LocalDate.of(year, month, day).isAfter(LocalDate.now())) return "Ngày sinh không hợp lệ."
    return ""
}

/** Sửa ngày sinh (phần ngày sinh của "Chỉnh sửa hồ sơ" trên web, UI tĩnh): ngày/tháng/năm, ai thấy, hiện cả năm, xoá. Lưu chưa gửi server. */
@Composable
fun BirthdayScreen(onBack: () -> Unit) {
    var day by remember { mutableIntStateOf(0) }
    var month by remember { mutableIntStateOf(0) }
    var year by remember { mutableIntStateOf(0) }
    var visibility by remember { mutableIntStateOf(0) }
    var showYear by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    val changed = day != 0 || month != 0 || year != 0
    val error = birthdayError(day, month, year)
    val thisYear = LocalDate.now().year

    LaunchedEffect(saved) { if (saved) { delay(900); onBack() } }
    BackHandler(enabled = changed && !saved) { confirmDiscard = true }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            ZfTopBar(
                "Ngày sinh", onBack = { if (changed && !saved) confirmDiscard = true else onBack() },
                action = "Lưu", actionEnabled = changed && error.isEmpty() && !saved, onAction = { saved = true },
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                ZfSection("Ngày sinh")
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Picker("Ngày", day, (1..31).toList(), Modifier.weight(1f)) { day = it }
                    Picker("Tháng", month, (1..12).toList(), Modifier.weight(1f)) { month = it }
                    Picker("Năm", year, (thisYear downTo 1920).toList(), Modifier.weight(1f)) { year = it }
                }
                if (error.isNotEmpty()) Text(error, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                if (day != 0 && month != 0) {
                    ZfSection("Ai thấy ngày sinh")
                    VISIBILITY.forEachIndexed { i, label -> ZfChoiceRow(label, selected = i == visibility) { visibility = i } }
                    ZfSwitchRow("Hiện cả năm sinh", showYear, { showYear = it })
                }
                if (changed) ZfActionRow(summary(day, month, year), "Xoá ngày sinh", danger = true) { day = 0; month = 0; year = 0; showYear = false }
                ZfHint("Mặc định chỉ bạn bè thấy ngày và tháng; năm sinh chỉ mình bạn thấy trừ khi bạn bật hiện năm.")
            }
        }
        ZfNotice(if (saved) "Đã lưu hồ sơ" else "", Modifier.align(Alignment.BottomCenter).padding(bottom = 24.dp))
    }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            text = { Text("Bỏ các thay đổi chưa lưu?") },
            confirmButton = { TextButton({ confirmDiscard = false; onBack() }) { Text("Bỏ thay đổi", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Tiếp tục sửa") } },
        )
    }
}

private fun summary(day: Int, month: Int, year: Int): String =
    listOf(day, month, year).filter { it != 0 }.joinToString("/").ifEmpty { "Chưa chọn" }

/** Ô chọn một số trong danh sách; 0 = chưa chọn. Mục đầu của menu là "Bỏ chọn". */
@Composable
private fun Picker(label: String, value: Int, options: List<Int>, modifier: Modifier, onPick: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        FilledTonalButton({ expanded = true }, Modifier.fillMaxWidth()) { Text(if (value == 0) label else value.toString(), maxLines = 1) }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("—") }, onClick = { onPick(0); expanded = false })
            options.forEach { o -> DropdownMenuItem(text = { Text(o.toString()) }, onClick = { onPick(o); expanded = false }) }
        }
    }
}
