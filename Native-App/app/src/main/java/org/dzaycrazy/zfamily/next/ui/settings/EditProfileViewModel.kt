package org.dzaycrazy.zfamily.next.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.dzaycrazy.zfamily.next.domain.model.ProfileForm
import org.dzaycrazy.zfamily.next.domain.model.ProfileImage
import org.dzaycrazy.zfamily.next.domain.usecase.LoadProfileUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.RemoveProfileImageUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.SaveProfileUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.SetBannerColorUseCase
import org.dzaycrazy.zfamily.next.domain.usecase.UploadProfileImageUseCase
import javax.inject.Inject

data class EditUi(
    val loading: Boolean = true,
    val loaded: Boolean = false,
    val user: String = "",
    val name: String = "",
    val pronouns: String = "",
    val bio: String = "",
    val baseName: String = "",
    val basePronouns: String = "",
    val baseBio: String = "",
    val avatar: String = "",
    val banner: String = "",
    val bannerColor: String = "",
    val colorInput: String = "",
    val saving: Boolean = false,
    /** Ảnh đang tải lên hoặc đang xoá. */
    val busy: ProfileImage? = null,
    val colorBusy: Boolean = false,
    val error: String? = null,
) {
    val dirty: Boolean get() = name.trim() != baseName.trim() || pronouns.trim() != basePronouns.trim() || bio.trim() != baseBio.trim()
    val problem: String? get() = ProfileForm.check(name, pronouns, bio)
    val working: Boolean get() = saving || busy != null || colorBusy
    val canSave: Boolean get() = loaded && dirty && problem == null && !working
}

@HiltViewModel
class EditProfileViewModel @Inject constructor(
    private val loadProfile: LoadProfileUseCase,
    private val saveProfile: SaveProfileUseCase,
    private val setBannerColor: SetBannerColorUseCase,
    private val uploadImage: UploadProfileImageUseCase,
    private val removeImage: RemoveProfileImageUseCase,
) : ViewModel() {
    private val _ui = MutableStateFlow(EditUi())
    val ui: StateFlow<EditUi> = _ui.asStateFlow()

    private val _done = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Phát một lần sau khi lưu xong để màn hình đóng lại. */
    val done: SharedFlow<Unit> = _done.asSharedFlow()

    init { load() }

    fun load() {
        if (_ui.value.loaded) return
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            try {
                val p = loadProfile()
                _ui.update {
                    EditUi(
                        loading = false, loaded = true, user = p.user,
                        name = p.displayName, pronouns = p.pronouns, bio = p.bio,
                        baseName = p.displayName, basePronouns = p.pronouns, baseBio = p.bio,
                        avatar = p.avatar, banner = p.banner, bannerColor = p.bannerColor, colorInput = p.bannerColor,
                    )
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    fun setName(v: String) = _ui.update { it.copy(name = v.take(NAME_INPUT_CAP), error = null) }
    fun setPronouns(v: String) = _ui.update { it.copy(pronouns = v.take(PRONOUNS_INPUT_CAP), error = null) }
    fun setBio(v: String) = _ui.update { it.copy(bio = v.take(BIO_INPUT_CAP), error = null) }
    fun setColorInput(v: String) = _ui.update { it.copy(colorInput = v.take(7), error = null) }

    fun save() {
        val s = _ui.value
        if (!s.canSave) return
        viewModelScope.launch {
            _ui.update { it.copy(saving = true, error = null) }
            try {
                saveProfile(s.name, s.pronouns, s.bio)
                _ui.update { it.copy(saving = false, baseName = s.name, basePronouns = s.pronouns, baseBio = s.bio) }
                _done.tryEmit(Unit)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(saving = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    fun pick(kind: ProfileImage, uri: String) {
        if (_ui.value.working) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = kind, error = null) }
            try {
                val url = uploadImage(kind, uri)
                _ui.update {
                    when (kind) {
                        ProfileImage.Avatar -> it.copy(busy = null, avatar = url)
                        // Server xoá màu bìa khi có ảnh bìa (hai thứ loại trừ nhau)
                        ProfileImage.Banner -> it.copy(busy = null, banner = url)
                    }
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = null, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    fun remove(kind: ProfileImage) {
        if (_ui.value.working) return
        viewModelScope.launch {
            _ui.update { it.copy(busy = kind, error = null) }
            try {
                removeImage(kind)
                _ui.update {
                    when (kind) {
                        ProfileImage.Avatar -> it.copy(busy = null, avatar = "")
                        ProfileImage.Banner -> it.copy(busy = null, banner = "")
                    }
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(busy = null, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    /** Đặt màu bìa; server xoá ảnh bìa đang có. */
    fun applyColor() {
        val s = _ui.value
        if (s.working) return
        val hex = ProfileForm.hexColor(s.colorInput)
        if (hex == null) { _ui.update { it.copy(error = "Mã màu gồm 6 ký tự hex, ví dụ #1A2B3C") }; return }
        viewModelScope.launch {
            _ui.update { it.copy(colorBusy = true, error = null) }
            try {
                setBannerColor(hex)
                _ui.update { it.copy(colorBusy = false, bannerColor = hex, colorInput = hex, banner = "") }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                _ui.update { it.copy(colorBusy = false, error = userMessageOf(e) ?: "Có lỗi không xác định") }
            }
        }
    }

    private companion object {
        // Chặn dán quá dài; giới hạn thật (ký tự Unicode) do ProfileForm.check kiểm và hiện bộ đếm
        const val NAME_INPUT_CAP = ProfileForm.NAME_MAX * 2
        const val PRONOUNS_INPUT_CAP = ProfileForm.PRONOUNS_MAX * 2
        const val BIO_INPUT_CAP = ProfileForm.BIO_MAX * 2
    }
}
