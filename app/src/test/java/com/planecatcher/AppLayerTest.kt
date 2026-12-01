package com.planecatcher

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.location.LocationServices
import com.planecatcher.core.model.Aircraft
import com.planecatcher.core.model.Tier
import com.planecatcher.core.quiz.QuizQuestion
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.core.rules.GameRules
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.core.rules.JumpTarget
import com.planecatcher.core.model.GeoPoint
import com.planecatcher.core.tier.TierTable
import com.planecatcher.data.PhotoRepository
import com.planecatcher.data.PlaneRepository
import com.planecatcher.data.TierProvider
import com.planecatcher.data.backup.BackupRepository
import com.planecatcher.data.local.AppDatabase
import com.planecatcher.data.location.LocationSource
import com.planecatcher.data.prefs.UserPrefs
import com.planecatcher.data.remote.PlanespottersApi
import com.planecatcher.data.time.TrustedClock
import com.planecatcher.domain.CatchManager
import com.planecatcher.domain.CatchResult
import com.planecatcher.domain.JumpManager
import com.planecatcher.domain.ProgressRepository
import com.planecatcher.domain.RadarTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/**
 * R24: the catch and jump flows end to end, with a real in-memory database and real preferences.
 * Each test uses fresh plane hexes; preferences are shared in one process, so jump state is reset first
 * and points are checked as differences.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AppLayerTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var prefs: UserPrefs
    private lateinit var clock: TrustedClock
    private lateinit var progress: ProgressRepository
    private lateinit var jump: JumpManager
    private lateinit var catches: CatchManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        prefs = UserPrefs(context)
        prefs.setJumpState(com.planecatcher.core.rules.JumpState())
        clock = TrustedClock(context)
        progress = ProgressRepository(db.caughtPlaneDao(), clock, prefs)
        val noPlanes = object : PlaneRepository {
            override suspend fun aircraftNear(center: GeoPoint, radiusNm: Int) = emptyList<Aircraft>()
        }
        val tracker = RadarTracker(
            LocationSource(context, LocationServices.getFusedLocationProviderClient(context)),
            noPlanes, prefs, TierProvider(context, OkHttpClient()), db.nearbyCacheDao(), clock, scope,
        )
        jump = JumpManager(prefs, clock, tracker, progress)
        // Photo lookups always fail, as when offline.
        val noPhotos = Proxy.newProxyInstance(
            PlanespottersApi::class.java.classLoader, arrayOf(PlanespottersApi::class.java),
        ) { _, _, _ -> throw java.io.IOException("offline") } as PlanespottersApi
        catches = CatchManager(db.caughtPlaneDao(), db.quizLockDao(), PhotoRepository(noPhotos), jump, clock)
    }

    @After
    fun tearDown() = db.close()

    private fun plane(hex: String, type: String = "B738", tier: Tier = Tier.COMMON) =
        NearbyPlane(Aircraft(hex, "TST1", "N1TS", type, 33.6, -84.4, 10_000), 2.0, 90.0, tier)

    private val question = QuizQuestion("test", "Q?", listOf("a", "b", "c", "d"), correctIndex = 1)
    private val here = GeoPoint(33.6, -84.4)

    @Test
    fun right_answer_catches_and_scores_new_type_bonus_once() = runBlocking {
        val first = catches.submit(plane("aa0001"), question, 1, here, null)
        assertTrue(first is CatchResult.Caught)
        first as CatchResult.Caught
        assertEquals(Tier.COMMON.points + GameRules.NEW_TYPE_BONUS + first.score.eventBonus, first.score.total)
        assertTrue(db.caughtPlaneDao().isCaught("aa0001"))

        val second = catches.submit(plane("aa0002"), question, 1, here, null) as CatchResult.Caught
        assertEquals(0, second.score.newTypeBonus)
        assertEquals(2, second.score.typeCount)
    }

    @Test
    fun wrong_answer_locks_the_plane_and_saves_nothing() = runBlocking {
        val r = catches.submit(plane("bb0001"), question, 0, here, null)
        assertTrue(r is CatchResult.Missed)
        assertFalse((r as CatchResult.Missed).jumpEnded)
        assertNotNull(catches.lockFor("bb0001"))
        assertFalse(db.caughtPlaneDao().isCaught("bb0001"))
    }

    @Test
    fun wrong_answer_during_a_jump_ends_it_with_the_short_cooldown() = runBlocking {
        assertTrue(jump.activate(JumpTarget("ATL", "Atlanta", GeoPoint(33.64, -84.43))).isSuccess)
        assertTrue(jump.status.first() is JumpStatus.Active)
        val r = catches.submit(plane("cc0001"), question, 2, GeoPoint(33.64, -84.43), "ATL") as CatchResult.Missed
        assertTrue(r.jumpEnded)
        val status = jump.status.first() as JumpStatus.Cooldown
        assertEquals(GameRules.JUMP_WRONG_ANSWER_COOLDOWN_MS, status.totalMs)
    }

    @Test
    fun catch_during_a_jump_ends_it_and_recharge_needs_points() = runBlocking {
        jump.activate(JumpTarget("LAX", "Los Angeles", GeoPoint(33.94, -118.41)))
        catches.submit(plane("dd0001", "A388", Tier.LEGENDARY), question, 1, GeoPoint(33.94, -118.41), "LAX")
        assertTrue(jump.status.first() is JumpStatus.Cooldown)

        // Make sure there are enough points, then recharge and check exactly the cost was spent.
        var i = 0
        while (progress.current().availablePoints < GameRules.JUMP_RECHARGE_COST) {
            catches.submit(plane("dd1%03d".format(i++), "B77W", Tier.EPIC), question, 1, here, null)
        }
        val spentBefore = prefs.pointsSpent.first()
        assertTrue(jump.recharge().isSuccess)
        assertEquals(GameRules.JUMP_RECHARGE_COST, prefs.pointsSpent.first() - spentBefore)
        assertEquals(JumpStatus.Ready, jump.status.first())
    }

    @Test
    fun jump_pass_skips_the_cooldown_once() = runBlocking {
        jump.activate(JumpTarget("ORD", "Chicago", GeoPoint(41.97, -87.90)))
        jump.endEarly()
        assertTrue(jump.status.first() is JumpStatus.Cooldown)
        val token = "test-token-${System.nanoTime()}"
        assertTrue(prefs.grantPasses(token, 1))
        assertFalse("same purchase credited twice", prefs.grantPasses(token, 1))
        val passes = prefs.jumpPasses.first()
        assertTrue(jump.usePass().isSuccess)
        assertEquals(passes - 1, prefs.jumpPasses.first())
        assertEquals(JumpStatus.Ready, jump.status.first())
    }

    @Test
    fun backup_round_trip_restores_catches() = runBlocking {
        catches.submit(plane("ee0001", "CRJ9", Tier.UNCOMMON), question, 1, here, null)
        val backup = BackupRepository(context, db.caughtPlaneDao(), prefs, clock)
        val (json, n) = backup.exportJson()
        assertTrue(n >= 1)

        val other = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val restored = BackupRepository(context, other.caughtPlaneDao(), prefs, clock).importJson(json)
        assertEquals(n, restored.added)
        assertTrue(other.caughtPlaneDao().isCaught("ee0001"))
        // Importing again adds nothing.
        assertEquals(0, BackupRepository(context, other.caughtPlaneDao(), prefs, clock).importJson(json).added)
        other.close()
    }
}
