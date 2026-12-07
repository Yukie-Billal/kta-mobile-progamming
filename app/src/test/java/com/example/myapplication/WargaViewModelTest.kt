package com.example.myapplication

import com.example.myapplication.auth.AuthManager
import com.example.myapplication.auth.TokenStore
import com.example.myapplication.data.local.dao.MutationDao
import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.MutationEntity
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.local.entities.WasteItemEntity
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.MutationType
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import com.example.myapplication.ui.warga.WargaViewModelCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class WargaViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SupabaseApiService
    private lateinit var userDao: TestWargaUserDao
    private lateinit var wasteDao: TestWargaWasteDao
    private lateinit var pickupDao: TestWargaPickupDao
    private lateinit var mutationDao: TestWargaMutationDao
    private lateinit var rwUnitDao: TestWargaRwDao
    private lateinit var coreScope: CoroutineScope
    private lateinit var authManager: AuthManager

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        SupabaseClient.setAccessToken("jwt-warga")
        api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "anon",
            enableAuthenticator = false
        )
        userDao = TestWargaUserDao()
        wasteDao = TestWargaWasteDao()
        pickupDao = TestWargaPickupDao()
        mutationDao = TestWargaMutationDao()
        rwUnitDao = TestWargaRwDao()

        val dispatcher = UnconfinedTestDispatcher()
        coreScope = CoroutineScope(dispatcher + Job())
        authManager = AuthManager.createForTest(
            tokenStore = DummyTokenStore(),
            api = api,
            userRepository = UserRepository(userDao, api),
            rwUnitRepository = RwUnitRepository(rwUnitDao, api),
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            autoRestore = false
        )
    }

    @After
    fun tearDown() {
        coreScope.cancel()
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    private fun createCore(): WargaViewModelCore = WargaViewModelCore(
        userRepository = UserRepository(userDao, api),
        wasteRepository = WasteRepository(wasteDao, api),
        pickupRepository = PickupRepository(pickupDao, api),
        mutationRepository = MutationRepository(mutationDao, api),
        rwUnitRepository = RwUnitRepository(rwUnitDao, api),
        authManager = authManager,
        scope = coreScope,
        sharingStarted = SharingStarted.Eagerly
    )

    @Test
    fun submitPickupRequest_blocksDoubleSubmit_andBlocksWhenRwUnitBlank() = runTest {
        val core = createCore()

        // 1. Empty rwUnitId is blocked immediately
        authManager.onProfileSynced(
            User(
                id = "w-1",
                name = "Siti",
                email = "siti@bsb.id",
                phone = "+628123456789",
                role = UserRole.WARGA,
                rwUnitId = "",
                address = "Jl. Sukajadi",
                balance = 100000.0
            )
        )

        var blockedErr: String? = null
        core.submitPickupRequest("PET 4kg", 4.0, "2026-12-06T07:00:00Z", "14:00 - 16:00 WIB", null, {}, { blockedErr = it })
        assertTrue(blockedErr?.contains("Pilih Unit RW", ignoreCase = true) == true)
        assertEquals(0, server.requestCount)

        // 2. With valid rwUnitId, rapid second submit while first is in-flight is ignored
        authManager.onProfileSynced(
            User(
                id = "w-1",
                name = "Siti",
                email = "siti@bsb.id",
                phone = "+628123456789",
                role = UserRole.WARGA,
                rwUnitId = "rw-1",
                address = "Jl. Sukajadi",
                balance = 100000.0
            )
        )

        val requestStarted = CountDownLatch(1)
        val allowResponse = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.method == "POST") {
                    requestStarted.countDown()
                    allowResponse.await(5, TimeUnit.SECONDS)
                    MockResponse()
                        .setResponseCode(200)
                        .setBody("""[{"id":"p-1","warga_id":"w-1","pickup_address":"Jl. Sukajadi","status":"pending","time_slot":"14:00 - 16:00 WIB","scheduled_at":"2026-12-06T07:00:00Z"}]""")
                } else {
                    MockResponse().setResponseCode(200).setBody("[]")
                }
            }
        }

        val done = CompletableDeferred<Unit>()
        var successCount = 0
        core.submitPickupRequest(
            "PET 4kg", 4.0, "2026-12-06T07:00:00Z", "14:00 - 16:00 WIB", null,
            onSuccess = {
                successCount++
                done.complete(Unit)
            },
            onError = { done.complete(Unit) }
        )
        assertTrue(requestStarted.await(5, TimeUnit.SECONDS))
        assertTrue(core.isSubmitting.value)

        // Second tap while first request is in-flight must be ignored
        core.submitPickupRequest("PET 4kg", 4.0, "2026-12-06T07:00:00Z", "14:00 - 16:00 WIB", null, { successCount++ }, {})

        allowResponse.countDown()
        done.await()

        assertEquals(1, successCount)
        assertFalse(core.isSubmitting.value)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun requestWithdrawal_rejectsBelowMinAndAboveAvailableBalance() = runTest {
        authManager.onProfileSynced(
            User(
                id = "w-1",
                name = "Siti",
                email = "siti@bsb.id",
                phone = "+628123456789",
                role = UserRole.WARGA,
                rwUnitId = "rw-1",
                address = "Jl. Sukajadi",
                balance = 60000.0
            )
        )
        mutationDao.insertMutations(
            listOf(
                MutationEntity(
                    id = "wd_1",
                    userId = "w-1",
                    userName = "Siti",
                    type = MutationType.TARIK_SALDO,
                    amount = 40000.0,
                    timestamp = 1000L,
                    status = MutationStatus.PENDING,
                    description = "Pending",
                    rwUnitId = "rw-1",
                    withdrawalId = "1"
                )
            )
        )
        val core = createCore()

        var minErr: String? = null
        core.requestWithdrawal(5000.0, "BCA: 123", {}, { minErr = it })
        assertTrue(minErr?.contains("Minimal penarikan", ignoreCase = true) == true)

        // Total balance 60k - pending 40k = 20k available; requesting 30k must fail locally
        var balErr: String? = null
        core.requestWithdrawal(30000.0, "BCA: 123", {}, { balErr = it })
        assertTrue(balErr?.contains("tidak mencukupi", ignoreCase = true) == true)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cancelPickup_callsCancelPickupRpc() = runTest {
        authManager.onProfileSynced(
            User(
                id = "w-1",
                name = "Siti",
                email = "siti@bsb.id",
                phone = "+628123456789",
                role = UserRole.WARGA,
                rwUnitId = "rw-1",
                address = "Jl. Sukajadi",
                balance = 60000.0
            )
        )
        val core = createCore()

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

        val done = CompletableDeferred<Boolean>()
        core.cancelPickup("p-99", { done.complete(true) }, { done.complete(false) })
        assertTrue(done.await())

        val req = server.takeRequest()
        assertEquals("/rest/v1/rpc/cancel_pickup", req.path)
        assertTrue(req.body.readUtf8().contains("\"p_pickup_id\":\"p-99\""))
    }

    @Test
    fun loadMoreMutations_loadsNextPageAndGuardsDoubleCall() = runTest {
        authManager.onProfileSynced(
            User(
                id = "w-1",
                name = "Siti",
                email = "siti@bsb.id",
                phone = "+628123456789",
                role = UserRole.WARGA,
                rwUnitId = "rw-1",
                address = "Jl. Sukajadi",
                balance = 100000.0
            )
        )
        val core = createCore()

        val page0Ledger = (1..50).joinToString(prefix = "[", postfix = "]") { idx ->
            val sec = idx.toString().padStart(2, '0')
            """{"id":"led-0-$idx","warga_id":"w-1","tx_type":"credit","amount_rp":5000.0,"balance_before_rp":0.0,"balance_after_rp":5000.0,"description":"Setor 0-$idx","created_at":"2026-12-06T10:00:${sec}Z"}"""
        }
        val page1Ledger =
            """[{"id":"led-1-1","warga_id":"w-1","tx_type":"credit","amount_rp":5000.0,"balance_before_rp":0.0,"balance_after_rp":5000.0,"description":"Setor 1-1","created_at":"2026-12-05T10:00:00Z"}]"""

        val page1Started = CountDownLatch(1)
        val allowPage1Response = CountDownLatch(1)
        var page1Calls = 0

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val offset = request.requestUrl?.queryParameter("offset")
                return when {
                    path.contains("/rest/v1/profiles") ->
                        MockResponse().setResponseCode(200).setBody("""[{"id":"w-1","full_name":"Siti","role":"warga","rw_unit_id":"rw-1","address":"Jl. Sukajadi","current_balance":100000.0}]""")
                    path.contains("/rest/v1/savings_ledger") && offset == "0" ->
                        MockResponse().setResponseCode(200).setBody(page0Ledger)
                    path.contains("/rest/v1/savings_ledger") && offset == "50" -> {
                        page1Calls++
                        page1Started.countDown()
                        allowPage1Response.await(5, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(page1Ledger)
                    }
                    else -> MockResponse().setResponseCode(200).setBody("[]")
                }
            }
        }

        core.refreshData()
        val deadline = System.currentTimeMillis() + 5000
        while (core.isRefreshing.value && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
        assertTrue(core.hasMoreMutations.value)
        assertEquals(50, mutationDao.items.value.size)

        core.loadMoreMutations()
        assertTrue(page1Started.await(5, TimeUnit.SECONDS))
        assertTrue(core.isLoadingMoreMutations.value)

        // Second call while page 1 is still in-flight must be ignored
        core.loadMoreMutations()

        allowPage1Response.countDown()
        val loadMoreDeadline = System.currentTimeMillis() + 5000
        while (core.isLoadingMoreMutations.value && System.currentTimeMillis() < loadMoreDeadline) {
            Thread.sleep(10)
        }

        assertEquals(1, page1Calls)
        assertFalse(core.hasMoreMutations.value)
        assertEquals(51, mutationDao.items.value.size)
    }
}

