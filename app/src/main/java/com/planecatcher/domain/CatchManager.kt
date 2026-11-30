package com.planecatcher.domain

import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.model.GeoPoint
import com.planecatcher.core.quiz.QuizQuestion
import com.planecatcher.core.progress.CatchScore
import com.planecatcher.core.progress.Scoring
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.core.rules.QuizLock
import com.planecatcher.data.PhotoRepository
import com.planecatcher.data.local.CaughtPlaneDao
import com.planecatcher.data.local.CaughtPlaneEntity
import com.planecatcher.data.local.QuizLockDao
import com.planecatcher.data.local.QuizLockEntity
import com.planecatcher.data.time.TrustedClock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface CatchResult {
    /** [score] breaks down the points (R3 tier, R4 new type, R5 milestone, R6 type count). */
    data class Caught(val plane: CaughtPlaneEntity, val score: CatchScore) : CatchResult
    /** [jumpEnded] is true when the wrong answer ended an active Location Jump (R1). */
    data class Missed(val correctAnswer: String, val retryAtMs: Long, val jumpEnded: Boolean = false) : CatchResult
}

/**
 * Applies a quiz answer: a right answer catches the plane, a wrong one locks it for an hour.
 * R1: a wrong answer during a Location Jump also ends the jump (3-hour cooldown).
 */
@Singleton
class CatchManager @Inject constructor(
    private val caughtDao: CaughtPlaneDao,
    private val lockDao: QuizLockDao,
    private val photos: PhotoRepository,
    private val jump: JumpManager,
    private val clock: TrustedClock,
) {
    suspend fun lockFor(hex: String): QuizLock? =
        lockDao.get(hex)?.let { QuizLock(it.planeHex, it.retryAt, it.failedKind) }

    suspend fun submit(
        plane: NearbyPlane,
        question: QuizQuestion,
        choice: Int,
        catchCenter: GeoPoint,
        jumpCode: String?,
    ): CatchResult {
        val now = clock.now()
        if (!question.isCorrect(choice)) {
            val lock = QuizLock.afterWrongAnswer(plane.hex, now, question.kind)
            lockDao.upsert(QuizLockEntity(lock.planeHex, lock.retryAtMs, lock.failedKind))
            val jumpEnded = jumpCode != null && jump.onWrongAnswer()
            return CatchResult.Missed(question.correctAnswer, lock.retryAtMs, jumpEnded)
        }

        val a = plane.aircraft
        val photo = photos.cached(a.hex) ?: photos.photoFor(a.hex)
        val before = Scoring.typeKey(a.typeCode)?.let { caughtDao.countOfType(it) } ?: 0
        val score = Scoring.scoreNext(
            com.planecatcher.core.progress.CatchRecord(a.hex, a.typeCode, plane.tier, now),
            previousOfType = before,
        )
        val entity = CaughtPlaneEntity(
            hex = a.hex,
            callsign = a.callsign,
            registration = a.registration,
            typeCode = a.typeCode,
            typeName = AircraftCatalog.lookup(a.typeCode)?.fullName,
            tier = plane.tier,
            points = score.total,
            caughtAt = now,
            lat = catchCenter.lat,
            lon = catchCenter.lon,
            altitudeFt = a.altitudeFt,
            distanceMiles = plane.distanceMiles,
            isMilitary = a.isMilitary,
            jumpCode = jumpCode,
            photoUrl = photo?.url,
            photographer = photo?.photographer,
            photoLink = photo?.link,
        )
        caughtDao.insert(entity)
        lockDao.delete(a.hex)
        // Only a catch made *with* the jump ends it.
        if (jumpCode != null) jump.onPlaneCaught()
        return CatchResult.Caught(entity, score)
    }
}
