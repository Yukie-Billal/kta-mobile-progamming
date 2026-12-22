package com.example.myapplication

import com.example.myapplication.auth.AuthManager
import com.example.myapplication.auth.TokenStore
import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.SupabaseApiService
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
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthManagerRoleUnitTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SupabaseApiService
    private lateinit var tokenStore: FakeTokenStore
    private lateinit var userDao: InMemoryUserDao
    private lateinit var rwUnitDao: InMemoryRwUnitDao

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "test-anon-key",
            enableAuthenticator = false
        )
        tokenStore = FakeTokenStore()
        userDao = InMemoryUserDao()
        rwUnitDao = InMemoryRwUnitDao()
        SupabaseClient.clearAccessToken()
    }

    @After
    fun tearDown() {
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    private fun createAuthManager(autoRestore: Boolean = false): AuthManager {
        val dispatcher = UnconfinedTestDispatcher()
        return AuthManager.createForTest(
            tokenStore = tokenStore,
            api = api,
            userRepository = UserRepository(userDao, api),
            rwUnitRepository = RwUnitRepository(rwUnitDao, api),
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            autoRestore = autoRestore
        )
    }

    @Test
    fun loginWithEmail_mapsAllFourRolesCorrectly() = runTest {
        val roleCases = listOf(
            "warga" to UserRole.WARGA,
            "petugas" to UserRole.PETUGAS_LAPANGAN,
            "admin" to UserRole.ADMIN_GUDANG,
            "super_admin" to UserRole.SUPER_ADMIN
        )

        for ((dbRole, expectedRole) in roleCases) {
            val authManager = createAuthManager()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"access_token":"jwt-$dbRole","refresh_token":"ref-$dbRole","user":{"id":"u-$dbRole","email":"$dbRole@bsb.id"}}""")
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""[{"id":"u-$dbRole","full_name":"User $dbRole","role":"$dbRole","rw_unit_id":"rw-1","address":"Bandung"}]""")
            )

            val result = CompletableDeferred<Pair<Boolean, String?>>()
            authManager.loginWithEmail("$dbRole@bsb.id", "Password123") { ok, err ->
                result.complete(ok to err)
            }
            val (ok, err) = result.await()
            assertTrue("Expected login success for $dbRole, got $err", ok)
            assertNull(err)
            assertTrue(authManager.isLoggedIn.value)
            assertEquals(expectedRole, authManager.activeRole.value)
            assertEquals(expectedRole, authManager.currentUser.value?.role)
        }
    }

    private suspend fun register(signupBody: String): Pair<Boolean, String?> {
        server.enqueue(MockResponse().setBody(signupBody))
        val result = CompletableDeferred<Pair<Boolean, String?>>()
        createAuthManager().registerWarga("Rina", "rina@bsb.id", "081355566677", "Sandi#123", "rw-1", "Jl. A") { ok, msg ->
            result.complete(ok to msg)
        }
        return result.await()
    }

    @Test
    fun registerWarga_whenEmailConfirmationRequired_reportsSuccess() = runTest {
        val (ok, msg) = register("""{"id":"u-9","email":"rina@bsb.id","identities":[{"id":"i-1"}]}""")

        assertTrue(msg, ok)
        assertTrue(msg!!.contains("verifikasi email"))
        assertNull(tokenStore.getAccessToken())
    }

    @Test
    fun registerWarga_whenEmailAlreadyRegistered_reportsError() = runTest {
        val (ok, msg) = register("""{"id":"u-9","email":"rina@bsb.id","identities":[]}""")

        assertFalse(ok)
        assertTrue(msg!!.contains("sudah terdaftar"))
    }

    @Test
    fun loginWithEmail_whenProfileReturns500_cancelsLoginAndClearsToken() = runTest {
        val authManager = createAuthManager()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"jwt-1","refresh_token":"ref-1","user":{"id":"u-1","email":"petugas@bsb.id"}}""")
        )
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"DB error"}"""))

        val result = CompletableDeferred<Pair<Boolean, String?>>()
        authManager.loginWithEmail("petugas@bsb.id", "Password123") { ok, err ->
            result.complete(ok to err)
        }
        val (ok, err) = result.await()

        assertFalse(ok)
        assertTrue(err?.contains("Gagal memuat profil", ignoreCase = true) == true)
        assertFalse(authManager.isLoggedIn.value)
        assertEquals(UserRole.WARGA, authManager.activeRole.value)
        assertNull(authManager.currentUser.value)
        assertNull(tokenStore.getAccessToken())
        assertNull(SupabaseClient.getAccessToken())
        assertEquals(0, userDao.items.value.size)
    }

    @Test
    fun loginWithEmail_whenProfileEmpty_cancelsLoginAndClearsToken() = runTest {
        val authManager = createAuthManager()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"jwt-1","refresh_token":"ref-1","user":{"id":"u-1","email":"admin@bsb.id"}}""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

        val result = CompletableDeferred<Pair<Boolean, String?>>()
        authManager.loginWithEmail("admin@bsb.id", "Password123") { ok, err ->
            result.complete(ok to err)
        }
        val (ok, err) = result.await()

        assertFalse(ok)
        assertTrue(err?.contains("Profil akun tidak ditemukan", ignoreCase = true) == true)
        assertFalse(authManager.isLoggedIn.value)
        assertEquals(UserRole.WARGA, authManager.activeRole.value)
        assertNull(tokenStore.getAccessToken())
        assertNull(SupabaseClient.getAccessToken())
        assertEquals(0, userDao.items.value.size)
    }

    @Test
    fun loginWithEmail_whenProfileDisconnects_cancelsLoginAndClearsToken() = runTest {
        val authManager = createAuthManager()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"jwt-1","refresh_token":"ref-1","user":{"id":"u-1","email":"admin@bsb.id"}}""")
        )
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))

        val result = CompletableDeferred<Pair<Boolean, String?>>()
        authManager.loginWithEmail("admin@bsb.id", "Password123") { ok, err ->
            result.complete(ok to err)
        }
        val (ok, _) = result.await()

        assertFalse(ok)
        assertFalse(authManager.isLoggedIn.value)
        assertNull(tokenStore.getAccessToken())
        assertNull(SupabaseClient.getAccessToken())
    }

    @Test
    fun restoreSession_whenProfileMissingAndNoCache_doesNotGuessWargaAndClearsTokens() = runTest {
        tokenStore.saveSession("old-access", "old-refresh", "u-1", "admin@bsb.id")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"new-access","refresh_token":"new-refresh","user":{"id":"u-1","email":"admin@bsb.id"}}""")
        )
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"error"}"""))

        val authManager = createAuthManager(autoRestore = false)
        authManager.restoreSession().join()

        assertFalse(authManager.isLoggedIn.value)
        assertNull(authManager.currentUser.value)
        assertNull(tokenStore.getAccessToken())
        assertNull(SupabaseClient.getAccessToken())
    }

    @Test
    fun loginWithEmail_lockoutOnlyCountsCredentialFailuresNotNetworkErrors() = runTest {
        val authManager = createAuthManager()

        // Network failure should NOT increment failedAttempts
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val netRes = CompletableDeferred<Pair<Boolean, String?>>()
        authManager.loginWithEmail("warga@bsb.id", "Password123") { ok, err -> netRes.complete(ok to err) }
        assertFalse(netRes.await().first)
        assertEquals(0, authManager.failedAttempts.value)

        // Credential failure (400) SHOULD increment failedAttempts
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))
        val credRes = CompletableDeferred<Pair<Boolean, String?>>()
        authManager.loginWithEmail("warga@bsb.id", "WrongPass") { ok, err -> credRes.complete(ok to err) }
        assertFalse(credRes.await().first)
        assertEquals(1, authManager.failedAttempts.value)
    }

    @Test
    fun onProfileSynced_updatesActiveRole_andEmitsNoticeOnDowngrade() = runTest {
        val authManager = createAuthManager()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"jwt-admin","refresh_token":"ref-admin","user":{"id":"u-1","email":"admin@bsb.id"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"u-1","full_name":"Admin","role":"admin","rw_unit_id":"rw-1"}]""")
        )
        val loginDone = CompletableDeferred<Boolean>()
        authManager.loginWithEmail("admin@bsb.id", "Password123") { ok, _ -> loginDone.complete(ok) }
        assertTrue(loginDone.await())
        assertEquals(UserRole.ADMIN_GUDANG, authManager.activeRole.value)

        // Role downgraded by Super Admin to warga
        val downgradedUser = authManager.currentUser.value!!.copy(role = UserRole.WARGA)
        authManager.onProfileSynced(downgradedUser)

        assertEquals(UserRole.WARGA, authManager.activeRole.value)
        assertEquals("Hak akses akun Anda berubah", authManager.roleChangeNotice.value)
        authManager.consumeRoleChangeNotice()
        assertNull(authManager.roleChangeNotice.value)
    }

    @Test
    fun logout_callsServerLogoutEndpoint_clearsStateAndCache_andJoinsBeforeNextLogin() = runTest {
        var cacheClearedCount = 0
        val dispatcher = UnconfinedTestDispatcher()
        val authManager = AuthManager.createForTest(
            tokenStore = tokenStore,
            api = api,
            userRepository = UserRepository(userDao, api),
            rwUnitRepository = RwUnitRepository(rwUnitDao, api),
            clearUserCacheAction = {
                cacheClearedCount++
                userDao.clearAll()
            },
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            autoRestore = false
        )

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"access_token":"jwt-petugas","refresh_token":"ref-petugas","user":{"id":"u-1","email":"p@bsb.id"}}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"u-1","full_name":"Petugas","role":"petugas","rw_unit_id":"rw-1"}]""")
        )
        val loginDone = CompletableDeferred<Boolean>()
        authManager.loginWithEmail("p@bsb.id", "Password123") { ok, _ -> loginDone.complete(ok) }
        assertTrue(loginDone.await())
        server.takeRequest()
        server.takeRequest()

        server.enqueue(MockResponse().setResponseCode(204))
        authManager.logout().join()

        assertFalse(authManager.isLoggedIn.value)
        assertNull(authManager.currentUser.value)
        assertEquals(UserRole.WARGA, authManager.activeRole.value)
        assertNull(tokenStore.getAccessToken())
        assertNull(SupabaseClient.getAccessToken())
        assertEquals(1, cacheClearedCount)

        val logoutReq = server.takeRequest()
        assertEquals("POST", logoutReq.method)
        assertEquals("/auth/v1/logout?scope=local", logoutReq.path)
        assertEquals("Bearer jwt-petugas", logoutReq.getHeader("Authorization"))
    }

    @Test
    fun logout_whenServerReturnsErrorOrNetworkFails_doesNotThrowAndClearsLocalState() = runTest {
        val failureCases = listOf(
            MockResponse().setResponseCode(401).setBody("""{"message":"Invalid JWT"}"""),
            MockResponse().setResponseCode(500).setBody("""{"message":"Server error"}"""),
            MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
        )

        var refreshCalled = false
        try {
            val dispatcher = UnconfinedTestDispatcher()
            val authApi = SupabaseClient.createApiService(
                baseUrl = server.url("/").toString(),
                anonKey = "test-anon-key",
                enableAuthenticator = true
            )

            for (failureResponse in failureCases) {
                var cacheClearedCount = 0
                val authManager = AuthManager.createForTest(
                    tokenStore = tokenStore,
                    api = authApi,
                    userRepository = UserRepository(userDao, authApi),
                    rwUnitRepository = RwUnitRepository(rwUnitDao, authApi),
                    clearUserCacheAction = {
                        cacheClearedCount++
                        userDao.clearAll()
                    },
                    ioDispatcher = dispatcher,
                    mainDispatcher = dispatcher,
                    autoRestore = false
                )
                // Register after AuthManager init (which sets its own callback) to verify authenticator skips /auth/v1/logout
                SupabaseClient.setTokenRefreshCallback {
                    refreshCalled = true
                    "refreshed-jwt"
                }

                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"access_token":"jwt-user","refresh_token":"ref-user","user":{"id":"u-1","email":"w@bsb.id"}}""")
                )
                server.enqueue(
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"id":"u-1","full_name":"Warga","role":"warga","rw_unit_id":"rw-1"}]""")
                )

                val loginDone = CompletableDeferred<Boolean>()
                authManager.loginWithEmail("w@bsb.id", "Password123") { ok, _ -> loginDone.complete(ok) }
                assertTrue(loginDone.await())
                server.takeRequest()
                server.takeRequest()

                server.enqueue(failureResponse)
                authManager.logout().join()

                assertFalse(authManager.isLoggedIn.value)
                assertNull(authManager.currentUser.value)
                assertEquals(UserRole.WARGA, authManager.activeRole.value)
                assertNull(tokenStore.getAccessToken())
                assertNull(tokenStore.getRefreshToken())
                assertNull(SupabaseClient.getAccessToken())
                assertEquals(1, cacheClearedCount)

                val logoutReq = server.takeRequest()
                assertEquals("/auth/v1/logout?scope=local", logoutReq.path)
            }
            assertFalse("Authenticator must not refresh token on /auth/v1/logout", refreshCalled)
        } finally {
            SupabaseClient.setTokenRefreshCallback(null)
        }
    }
}

private class FakeTokenStore : TokenStore {
    private var accessToken: String? = null
    private var refreshToken: String? = null
    private var userId: String? = null
    private var email: String? = null

    override fun saveSession(accessToken: String, refreshToken: String?, userId: String, email: String) {
        this.accessToken = accessToken
        if (!refreshToken.isNullOrBlank()) {
            this.refreshToken = refreshToken
        }
        this.userId = userId
        this.email = email
    }

    override fun getAccessToken(): String? = accessToken
    override fun getRefreshToken(): String? = refreshToken
    override fun getUserId(): String? = userId
    override fun getUserEmail(): String? = email

    override fun clear() {
        accessToken = null
        refreshToken = null
        userId = null
        email = null
    }
}

private class InMemoryUserDao : UserDao {
    val items = MutableStateFlow<List<UserEntity>>(emptyList())
    override fun getAllUsers(): Flow<List<UserEntity>> = items
    override suspend fun getAllUsersSync(): List<UserEntity> = items.value
    override fun getUserById(userId: String): Flow<UserEntity?> =
        items.map { list -> list.firstOrNull { it.id == userId } }
    override suspend fun getUserByIdSync(userId: String): UserEntity? =
        items.value.firstOrNull { it.id == userId }
    override fun getUsersByRole(roleName: String): Flow<List<UserEntity>> =
        items.map { list -> list.filter { it.role.name == roleName } }
    override suspend fun insertUser(user: UserEntity) {
        items.value = items.value.filterNot { it.id == user.id } + user
    }
    override suspend fun insertUsers(users: List<UserEntity>) {
        items.value = users
    }
    override suspend fun clearAll() {
        items.value = emptyList()
    }
}

private class InMemoryRwUnitDao : RwUnitDao {
    val items = MutableStateFlow<List<RwUnitEntity>>(emptyList())
    override fun getAllRwUnits(): Flow<List<RwUnitEntity>> = items
    override suspend fun getRwUnitById(id: String): RwUnitEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>) {
        items.value = rwUnits
    }
    override suspend fun clearAll() {
        items.value = emptyList()
    }
}
