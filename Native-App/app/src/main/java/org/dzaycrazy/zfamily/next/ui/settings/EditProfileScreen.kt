package org.dzaycrazy.zfamily.next.ui.settings

import org.dzaycrazy.zfamily.next.ui.kit.zfFieldColors
import androidx.compose.ui.graphics.Color
import org.dzaycrazy.zfamily.next.ui.skeleton.ProfileSkeleton
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.dzaycrazy.zfamily.next.domain.model.ProfileForm
import org.dzaycrazy.zfamily.next.domain.model.ProfileImage
import org.dzaycrazy.zfamily.next.domain.model.ProfileText

/** Sửa hồ sơ của mình: tên, đại từ, tiểu sử, ảnh đại diện, ảnh bìa hoặc màu bìa. Chữ/ảnh lưu lên server khi bấm Lưu (ảnh và màu bìa áp dụng ngay khi chọn). */
@Composable
fun EditProfileScreen(onBack: () -> Unit, vm: EditProfileViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { vm.done.collect { onBack() } }
    fun back() { if (ui.dirty && !ui.saving) confirmDiscard = true else onBack() }
    BackHandler(onBack = ::back)

    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> u?.let { vm.pick(ProfileImage.Avatar, it.toString()) } }
    val pickBanner = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> u?.let { vm.pick(ProfileImage.Banner, it.toString()) } }
    val imagesOnly = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(::back) { Text("Quay lại") }
            Text("Sửa hồ sơ", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton({ vm.save() }, enabled = ui.canSave) { Text(if (ui.saving) "Đang lưu" else "Lưu") }
        }
        HorizontalDivider(color = Color.Transparent)

        if (!ui.loaded) {
            if (ui.loading) ProfileSkeleton(withFields = true)
            else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton({ vm.load() }) { Text("Tải lại") }
            }
            return@Column
        }

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            ProfileHeader(
                banner = ui.banner, bannerColor = ui.bannerColor, avatar = ui.avatar,
                name = ProfileText.nameOf(ui.name, ui.user), handle = ProfileText.handleOf(ui.user, ui.pronouns), bio = ui.bio,
            )
            ui.error?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), color = MaterialTheme.colorScheme.error) }
            ui.problem?.let { Text(it, Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp), color = MaterialTheme.colorScheme.error) }

            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CountedField("Tên hiển thị", ui.name, ProfileForm.NAME_MAX, vm::setName, singleLine = true)
                CountedField("Đại từ", ui.pronouns, ProfileForm.PRONOUNS_MAX, vm::setPronouns, singleLine = true)
                CountedField("Tiểu sử", ui.bio, ProfileForm.BIO_MAX, vm::setBio, singleLine = false)
            }
            HorizontalDivider(color = Color.Transparent)
            ImageRow("Ảnh đại diện", has = ui.avatar.isNotEmpty(), busy = ui.busy == ProfileImage.Avatar, enabled = !ui.working,
                onPick = { pickAvatar.launch(imagesOnly) }, onRemove = { vm.remove(ProfileImage.Avatar) })
            ImageRow("Ảnh bìa", has = ui.banner.isNotEmpty(), busy = ui.busy == ProfileImage.Banner, enabled = !ui.working,
                onPick = { pickBanner.launch(imagesOnly) }, onRemove = { vm.remove(ProfileImage.Banner) })
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = ui.colorInput, onValueChange = vm::setColorInput,
                    label = { Text("Màu bìa") }, placeholder = { Text("#RRGGBB") },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters), colors = zfFieldColors(),
                )
                TextButton({ vm.applyColor() }, enabled = !ui.working && ui.colorInput.isNotBlank()) {
                    Text(if (ui.colorBusy) "Đang áp dụng" else "Áp dụng")
                }
            }
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Bỏ thay đổi?") },
            confirmButton = { TextButton({ confirmDiscard = false; onBack() }) { Text("Bỏ") } },
            dismissButton = { TextButton({ confirmDiscard = false }) { Text("Tiếp tục sửa") } },
        )
    }
}

@Composable
private fun CountedField(label: String, value: String, max: Int, onChange: (String) -> Unit, singleLine: Boolean) {
    val n = ProfileForm.length(value.trim())
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = singleLine, minLines = if (singleLine) 1 else 3, maxLines = if (singleLine) 1 else 8,
        isError = n > max, modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("$n/$max") }, colors = zfFieldColors(),
    )
}

@Composable
private fun ImageRow(label: String, has: Boolean, busy: Boolean, enabled: Boolean, onPick: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (busy) Text("Đang tải", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        else TextButton(onPick, enabled = enabled) { Text(if (has) "Đổi" else "Chọn ảnh") }
        if (has && !busy) TextButton(onRemove, enabled = enabled) { Text("Xoá") }
    }
}
