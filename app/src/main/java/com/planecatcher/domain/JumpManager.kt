package com.planecatcher.domain

import com.planecatcher.core.rules.GameRules
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.core.rules.JumpTarget
import com.planecatcher.core.rules.LocationJump
import com.planecatcher.data.prefs.UserPrefs
import com.planecatcher.data.time.TrustedClock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Location Jump: up to 3 h, ends on the first catch (24 h cooldown) or a wrong answer
 * (R1: 3 h cooldown). R8: a cooldown can be skipped with points. Not a VPN.
 */
@Singleton
class JumpManager @Inject constructor(
    private val prefs: UserPrefs,
    private val clock: TrustedClock,
    private val tracker: RadarTracker,
    private val progress: ProgressRepository,
) {
    private val mutex = Mutex()

    /** Current status, re-evaluated every second for countdowns. */
    val status: Flow<JumpStatus> = combine(prefs.jumpState, ticker()) { state, _ ->
        LocationJump.status(state, clock.now())
    }.distinctUntilChanged()

    suspend fun activate(target: JumpTarget): Result<Unit> = mutex.withLock {
        val result = LocationJump.activate(prefs.jumpState.first(), target, clock.now())
        result.onSuccess {
            prefs.setJumpState(it)
            tracker.refreshNow()
        }.map { }
    }

    suspend fun endEarly() = mutex.withLock {
        prefs.setJumpState(LocationJump.end(prefs.jumpState.first(), clock.now()))
        tracker.refreshNow()
    }

    /** R1: called after a wrong answer made with the jump. Returns true if a jump was ended. */
    suspend fun onWrongAnswer(): Boolean = mutex.withLock {
        val before = prefs.jumpState.first()
        val after = LocationJump.onWrongAnswer(before, clock.now())
        if (after != before) {
            prefs.setJumpState(after)
            tracker.refreshNow()
        }
        after != before && after.endReason == com.planecatcher.core.rules.JumpEndReason.WRONG_ANSWER
    }

    /** R8: spends [GameRules.JUMP_RECHARGE_COST] points to end the cooldown now. */
    suspend fun recharge(): Result<Unit> = mutex.withLock {
        val available = progress.current().availablePoints
        if (available < GameRules.JUMP_RECHARGE_COST) {
            return@withLock Result.failure(
                IllegalStateException("You need ${GameRules.JUMP_RECHARGE_COST} points; you have $available"),
            )
        }
        LocationJump.recharge(prefs.jumpState.first(), clock.now()).map {
            prefs.addPointsSpent(GameRules.JUMP_RECHARGE_COST)
            prefs.setJumpState(it)
            Unit
        }
    }

    /** R9: uses a bought jump pass to end the cooldown now. */
    suspend fun usePass(): Result<Unit> = mutex.withLock {
        val next = LocationJump.recharge(prefs.jumpState.first(), clock.now())
        next.fold(
            onSuccess = {
                if (!prefs.usePass()) return@withLock Result.failure(IllegalStateException("No jump passes left"))
                prefs.setJumpState(it)
                Result.success(Unit)
            },
            onFailure = { Result.failure(it) },
        )
    }

    /** Called after a successful catch; ends an active jump and starts the cooldown. */
    suspend fun onPlaneCaught() = mutex.withLock {
        val before = prefs.jumpState.first()
        val after = LocationJump.onPlaneCaught(before, clock.now())
        if (after != before) {
            prefs.setJumpState(after)
            tracker.refreshNow()
        }
    }
}
