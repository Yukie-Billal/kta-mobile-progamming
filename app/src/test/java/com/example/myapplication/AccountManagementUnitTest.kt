package com.example.myapplication

import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountManagementUnitTest {

    private lateinit var server: MockWebServer
    private lateinit var dao: AccountFakeUserDao
    private lateinit var repo: UserRepository

    private val warga = User("u-1", "Lama", "lama@bsb.id", "+6281300000001", UserRole.WARGA, "rw-1", address = "Jl. A")

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        dao = AccountFakeUserDao()
        repo = UserRepository(dao, SupabaseClient.createApiService(server.url("/").toString(), "test-anon-key"))
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun updateProfile_usesRpcInsteadOfPatchingProfiles() = runTest {
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setBody("""[{"id":"u-1","full_name":"Baru","phone_number":"+6281300000009","role":"warga","rw_unit_id":"rw-2"}]"""))

        val saved = repo.updateProfile(warga, "Baru", "+6281300000009", "Jl. B", "rw-2").getOrThrow()

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/rest/v1/rpc/update_profile", req.path)
        assertTrue(req.body.readUtf8().contains("\"p_rw_unit_id\":\"rw-2\""))
        assertEquals("Baru", saved.name)
        assertEquals("lama@bsb.id", saved.email)
        assertEquals("rw-2", dao.items.value.single().rwUnitId)
    }

    @Test
    fun updateProfile_whenServerRejects_keepsCacheAndShowsServerMessage() = runTest {
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"code":"42501","message":"Anda tidak berhak mengubah profil ini"}"""))

        val error = repo.updateProfile(warga, "X", "+6281300000009", "Jl. B", "rw-2").exceptionOrNull()!!

        assertEquals("Anda tidak berhak mengubah profil ini", SupabaseErrorParser.parseErrorMessage(error))
        assertTrue(dao.items.value.isEmpty())
    }

    @Test
    fun createAccount_callsEdgeFunctionWithDbRole_andSyncsEmails() = runTest {
        server.enqueue(MockResponse().setBody("""{"user_id":"u-2"}"""))
        server.enqueue(MockResponse().setBody("""[{"id":"u-2","full_name":"Kurir","role":"petugas"}]"""))
        server.enqueue(MockResponse().setBody("""[{"id":"u-2","email":"kurir@bsb.id"}]"""))

        val result = repo.createAccount("Kurir", "kurir@bsb.id", "+6281300000002", "Sandi#123", UserRole.PETUGAS_LAPANGAN, "rw-1", "Jl. C")

        assertTrue(result.isSuccess)
        val req = server.takeRequest()
        assertEquals("/functions/v1/manage-accounts", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"action\":\"create\""))
        assertTrue(body.contains("\"role\":\"petugas\""))
        assertEquals("kurir@bsb.id", dao.items.value.single().email)
    }

    @Test
    fun changeEmail_sendsPasswordOnlyWhenProvided() = runTest {
        server.enqueue(MockResponse().setBody("""{"user_id":"u-1"}"""))
        server.enqueue(MockResponse().setBody("""{"user_id":"u-1"}"""))

        repo.changeEmail(warga, "baru@bsb.id", "Sandi#123").getOrThrow()
        repo.changeEmail(warga, "baru2@bsb.id", null).getOrThrow()

        assertTrue(server.takeRequest().body.readUtf8().contains("\"current_password\":\"Sandi#123\""))
        assertFalse(server.takeRequest().body.readUtf8().contains("current_password"))
        assertEquals("baru2@bsb.id", dao.items.value.single().email)
    }
}

private class AccountFakeUserDao : UserDao {
    val items = MutableStateFlow<List<UserEntity>>(emptyList())
    override fun getAllUsers(): Flow<List<UserEntity>> = items
    override suspend fun getAllUsersSync(): List<UserEntity> = items.value
    override fun getUserById(userId: String): Flow<UserEntity?> = items.map { l -> l.firstOrNull { it.id == userId } }
    override suspend fun getUserByIdSync(userId: String): UserEntity? = items.value.firstOrNull { it.id == userId }
    override fun getUsersByRole(roleName: String): Flow<List<UserEntity>> = items.map { l -> l.filter { it.role.name == roleName } }
    override suspend fun insertUser(user: UserEntity) { items.value = items.value.filterNot { it.id == user.id } + user }
    override suspend fun insertUsers(users: List<UserEntity>) { users.forEach { insertUser(it) } }
    override suspend fun clearAll() { items.value = emptyList() }
}
