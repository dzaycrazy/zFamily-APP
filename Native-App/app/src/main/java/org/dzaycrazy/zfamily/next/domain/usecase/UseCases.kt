package org.dzaycrazy.zfamily.next.domain.usecase

import kotlinx.coroutines.flow.Flow
import org.dzaycrazy.zfamily.next.domain.model.Attachment
import org.dzaycrazy.zfamily.next.domain.model.CallKind
import org.dzaycrazy.zfamily.next.domain.model.LocalMedia
import org.dzaycrazy.zfamily.next.domain.model.Conv
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.model.LoginResult
import org.dzaycrazy.zfamily.next.domain.model.Msg
import org.dzaycrazy.zfamily.next.domain.model.PendingMsg
import org.dzaycrazy.zfamily.next.domain.model.Presence
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.FriendLists
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.model.ProfileImage
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.repo.AuthRepository
import org.dzaycrazy.zfamily.next.domain.repo.CallRepository
import org.dzaycrazy.zfamily.next.domain.repo.ChatRepository
import org.dzaycrazy.zfamily.next.domain.repo.DeviceRepository
import org.dzaycrazy.zfamily.next.domain.repo.DraftRepository
import org.dzaycrazy.zfamily.next.domain.repo.FileFetcher
import org.dzaycrazy.zfamily.next.domain.repo.FriendRepository
import org.dzaycrazy.zfamily.next.domain.repo.ProfileRepository
import javax.inject.Inject

class LoginUseCase @Inject constructor(private val auth: AuthRepository) {
    suspend operator fun invoke(account: String, password: String, remember: Boolean): LoginResult = auth.login(account.trim(), password, remember)
}

class LogoutUseCase @Inject constructor(private val auth: AuthRepository) {
    suspend operator fun invoke() = auth.logout()
}

class ObserveConversationsUseCase @Inject constructor(private val chat: ChatRepository) {
    operator fun invoke(): Flow<List<Conv>> = chat.conversations()
    fun presence(): Flow<Map<String, Presence>> = chat.presence()
}

class ObserveMessagesUseCase @Inject constructor(private val chat: ChatRepository) {
    operator fun invoke(cid: String): Flow<List<Msg>> = chat.messages(cid)
    fun pending(cid: String): Flow<List<PendingMsg>> = chat.pending(cid)
    fun hasMore(cid: String): Flow<Boolean> = chat.hasMore(cid)
    fun seen(cid: String): Flow<Map<String, Long>> = chat.seen(cid)
}

/** Mở một đoạn: tải trang mới nhất rồi đánh dấu đã xem. Lỗi mạng bỏ qua (đã có bản trong Room). */
class OpenChatUseCase @Inject constructor(private val chat: ChatRepository) {
    fun setOpen(cid: String?) = chat.setOpenChat(cid)
    suspend operator fun invoke(cid: String) {
        runCatching { chat.refreshChat(cid) }
        runCatching { chat.markSeen(cid) }
    }
}

class LoadOlderUseCase @Inject constructor(private val chat: ChatRepository) {
    suspend operator fun invoke(cid: String) = chat.loadOlder(cid)
}

/** Chặn tin rỗng (không chữ, không tệp) rồi đưa vào hàng đợi bền. Tin dài thì server tự tách ở 2000 đơn vị UTF-16 (bản sao: Rust `split_message`), app không tự tách. */
class SendMessageUseCase @Inject constructor(private val chat: ChatRepository, private val drafts: DraftRepository) {
    suspend operator fun invoke(cid: String, text: String) {
        val t = text.trim()
        if (t.isNotEmpty() || drafts.count(cid) > 0) chat.enqueue(cid, t)
    }
    suspend fun sendVoice(cid: String, voice: LocalMedia) = chat.enqueueVoice(cid, voice)
    fun progress() = chat.uploadProgress()
    suspend fun retry(clientId: String) = chat.retry(clientId)
    suspend fun discard(clientId: String) = chat.discard(clientId)
}

