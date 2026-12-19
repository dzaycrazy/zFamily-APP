package org.dzaycrazy.zfamily.next.data.repo

import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.model.Device
import org.dzaycrazy.zfamily.next.domain.repo.DeviceRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceRepositoryImpl @Inject constructor(private val remote: ZfRemote) : DeviceRepository {
    override suspend fun list(): List<Device> = remote.devices()
    override suspend fun logout(id: String) = remote.logoutDevice(id)
}
