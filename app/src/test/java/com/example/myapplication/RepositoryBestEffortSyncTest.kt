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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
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
}

private class BestEffortMutationDao : MutationDao {
    val items = MutableStateFlow<List<MutationEntity>>(emptyList())
    override fun getAllMutations(): Flow<List<MutationEntity>> = items
    override fun getMutationsByUser(userId: String): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.userId == userId } }
    override fun getMutationsByStatus(status: MutationStatus): Flow<List<MutationEntity>> =
        items.map { list -> list.filter { it.status == status } }
    override suspend fun insertMutations(mutations: List<MutationEntity>) { items.value = mutations }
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
