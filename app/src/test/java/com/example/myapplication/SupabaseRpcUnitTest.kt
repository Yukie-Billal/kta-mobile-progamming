package com.example.myapplication

import com.example.myapplication.data.local.dao.MutationDao
import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.MutationEntity
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.local.entities.WasteItemEntity
import com.example.myapplication.data.model.MutationStatus
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.CompletePickupItemParam
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.remote.SupabaseErrorParser
import com.example.myapplication.data.repository.MutationRepository
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SupabaseRpcUnitTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SupabaseApiService

    private lateinit var pickupDao: FakePickupDao
    private lateinit var mutationDao: FakeMutationDao
    private lateinit var wasteDao: FakeWasteDao
    private lateinit var userDao: FakeUserDao

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        SupabaseClient.setAccessToken("jwt-test-token")
        api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "test-anon-key",
            enableAuthenticator = false
        )
        pickupDao = FakePickupDao()
        mutationDao = FakeMutationDao()
        wasteDao = FakeWasteDao()
        userDao = FakeUserDao()
    }

    @After
    fun tearDown() {
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    @Test
    fun completePickup_callsRpcAndSyncs_andDoesNotMutateRoomWhenServerRejects() = runTest {
        val repo = PickupRepository(pickupDao, api)

        // 1. Failure case: server rejects empty weighing items -> Room remains untouched
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"message":"Item timbangan kosong: minimal satu kategori sampah harus ditimbang (> 0 kg)"}""")
        )
        val failRes = repo.completePickup("pickup-1", emptyList())
        assertTrue(failRes.isFailure)
        val parsedErr = SupabaseErrorParser.parseErrorMessage(failRes.exceptionOrNull()!!)
        assertTrue(parsedErr.contains("Item timbangan kosong"))
        assertEquals(0, pickupDao.items.value.size)

        val failReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/complete_pickup", failReq.path)
        assertEquals("Bearer jwt-test-token", failReq.getHeader("Authorization"))

        // 2. Success case: RPC succeeds then syncWithSupabase refreshes Room
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"pickup_id":"pickup-1","status":"completed","total_actual_weight_kg":10.0,"total_earned_rp":33000.0}""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"pickup-1","warga_id":"w-1","petugas_id":"c-1","scheduled_at":"2026-12-01T07:00:00Z","time_slot":"Hari ini","pickup_address":"Jl. A","status":"completed","total_estimated_weight_kg":10.0,"total_actual_weight_kg":10.0,"total_earned_rp":33000.0}]""")
        )

        val okRes = repo.completePickup(
            "pickup-1",
            listOf(CompletePickupItemParam(wasteCategoryId = "cat-pet", actualWeightKg = 4.0, estimatedWeightKg = 4.0))
        )
        assertTrue(okRes.isSuccess)
        assertEquals(33000.0, okRes.getOrNull()?.totalEarnedRp ?: 0.0, 0.001)
        assertEquals(1, pickupDao.items.value.size)
        assertEquals(10.0, pickupDao.items.value.first().actualWeightKg ?: 0.0, 0.001)

        val rpcReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/complete_pickup", rpcReq.path)
        val rpcBody = rpcReq.body.readUtf8()
        assertTrue(rpcBody.contains("\"p_pickup_id\":\"pickup-1\""))
        assertTrue(rpcBody.contains("\"waste_category_id\":\"cat-pet\""))
    }

    @Test
    fun requestAndDecideWithdrawal_callsRpcsAndMergesPendingWithoutLedgerDuplication() = runTest {
        val repo = MutationRepository(mutationDao, api)

        server.enqueue(MockResponse().setResponseCode(200).setBody("\"wd-100\""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"wd-100","warga_id":"w-1","amount_rp":50000.0,"destination":"BCA: 999","status":"pending"}]""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"wd-100","warga_id":"w-1","amount_rp":50000.0,"destination":"BCA: 999","status":"pending"}]""")
        )

        val reqRes = repo.requestWithdrawal(50000.0, "BCA: 999", "w-1")
        assertTrue(reqRes.isSuccess)
        assertEquals(1, mutationDao.items.value.size)
        assertEquals(MutationStatus.PENDING, mutationDao.items.value.first().status)
        assertEquals("wd-100", mutationDao.items.value.first().withdrawalId)

        val rpcReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/request_withdrawal", rpcReq.path)
        server.takeRequest() // ledger GET
        server.takeRequest() // withdrawal_requests GET
        server.takeRequest() // pending withdrawal_requests GET

        // Approve withdrawal: approved row in withdrawal_requests is skipped because debit is in savings_ledger
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"approved"}"""))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"led-1","warga_id":"w-1","tx_type":"debit","amount_rp":50000.0,"balance_before_rp":100000.0,"balance_after_rp":50000.0,"description":"Penarikan Saldo (BCA: 999)"}]""")
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""[{"id":"wd-100","warga_id":"w-1","amount_rp":50000.0,"destination":"BCA: 999","status":"approved"}]""")
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))

        val decideRes = repo.decideWithdrawal("wd-100", approve = true)
        assertTrue(decideRes.isSuccess)
        assertEquals(1, mutationDao.items.value.size)
        assertEquals(MutationStatus.APPROVED, mutationDao.items.value.first().status)
        assertEquals("led-1", mutationDao.items.value.first().id)

        val decideReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/decide_withdrawal", decideReq.path)
        assertTrue(decideReq.body.readUtf8().contains("\"p_approve\":true"))
    }

    @Test
    fun shipToFactoryAndUpdatePriceAndSetRole_callExpectedRpcs() = runTest {
        val wasteRepo = WasteRepository(wasteDao, api)
        val userRepo = UserRepository(userDao, api)

        server.enqueue(MockResponse().setResponseCode(200).setBody("\"ship-1\""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        val shipRes = wasteRepo.shipToFactory("cat-pet", 50.0, "PT Daur Ulang", "Batch 1")
        assertTrue(shipRes.isSuccess)
        val shipReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/ship_to_factory", shipReq.path)
        assertTrue(shipReq.body.readUtf8().contains("\"p_destination\":\"PT Daur Ulang\""))
        server.takeRequest() // sync waste_categories

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        val priceRes = wasteRepo.updateWastePrice("cat-pet", 4800.0, 6200.0)
        assertTrue(priceRes.isSuccess)
        val priceReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/update_waste_price", priceReq.path)
        assertTrue(priceReq.body.readUtf8().contains("\"p_factory_price\":6200.0"))
        server.takeRequest() // sync waste_categories

        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("[]")) // list_account_emails
        val roleRes = userRepo.setUserRole("u-2", UserRole.PETUGAS_LAPANGAN)
        assertTrue(roleRes.isSuccess)
        val roleReq = server.takeRequest()
        assertEquals("/rest/v1/rpc/set_user_role", roleReq.path)
        assertTrue(roleReq.body.readUtf8().contains("\"p_role\":\"petugas\""))
    }
}