/** Tệp chờ gửi (bản nháp) của một đoạn chat. */
class DraftMediaUseCase @Inject constructor(private val drafts: DraftRepository) {
    fun media(cid: String) = drafts.media(cid)
    val copying get() = drafts.copying
    suspend fun add(cid: String, uris: List<String>) = drafts.add(cid, uris)
    suspend fun remove(cid: String, i: Int) = drafts.remove(cid, i)
}

/** Tải tệp đính kèm về máy; UI nhận Uri để mở. */
class OpenAttachmentUseCase @Inject constructor(private val files: FileFetcher) {
    suspend operator fun invoke(a: Attachment): String = files.fetch(a)
}

class StartCallUseCase @Inject constructor(private val calls: CallRepository) {
    suspend operator fun invoke(cid: String, kind: CallKind): String = calls.start(cid, kind)
}

class ObserveConnectionUseCase @Inject constructor(private val chat: ChatRepository) {
    operator fun invoke() = chat.connected()
}

class RefreshConversationsUseCase @Inject constructor(private val chat: ChatRepository) {
    suspend operator fun invoke() { runCatching { chat.refreshConversations() } }
}

class MarkSeenUseCase @Inject constructor(private val chat: ChatRepository) {
    suspend operator fun invoke(cid: String) { runCatching { chat.markSeen(cid) } }
}

class ListDevicesUseCase @Inject constructor(private val devices: DeviceRepository) {
    suspend operator fun invoke(): List<Device> = devices.list()
}

class LogoutDeviceUseCase @Inject constructor(private val devices: DeviceRepository) {
    suspend operator fun invoke(id: String) = devices.logout(id)
}

class LoadProfileUseCase @Inject constructor(private val profile: ProfileRepository) {
    suspend operator fun invoke(): Profile = profile.load()
}

class LoadUserProfileUseCase @Inject constructor(private val profile: ProfileRepository) {
    suspend operator fun invoke(user: String): UserProfile = profile.user(user)
}

class SaveProfileUseCase @Inject constructor(private val profile: ProfileRepository) {
    suspend operator fun invoke(displayName: String, pronouns: String, bio: String) = profile.save(displayName.trim(), pronouns.trim(), bio.trim())
}

class SetBannerColorUseCase @Inject constructor(private val profile: ProfileRepository) {
    suspend operator fun invoke(hex: String) = profile.setBannerColor(hex)
}

class UploadProfileImageUseCase @Inject constructor(private val profile: ProfileRepository) {
    suspend operator fun invoke(kind: ProfileImage, uri: String): String = profile.uploadImage(kind, uri)
}

class RemoveProfileImageUseCase @Inject constructor(private val profile: ProfileRepository) {
    suspend operator fun invoke(kind: ProfileImage) = profile.removeImage(kind)
}

class FriendActionUseCase @Inject constructor(private val friends: FriendRepository) {
    suspend operator fun invoke(action: FriendAction, user: String) = friends.act(action, user)
}

class OpenDmUseCase @Inject constructor(private val friends: FriendRepository) {
    suspend operator fun invoke(user: String): String = friends.openDm(user)
}

class SearchPeopleUseCase @Inject constructor(private val friends: FriendRepository) {
    suspend operator fun invoke(query: String): List<Person> = friends.search(query)
}

class LoadSuggestionsUseCase @Inject constructor(private val friends: FriendRepository) {
    suspend operator fun invoke(): List<Person> = friends.suggestions()
}

class LoadFriendListsUseCase @Inject constructor(private val friends: FriendRepository) {
    suspend operator fun invoke(): FriendLists = friends.lists()
}

class CreateGroupUseCase @Inject constructor(private val friends: FriendRepository) {
    suspend operator fun invoke(name: String, members: List<String>): String = friends.createGroup(name, members)
}

class RegisterUseCase @Inject constructor(private val auth: AuthRepository) {
    suspend operator fun invoke(username: String, email: String, password: String): LoginResult = auth.register(username.trim(), email.trim(), password)
}

class RegistrationOpenUseCase @Inject constructor(private val auth: AuthRepository) {
    suspend operator fun invoke(): Boolean? = auth.registerEnabled()
}

class ForgotPasswordUseCase @Inject constructor(private val auth: AuthRepository) {
    suspend operator fun invoke(account: String) = auth.forgotPassword(account.trim())
}
