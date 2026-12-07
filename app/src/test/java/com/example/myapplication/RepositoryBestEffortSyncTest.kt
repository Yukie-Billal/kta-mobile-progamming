package com.example.myapplication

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
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.CompletePickupItemParam
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RepositoryBestEffortSyncTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SupabaseApiService

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        SupabaseClient.setAccessToken("jwt-test")
        api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "test-anon",
            enableAuthenticator = false
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    @Test
    fun mutationRepository_requestAndDecideWithdrawal_succeedWhenRpcOkAndSyncFails() = runTest {
        val repo = MutationRepository(BestEffortMutationDao(), api)

        server.enqueue(MockResponse().setResponseCode(200).setBody("\"wd-1\""))
        server.enqueue(MockResponse().setResponseCode(500).setBody("sync failed"))
        val reqRes = repo.requestWithdrawal(50000.0, "BCA: 123", "w-1")
        assertTrue(reqRes.isSuccess)
        assertTrue(repo.lastSyncStale)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"approved"}"""))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val decideRes = repo.decideWithdrawal("wd-1", approve = true)
        assertTrue(decideRes.isSuccess)
        assertTrue(repo.lastSyncStale)
    }

    @Test
    fun pickupRepository_assignAndComplete_succeedWhenRpcOkAndSyncFails() = runTest {
        val repo = PickupRepository(BestEffortPickupDao(), api)

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(500).setBody("sync error"))
        val assignRes = repo.assignCourier("p-1", "c-1")
        assertTrue(assignRes.isSuccess)
        assertTrue(repo.lastSyncStale)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"pickup_id":"p-1","status":"completed","total_actual_weight_kg":5.0,"total_earned_rp":20000.0}""")
        )
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val completeRes = repo.completePickup(
            "p-1",
            listOf(CompletePickupItemParam(wasteCategoryId = "cat-1", actualWeightKg = 5.0))
        )
        assertTrue(completeRes.isSuccess)
        assertTrue(repo.lastSyncStale)
    }

    @Test
    fun wasteRepository_allWrites_succeedWhenRpcOkAndSyncFails() = runTest {
        val repo = WasteRepository(BestEffortWasteDao(), api)

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(repo.updateWastePrice("cat-1", 4000.0, 5500.0).isSuccess)
        assertTrue(repo.lastSyncStale)

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertTrue(repo.adjustWasteStock("cat-1", 10.0, 500.0).isSuccess)
        assertTrue(repo.lastSyncStale)

        server.enqueue(MockResponse().setResponseCode(200).setBody("\"ship-1\""))
        server.enqueue(MockResponse().setResponseCode(503))
        assertTrue(repo.shipToFactory("cat-1", 10.0, "Pabrik A").isSuccess)
        assertTrue(repo.lastSyncStale)
    }

    @Test
    fun userAndRwUnitRepositories_writesSucceedWhenServerOkAndSyncFails() = runTest {
        val userRepo = UserRepository(BestEffortUserDao(), api)
        val rwRepo = RwUnitRepository(BestEffortRwDao(), api)

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(userRepo.setUserRole("u-1", UserRole.ADMIN_GUDANG).isSuccess)
        assertTrue(userRepo.lastSyncStale)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"rw-99","code":"rw_99","name":"RW 99","kelurahan":"Dago","kecamatan":"Coblong","city":"Kota Bandung"}]""")
        )
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertTrue(rwRepo.addRwUnit("rw_99", "RW 99", "Dago", "Coblong", "Kota Bandung", "").isSuccess)
        assertTrue(rwRepo.lastSyncStale)
    }

    @Test
    fun adminSync_keepsPendingWithdrawalsOlderThanFirstPage() = runTest {
        val dao = BestEffortMutationDao()
        val repo = MutationRepository(dao, api)

        val pagedWithdrawalsJson = (1..50).joinToString(prefix = "[", postfix = "]") { idx ->
            val status = if (idx % 2 == 0) "approved" else "rejected"
            """{"id":"wd-$idx","warga_id":"w-$idx","amount_rp":20000.0,"destination":"BCA $idx","status":"$status","created_at":"2026-12-06T10:00:00Z"}"""
        }
        val oldPendingJson =
            """[{"id":"wd-old-pending","warga_id":"w-99","amount_rp":75000.0,"destination":"BRI 99","status":"pending","created_at":"2026-11-01T08:00:00Z"}]"""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/rest/v1/savings_ledger") ->
                        MockResponse().setResponseCode(200).setBody("[]")
                    path.contains("/rest/v1/withdrawal_requests") && path.contains("status=eq.pending") ->
                        MockResponse().setResponseCode(200).setBody(oldPendingJson)
                    path.contains("/rest/v1/withdrawal_requests") ->
                        MockResponse().setResponseCode(200).setBody(pagedWithdrawalsJson)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val syncResult = repo.syncWithSupabase()
        assertTrue(syncResult.isSuccess)
        val pendingInRoom = dao.items.value.filter { it.status == MutationStatus.PENDING }
        assertEquals(1, pendingInRoom.size)
        assertEquals("wd-old-pending", pendingInRoom.first().withdrawalId)
    }

    @Test
    fun wargaSync_mergesPendingWithoutDuplicate() = runTest {
        val dao = BestEffortMutationDao()
        val repo = MutationRepository(dao, api)

        val pendingItem =
            """{"id":"wd-dup","warga_id":"w-1","amount_rp":50000.0,"destination":"BCA 1","status":"pending","created_at":"2026-12-06T12:00:00Z"}"""
        val rejectedItem =
            """{"id":"wd-rej","warga_id":"w-1","amount_rp":30000.0,"destination":"BCA 1","status":"rejected","created_at":"2026-12-05T12:00:00Z"}"""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.contains("/rest/v1/savings_ledger") ->
                        MockResponse().setResponseCode(200).setBody("[]")
                    path.contains("/rest/v1/withdrawal_requests") && path.contains("status=eq.pending") ->
                        MockResponse().setResponseCode(200).setBody("[$pendingItem]")
                    path.contains("/rest/v1/withdrawal_requests") ->
                        MockResponse().setResponseCode(200).setBody("[$pendingItem,$rejectedItem]")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val syncResult = repo.syncWithSupabase(wargaIdFilter = "w-1")
        assertTrue(syncResult.isSuccess)
        assertEquals(2, dao.items.value.size)
        assertEquals(1, dao.items.value.count { it.withdrawalId == "wd-dup" })
    }

    @Test
    fun loadMoreMutations_appendsAndReportsHasMore() = runTest {
        val dao = BestEffortMutationDao()
        val repo = MutationRepository(dao, api)

        val page0Ledger = (1..2).joinToString(prefix = "[", postfix = "]") { idx ->
            """{"id":"led-0-$idx","warga_id":"w-1","tx_type":"credit","amount_rp":10000.0,"balance_before_rp":0.0,"balance_after_rp":10000.0,"description":"Setor 0-$idx","created_at":"2026-12-06T12:0${idx}:00Z"}"""
        }
        val page1Ledger = (1..2).joinToString(prefix = "[", postfix = "]") { idx ->
            """{"id":"led-1-$idx","warga_id":"w-1","tx_type":"credit","amount_rp":10000.0,"balance_before_rp":0.0,"balance_after_rp":10000.0,"description":"Setor 1-$idx","created_at":"2026-12-05T12:0${idx}:00Z"}"""
        }
        val page2Ledger =
            """[{"id":"led-2-1","warga_id":"w-1","tx_type":"credit","amount_rp":10000.0,"balance_before_rp":0.0,"balance_after_rp":10000.0,"description":"Setor 2-1","created_at":"2026-12-04T12:00:00Z"}]"""

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val offset = request.requestUrl?.queryParameter("offset")
                val path = request.path.orEmpty()
                return when {
                    path.contains("/rest/v1/savings_ledger") && offset == "0" ->
                        MockResponse().setResponseCode(200).setBody(page0Ledger)
                    path.contains("/rest/v1/savings_ledger") && offset == "2" ->
                        MockResponse().setResponseCode(200).setBody(page1Ledger)
                    path.contains("/rest/v1/savings_ledger") && offset == "4" ->
                        MockResponse().setResponseCode(200).setBody(page2Ledger)
                    path.contains("/rest/v1/withdrawal_requests") ->
                        MockResponse().setResponseCode(200).setBody("[]")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        assertTrue(repo.syncWithSupabase(wargaIdFilter = "w-1", limit = 2, offset = 0).isSuccess)
        assertTrue(repo.lastSyncHasMore)
        assertEquals(2, dao.items.value.size)

        val page1Res = repo.loadMoreMutations(wargaId = "w-1", page = 1, pageSize = 2)
        assertEquals(Result.success(true), page1Res)
        assertEquals(4, dao.items.value.size)
        assertTrue(dao.items.value.any { it.id == "led-0-1" })
        assertTrue(dao.items.value.any { it.id == "led-1-2" })

        val page2Res = repo.loadMoreMutations(wargaId = "w-1", page = 2, pageSize = 2)
        assertEquals(Result.success(false), page2Res)
        assertEquals(5, dao.items.value.size)
    }
}

private class BestEffortMutationDao : MutationDao {
    val items = MutableStateFlow<List<MutationEntity>>(emptyList())
    override fun getAllMutations(): Flow<List<MutationEntity>> = items
    override fun getMutationsByUser(userId: String): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.userId == userId } }
    override fun getMutationsByStatus(status: MutationStatus): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.status == status } }
    override suspend fun insertMutations(mutations: List<MutationEntity>) {
        val byId = items.value.associateBy { it.id }.toMutableMap()
        mutations.forEach { byId[it.id] = it }
        items.value = byId.values.sortedByDescending { it.timestamp }
    }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class BestEffortPickupDao : PickupDao {
    val items = MutableStateFlow<List<PickupRequestEntity>>(emptyList())
    override fun getAllPickupRequests(): Flow<List<PickupRequestEntity>> = items
    override fun getPickupsByResident(residentId: String): Flow<List<PickupRequestEntity>> = items
    override fun getPickupsByCourier(courierId: String): Flow<List<PickupRequestEntity>> = items
    override suspend fun getPickupById(id: String): PickupRequestEntity? = null
    override suspend fun insertPickupRequest(request: PickupRequestEntity) {}
    override suspend fun insertPickupRequests(requests: List<PickupRequestEntity>) { items.value = requests }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class BestEffortWasteDao : WasteDao {
    val items = MutableStateFlow<List<WasteItemEntity>>(emptyList())
    override fun getAllWasteItems(): Flow<List<WasteItemEntity>> = items
    override suspend fun insertWasteItems(items: List<WasteItemEntity>) { this.items.value = items }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class BestEffortUserDao : UserDao {
    val items = MutableStateFlow<List<UserEntity>>(emptyList())
    override fun getAllUsers(): Flow<List<UserEntity>> = items
    override suspend fun getAllUsersSync(): List<UserEntity> = items.value
    override fun getUserById(userId: String): Flow<UserEntity?> = items.map { null }
    override suspend fun getUserByIdSync(userId: String): UserEntity? = null
    override fun getUsersByRole(roleName: String): Flow<List<UserEntity>> = items
    override suspend fun insertUser(user: UserEntity) {}
    override suspend fun insertUsers(users: List<UserEntity>) { items.value = users }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class BestEffortRwDao : RwUnitDao {
    val items = MutableStateFlow<List<RwUnitEntity>>(emptyList())
    override fun getAllRwUnits(): Flow<List<RwUnitEntity>> = items
    override suspend fun getRwUnitById(id: String): RwUnitEntity? = null
    override suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>) { items.value = rwUnits }
    override suspend fun clearAll() { items.value = emptyList() }
}
