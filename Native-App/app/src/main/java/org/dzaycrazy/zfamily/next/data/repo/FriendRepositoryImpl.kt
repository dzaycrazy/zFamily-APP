package org.dzaycrazy.zfamily.next.data.repo

import org.dzaycrazy.zfamily.next.data.remote.ZfRemote
import org.dzaycrazy.zfamily.next.domain.model.FriendAction
import org.dzaycrazy.zfamily.next.domain.model.FriendLists
import org.dzaycrazy.zfamily.next.domain.model.Person
import org.dzaycrazy.zfamily.next.domain.repo.FriendRepository
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FriendRepositoryImpl @Inject constructor(private val remote: ZfRemote) : FriendRepository {
    override suspend fun act(action: FriendAction, user: String) = remote.friendAction(action, user)
    override suspend fun openDm(user: String): String = remote.openDm(user)
    override suspend fun search(query: String): List<Person> = remote.searchPeople(query.trim())
    override suspend fun suggestions(): List<Person> = remote.suggestions()
    override suspend fun lists(): FriendLists = remote.friendLists()
    override suspend fun createGroup(name: String, members: List<String>): String = remote.createGroup(name.trim(), members)
}
