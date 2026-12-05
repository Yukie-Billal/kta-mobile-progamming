package com.example.myapplication

import com.example.myapplication.auth.AuthManager
import com.example.myapplication.auth.PhoneNormalizer
import com.example.myapplication.auth.TokenStore
import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNormalizerTest {

    @Test
    fun normalize_formatsValidIndonesianNumbers() {
        assertEquals("+6281398765432", PhoneNormalizer.normalize("0813-9876-5432"))
        assertEquals("+6281398765432", PhoneNormalizer.normalize("+62 813 9876 5432"))
        assertEquals("+6281398765432", PhoneNormalizer.normalize("6281398765432"))
        assertEquals("+6281398765432", PhoneNormalizer.normalize("(0813) 9876-5432"))
        assertTrue(PhoneNormalizer.isValid("08123456789"))
    }

    @Test
    fun normalize_rejectsShortNonNumericAndForeignNumbers() {
        assertNull(PhoneNormalizer.normalize("08123"))
        assertNull(PhoneNormalizer.normalize("0813abc9876"))
        assertNull(PhoneNormalizer.normalize("022-1234567"))
        assertNull(PhoneNormalizer.normalize("+14155552671"))
        assertNull(PhoneNormalizer.normalize("   "))
        assertNull(PhoneNormalizer.normalize(null))
        assertFalse(PhoneNormalizer.isValid("12345"))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun registerWarga_mapsDatabaseErrorSavingNewUser_toClearDuplicateMessage() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val api = SupabaseClient.createApiService(
                baseUrl = server.url("/").toString(),
                anonKey = "anon",
                enableAuthenticator = false
            )
            val dispatcher = UnconfinedTestDispatcher()
            val authManager = AuthManager.createForTest(
                tokenStore = object : TokenStore {
                    override fun saveSession(accessToken: String, refreshToken: String?, userId: String, email: String) {}
                    override fun getAccessToken(): String? = null
                    override fun getRefreshToken(): String? = null
                    override fun getUserId(): String? = null
                    override fun getUserEmail(): String? = null
                    override fun clear() {}
                },
                api = api,
                userRepository = UserRepository(NoopUserDao(), api),
                rwUnitRepository = RwUnitRepository(NoopRwDao(), api),
                ioDispatcher = dispatcher,
                mainDispatcher = dispatcher,
                autoRestore = false
            )

            server.enqueue(
                MockResponse()
                    .setResponseCode(500)
                    .setBody("""{"code":500,"msg":"Database error saving new user"}""")
            )

            val done = CompletableDeferred<Pair<Boolean, String?>>()
            authManager.registerWarga(
                name = "Budi",
                email = "budi@bsb.id",
                phone = "0813-9876-5432",
                password = "Password123",
                rwUnitId = "rw-1",
                address = "Jl. Dago"
            ) { ok, msg -> done.complete(ok to msg) }

            val (ok, msg) = done.await()
            assertFalse(ok)
            assertEquals("Nomor WhatsApp atau email sudah terdaftar. Periksa kembali data Anda.", msg)

            val reqBody = server.takeRequest().body.readUtf8()
            assertTrue(reqBody.contains("\"+6281398765432\""))
        } finally {
            server.shutdown()
            SupabaseClient.clearAccessToken()
        }
    }
}

private class NoopUserDao : UserDao {
    private val flow = MutableStateFlow<List<UserEntity>>(emptyList())
    override fun getAllUsers(): Flow<List<UserEntity>> = flow
    override suspend fun getAllUsersSync(): List<UserEntity> = emptyList()
    override fun getUserById(userId: String): Flow<UserEntity?> = flow.map { null }
    override suspend fun getUserByIdSync(userId: String): UserEntity? = null
    override fun getUsersByRole(roleName: String): Flow<List<UserEntity>> = flow
    override suspend fun insertUser(user: UserEntity) {}
    override suspend fun insertUsers(users: List<UserEntity>) {}
    override suspend fun clearAll() {}
}

private class NoopRwDao : RwUnitDao {
    private val flow = MutableStateFlow<List<RwUnitEntity>>(emptyList())
    override fun getAllRwUnits(): Flow<List<RwUnitEntity>> = flow
    override suspend fun getRwUnitById(id: String): RwUnitEntity? = null
    override suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>) {}
    override suspend fun clearAll() {}
}