private class DummyTokenStore : TokenStore {
    override fun saveSession(accessToken: String, refreshToken: String?, userId: String, email: String) {}
    override fun getAccessToken(): String? = null
    override fun getRefreshToken(): String? = null
    override fun getUserId(): String? = null
    override fun getUserEmail(): String? = null
    override fun clear() {}
}

private class TestWargaUserDao : UserDao {
    val items = MutableStateFlow<List<UserEntity>>(emptyList())
    override fun getAllUsers(): Flow<List<UserEntity>> = items
    override suspend fun getAllUsersSync(): List<UserEntity> = items.value
    override fun getUserById(userId: String): Flow<UserEntity?> = items.map { it.firstOrNull { u -> u.id == userId } }
    override suspend fun getUserByIdSync(userId: String): UserEntity? = items.value.firstOrNull { it.id == userId }
    override fun getUsersByRole(roleName: String): Flow<List<UserEntity>> = items
    override suspend fun insertUser(user: UserEntity) { items.value = items.value.filterNot { it.id == user.id } + user }
    override suspend fun insertUsers(users: List<UserEntity>) { items.value = users }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class TestWargaWasteDao : WasteDao {
    val items = MutableStateFlow<List<WasteItemEntity>>(emptyList())
    override fun getAllWasteItems(): Flow<List<WasteItemEntity>> = items
    override suspend fun insertWasteItems(items: List<WasteItemEntity>) { this.items.value = items }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class TestWargaPickupDao : PickupDao {
    val items = MutableStateFlow<List<PickupRequestEntity>>(emptyList())
    override fun getAllPickupRequests(): Flow<List<PickupRequestEntity>> = items
    override fun getPickupsByResident(residentId: String): Flow<List<PickupRequestEntity>> =
        items.map { list -> list.filter { it.residentId == residentId } }
    override fun getPickupsByCourier(courierId: String): Flow<List<PickupRequestEntity>> = items
    override suspend fun getPickupById(id: String): PickupRequestEntity? = null
    override suspend fun insertPickupRequest(request: PickupRequestEntity) { items.value = items.value + request }
    override suspend fun insertPickupRequests(requests: List<PickupRequestEntity>) { items.value = requests }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class TestWargaMutationDao : MutationDao {
    val items = MutableStateFlow<List<MutationEntity>>(emptyList())
    override fun getAllMutations(): Flow<List<MutationEntity>> = items
    override fun getMutationsByUser(userId: String): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.userId == userId } }
    override fun getMutationsByStatus(status: MutationStatus): Flow<List<MutationEntity>> = items
    override suspend fun insertMutations(mutations: List<MutationEntity>) {
        val byId = items.value.associateBy { it.id }.toMutableMap()
        mutations.forEach { byId[it.id] = it }
        items.value = byId.values.sortedByDescending { it.timestamp }
    }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class TestWargaRwDao : RwUnitDao {
    val items = MutableStateFlow<List<RwUnitEntity>>(emptyList())
    override fun getAllRwUnits(): Flow<List<RwUnitEntity>> = items
    override suspend fun getRwUnitById(id: String): RwUnitEntity? = null
    override suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>) { items.value = rwUnits }
    override suspend fun clearAll() { items.value = emptyList() }
}
