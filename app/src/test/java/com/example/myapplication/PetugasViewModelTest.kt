package com.example.myapplication

import com.example.myapplication.auth.AuthManager
import com.example.myapplication.auth.TokenStore
import com.example.myapplication.data.local.dao.PickupDao
import com.example.myapplication.data.local.dao.RwUnitDao
import com.example.myapplication.data.local.dao.UserDao
import com.example.myapplication.data.local.dao.WasteDao
import com.example.myapplication.data.local.entities.PickupRequestEntity
import com.example.myapplication.data.local.entities.RwUnitEntity
import com.example.myapplication.data.local.entities.UserEntity
import com.example.myapplication.data.local.entities.WasteItemEntity
import com.example.myapplication.data.model.PickupRequest
import com.example.myapplication.data.model.PickupStatus
import com.example.myapplication.data.model.User
import com.example.myapplication.data.model.UserRole
import com.example.myapplication.data.remote.CompletePickupItemParam
import com.example.myapplication.data.remote.SupabaseApiService
import com.example.myapplication.data.remote.SupabaseClient
import com.example.myapplication.data.repository.PickupRepository
import com.example.myapplication.data.repository.RwUnitRepository
import com.example.myapplication.data.repository.UserRepository
import com.example.myapplication.data.repository.WasteRepository
import com.example.myapplication.ui.petugas.PetugasViewModelCore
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
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class PetugasViewModelTest {

    private lateinit var server: MockWebServer
    private lateinit var api: SupabaseApiService
    private lateinit var pickupDao: TestPetugasPickupDao
    private lateinit var coreScope: CoroutineScope

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        SupabaseClient.setAccessToken("jwt-petugas")
        api = SupabaseClient.createApiService(
            baseUrl = server.url("/").toString(),
            anonKey = "anon",
            enableAuthenticator = false
        )
        pickupDao = TestPetugasPickupDao()
        coreScope = CoroutineScope(UnconfinedTestDispatcher() + Job())
    }

    @After
    fun tearDown() {
        coreScope.cancel()
        server.shutdown()
        SupabaseClient.clearAccessToken()
    }

    @Test
    fun filteredPickups_filtersByTabCorrectly() = runTest {
        val dispatcher = UnconfinedTestDispatcher()
        val userDao = TestPetugasUserDao()
        val rwDao = TestPetugasRwDao()
        val auth = AuthManager.createForTest(
            tokenStore = PetugasDummyTokenStore(),
            api = api,
            userRepository = UserRepository(userDao, api),
            rwUnitRepository = RwUnitRepository(rwDao, api),
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            autoRestore = false
        )
        auth.onProfileSynced(
            User(
                id = "c-1",
                name = "Budi",
                email = "budi@bsb.id",
                phone = "+628111111111",
                role = UserRole.PETUGAS_LAPANGAN,
                rwUnitId = "rw-1",
                address = "Bandung"
            )
        )

        pickupDao.insertPickupRequests(
            listOf(
                entity("p-pending", PickupStatus.PENDING, null, null),
                entity("p-mine", PickupStatus.ASSIGNED, "c-1", null),
                entity("p-done-mine", PickupStatus.COMPLETED, "c-1", 1000L),
                entity("p-done-other", PickupStatus.COMPLETED, "c-2", 1000L)
            )
        )

        val core = PetugasViewModelCore(
            userRepository = UserRepository(userDao, api),
            wasteRepository = WasteRepository(TestPetugasWasteDao(), api),
            pickupRepository = PickupRepository(pickupDao, api),
            authManager = auth,
            scope = coreScope,
            sharingStarted = SharingStarted.Eagerly
        )

        assertEquals(listOf("p-mine"), core.filteredPickups.value.map { it.id })

        core.setFilterTab("Menunggu Kurir")
        assertEquals(listOf("p-pending"), core.filteredPickups.value.map { it.id })

        core.setFilterTab("Selesai")
        assertEquals(listOf("p-done-mine"), core.filteredPickups.value.map { it.id })
    }

    @Test
    fun calculateCourierTodayLoadKg_onlyCountsCurrentCourierTodayJakarta() {
        val jakarta = TimeZone.getTimeZone("Asia/Jakarta")
        val todayNoon = Calendar.getInstance(jakarta).apply {
            set(2026, Calendar.DECEMBER, 5, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val yesterday = Calendar.getInstance(jakarta).apply {
            set(2026, Calendar.DECEMBER, 4, 23, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val pickups = listOf(
            domain("p-1", PickupStatus.COMPLETED, "c-1", 12.5, todayNoon),
            domain("p-2", PickupStatus.COMPLETED, "c-1", 7.5, todayNoon - 3_600_000L),
            domain("p-yesterday", PickupStatus.COMPLETED, "c-1", 50.0, yesterday),
            domain("p-other-courier", PickupStatus.COMPLETED, "c-2", 30.0, todayNoon),
            domain("p-assigned", PickupStatus.ASSIGNED, "c-1", 20.0, null)
        )

        val load = PetugasViewModelCore.calculateCourierTodayLoadKg(pickups, "c-1", todayNoon)
        assertEquals(20.0, load, 0.001)
    }

    @Test
    fun completeWeighingValidation_mapsWarehouseCapacityError() = runTest {
        val dispatcher = UnconfinedTestDispatcher()
        val userDao = TestPetugasUserDao()
        val auth = AuthManager.createForTest(
            tokenStore = PetugasDummyTokenStore(),
            api = api,
            userRepository = UserRepository(userDao, api),
            rwUnitRepository = RwUnitRepository(TestPetugasRwDao(), api),
            ioDispatcher = dispatcher,
            mainDispatcher = dispatcher,
            autoRestore = false
        )
        val core = PetugasViewModelCore(
            userRepository = UserRepository(userDao, api),
            wasteRepository = WasteRepository(TestPetugasWasteDao(), api),
            pickupRepository = PickupRepository(pickupDao, api),
            authManager = auth,
            scope = coreScope,
            sharingStarted = SharingStarted.Eagerly
        )

        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"message":"Kapasitas gudang untuk kategori \"Botol PET\" terlampaui (stok baru 1050 kg > maks 1000 kg)"}""")
        )

        val errDeferred = CompletableDeferred<String>()
        core.completeWeighingValidation(
            pickup = domain("p-1", PickupStatus.ASSIGNED, "c-1", 5.0, null),
            items = listOf(CompletePickupItemParam("cat-1", 60.0, 5.0)),
            onSuccess = {},
            onError = { errDeferred.complete(it) }
        )
        val msg = errDeferred.await()
        assertTrue("Unexpected error msg: $msg", msg.contains("Gudang kategori Botol PET sudah penuh", ignoreCase = true))
        assertTrue(msg.contains("Admin Gudang", ignoreCase = true))
    }

    private fun entity(id: String, status: PickupStatus, courierId: String?, completedAt: Long?) =
        PickupRequestEntity(
            id = id,
            residentId = "w-1",
            residentName = "Warga",
            residentPhone = "0812",
            address = "Jl. A",
            rwUnitId = "rw-1",
            rwUnitName = "RW 01",
            wasteTypeSummary = "Plastik",
            estimatedWeightKg = 5.0,
            actualWeightKg = if (status == PickupStatus.COMPLETED) 5.0 else null,
            totalEarnings = null,
            status = status,
            assignedCourierId = courierId,
            assignedCourierName = null,
            scheduledAt = "2026-12-05T07:00:00Z",
            timeSlot = "14:00 - 16:00 WIB",
            createdAt = 1000L,
            completedAt = completedAt,
            notes = null
        )

    private fun domain(id: String, status: PickupStatus, courierId: String?, weightKg: Double, completedAt: Long?) =
        PickupRequest(
            id = id,
            residentId = "w-1",
            residentName = "Warga",
            residentPhone = "0812",
            address = "Jl. A",
            rwUnitId = "rw-1",
            rwUnitName = "RW 01",
            wasteTypeSummary = "Plastik",
            estimatedWeightKg = weightKg,
            actualWeightKg = weightKg,
            totalEarnings = null,
            status = status,
            assignedCourierId = courierId,
            assignedCourierName = null,
            scheduledAt = "2026-12-05T07:00:00Z",
            timeSlot = "14:00 - 16:00 WIB",
            createdAt = 1000L,
            completedAt = completedAt,
            notes = null
        )
}

private class PetugasDummyTokenStore : TokenStore {
    override fun saveSession(accessToken: String, refreshToken: String?, userId: String, email: String) {}
    override fun getAccessToken(): String? = null
    override fun getRefreshToken(): String? = null
    override fun getUserId(): String? = null
    override fun getUserEmail(): String? = null
    override fun clear() {}
}

private class TestPetugasPickupDao : PickupDao {
    val items = MutableStateFlow<List<PickupRequestEntity>>(emptyList())
    override fun getAllPickupRequests(): Flow<List<PickupRequestEntity>> = items
    override fun getPickupsByResident(residentId: String): Flow<List<PickupRequestEntity>> = items
    override fun getPickupsByCourier(courierId: String): Flow<List<PickupRequestEntity>> = items
    override suspend fun getPickupById(id: String): PickupRequestEntity? = null
    override suspend fun insertPickupRequest(request: PickupRequestEntity) {}
    override suspend fun insertPickupRequests(requests: List<PickupRequestEntity>) { items.value = requests }
    override suspend fun clearAll() { items.value = emptyList() }
}

private class TestPetugasUserDao : UserDao {
    val items = MutableStateFlow<List<UserEntity>>(emptyList())
    override fun getAllUsers(): Flow<List<UserEntity>> = items
    override suspend fun getAllUsersSync(): List<UserEntity> = items.value
    override fun getUserById(userId: String): Flow<UserEntity?> = items.map { null }
    override suspend fun getUserByIdSync(userId: String): UserEntity? = null
    override fun getUsersByRole(roleName: String): Flow<List<UserEntity>> = items
    override suspend fun insertUser(user: UserEntity) {}
    override suspend fun insertUsers(users: List<UserEntity>) { items.value = users }
    override suspend fun clearAll() {}
}

private class TestPetugasWasteDao : WasteDao {
    val items = MutableStateFlow<List<WasteItemEntity>>(emptyList())
    override fun getAllWasteItems(): Flow<List<WasteItemEntity>> = items
    override suspend fun insertWasteItems(items: List<WasteItemEntity>) { this.items.value = items }
    override suspend fun clearAll() {}
}

private class TestPetugasRwDao : RwUnitDao {
    val items = MutableStateFlow<List<RwUnitEntity>>(emptyList())
    override fun getAllRwUnits(): Flow<List<RwUnitEntity>> = items
    override suspend fun getRwUnitById(id: String): RwUnitEntity? = null
    override suspend fun insertRwUnits(rwUnits: List<RwUnitEntity>) {}
    override suspend fun clearAll() {}
}