private class FakePickupDao : PickupDao {
    val items = MutableStateFlow<List<PickupRequestEntity>>(emptyList())
    override fun getAllPickupRequests(): Flow<List<PickupRequestEntity>> = items
    override fun getPickupsByResident(residentId: String): Flow<List<PickupRequestEntity>> =
        items.map { list -> list.filter { it.residentId == residentId } }
    override fun getPickupsByCourier(courierId: String): Flow<List<PickupRequestEntity>> =
        items.map { list -> list.filter { it.assignedCourierId == courierId } }
    override suspend fun getPickupById(id: String): PickupRequestEntity? = items.value.firstOrNull { it.id == id }
    override suspend fun insertPickupRequest(request: PickupRequestEntity) {
        items.value = items.value.filterNot { it.id == request.id } + request
    }
    override suspend fun insertPickupRequests(requests: List<PickupRequestEntity>) {
        items.value = requests
    }
    override suspend fun clearAll() {
        items.value = emptyList()
    }
}

private class FakeMutationDao : MutationDao {
    val items = MutableStateFlow<List<MutationEntity>>(emptyList())
    override fun getAllMutations(): Flow<List<MutationEntity>> = items
    override fun getMutationsByUser(userId: String): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.userId == userId } }
    override fun getMutationsByStatus(status: MutationStatus): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.status == status } }
    override suspend fun insertMutations(mutations: List<MutationEntity>) {
        items.value = mutations
    }
    override suspend fun clearAll() {
        items.value = emptyList()
    }
}

private class FakeWasteDao : WasteDao {
    val items = MutableStateFlow<List<WasteItemEntity>>(emptyList())
    override fun getAllWasteItems(): Flow<List<WasteItemEntity>> = items
    override suspend fun insertWasteItems(items: List<WasteItemEntity>) {
        this.items.value = items
    }
    override suspend fun clearAll() {
        items.value = emptyList()
    }
}

private class FakeUserDao : UserDao {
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
