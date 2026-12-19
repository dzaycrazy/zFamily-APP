package org.dzaycrazy.zfamily.next.data.repo

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.dzaycrazy.zfamily.next.data.media.UriBody
import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.HttpError
import org.dzaycrazy.zfamily.next.domain.model.Profile
import org.dzaycrazy.zfamily.next.domain.model.ProfileForm
import org.dzaycrazy.zfamily.next.domain.model.ProfileImage
import org.dzaycrazy.zfamily.next.domain.model.UserProfile
import org.dzaycrazy.zfamily.next.domain.repo.ProfileRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    private val remote: ZfRemote,
    @ApplicationContext private val ctx: Context,
) : ProfileRepository {
    override suspend fun load(): Profile = remote.profile()
    override suspend fun user(user: String): UserProfile = remote.userProfile(user)
    override suspend fun save(displayName: String, pronouns: String, bio: String) = remote.saveProfile(displayName, pronouns, bio)
    override suspend fun setBannerColor(hex: String) = remote.setBannerColor(hex)
    override suspend fun removeImage(kind: ProfileImage) = remote.removeProfileImage(kind.path)

    override suspend fun uploadImage(kind: ProfileImage, uri: String): String = withContext(Dispatchers.IO) {
        val u = Uri.parse(uri)
        val cr = ctx.contentResolver
        val size = UriBody.sizeOf(cr, u)
        if (size == 0L) throw HttpError(422, "Tệp rỗng")
        if (size > ProfileForm.IMAGE_MAX_BYTES) throw HttpError(413, "Ảnh quá nặng")
        val mime = cr.getType(u)
        if (mime != null && !mime.startsWith("image/")) throw HttpError(422, "Tệp không phải ảnh")
        remote.uploadProfileImage(kind.path, UriBody(cr, u, mime, size))
    }
}
