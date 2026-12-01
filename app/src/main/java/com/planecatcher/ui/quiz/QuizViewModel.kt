package com.planecatcher.ui.quiz

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.planecatcher.core.geo.Geo
import com.planecatcher.core.rules.GameRules
import com.planecatcher.core.quiz.QuizGenerator
import com.planecatcher.core.quiz.QuizQuestion
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.data.FlightRoute
import com.planecatcher.data.PhotoRepository
import com.planecatcher.data.RouteRepository
import com.planecatcher.data.PlanePhoto
import com.planecatcher.data.TierProvider
import com.planecatcher.data.local.CaughtPlaneDao
import com.planecatcher.data.local.CaughtPlaneEntity
import com.planecatcher.data.local.NearbyCacheDao
import com.planecatcher.data.time.TrustedClock
import com.planecatcher.domain.CatchManager
import com.planecatcher.domain.CatchResult
import com.planecatcher.domain.ProgressRepository
import com.planecatcher.domain.RadarTracker
import com.planecatcher.domain.Rewards
import com.planecatcher.feedback.Feedback
import com.planecatcher.feedback.Sfx
import kotlinx.coroutines.delay
import com.planecatcher.domain.ticker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface QuizUiState {
    data object Loading : QuizUiState
    data object NotFound : QuizUiState
    data object AlreadyCaught : QuizUiState
    data object MockLocation : QuizUiState
    data class Locked(val retryAtMs: Long) : QuizUiState
    data class Asking(
        val plane: NearbyPlane,
        val question: QuizQuestion,
        val photo: PlanePhoto?,
        val submitting: Boolean = false,
        /** R44: the answer just tapped, shown green or red for a moment before the result. */
        val chosen: Int? = null,
        /** R17: where the flight is coming from and going to, when known. */
        val route: FlightRoute? = null,
        /** R21: wrong answers a hint has removed. */
        val hidden: Set<Int> = emptySet(),
        /** R21: points available to spend on a hint. */
        val pointsAvailable: Int = 0,
    ) : QuizUiState
    data class Caught(
        val plane: CaughtPlaneEntity,
        val score: com.planecatcher.core.progress.CatchScore,
        val rewards: Rewards? = null,
        /** R45: level before and after, so the XP bar can fill on screen. */
        val levelBefore: com.planecatcher.core.progress.LevelInfo? = null,
        val levelAfter: com.planecatcher.core.progress.LevelInfo? = null,
    ) : QuizUiState
    data class Missed(
        val question: QuizQuestion,
        val chosenIndex: Int,
        val retryAtMs: Long,
        /** R1: the wrong answer ended a Location Jump (3-hour cooldown). */
        val jumpEnded: Boolean = false,
    ) : QuizUiState
}

@HiltViewModel
class QuizViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val tracker: RadarTracker,
    private val cacheDao: NearbyCacheDao,
    private val caughtDao: CaughtPlaneDao,
    private val catchManager: CatchManager,
    private val generator: QuizGenerator,
    private val tiers: TierProvider,
    private val photos: PhotoRepository,
    private val routes: RouteRepository,
    private val clock: TrustedClock,
    private val progress: ProgressRepository,
    private val feedback: Feedback,
    private val prefs: com.planecatcher.data.prefs.UserPrefs,
) : ViewModel() {
    private val hex: String = checkNotNull(savedState["hex"])

    private val _state = MutableStateFlow<QuizUiState>(QuizUiState.Loading)
    val state: StateFlow<QuizUiState> = _state.asStateFlow()

    val now: StateFlow<Long> = ticker().map { clock.now() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.now())

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        if (caughtDao.isCaught(hex)) {
            _state.value = QuizUiState.AlreadyCaught
            return
        }
        val radar = tracker.state.value
        if (radar.mockLocation && radar.jumpTarget == null) {
            _state.value = QuizUiState.MockLocation
            return
        }
        val plane = radar.planes.firstOrNull { it.hex == hex } ?: cacheDao.get(hex)?.let { cached ->
            val a = cached.toAircraft()
            val center = radar.center ?: a.position
            NearbyPlane(
                aircraft = a,
                distanceMiles = Geo.distanceMiles(center, a.position),
                bearingDeg = Geo.bearingDeg(center, a.position),
                tier = tiers.table.classify(a.typeCode, a.isMilitary),
            )
        }
        // R37: a plane must be in range of where the radar is *now*. A pop-up left over from an
        // ended Location Jump points at a plane near the old jump spot, so it can't be caught.
        val center = radar.center
        if (plane == null ||
            (center != null && Geo.distanceMiles(center, plane.aircraft.position) > GameRules.CATCH_RANGE_MILES + RANGE_SLACK_MILES)
        ) {
            _state.value = QuizUiState.NotFound
            return
        }
        val lock = catchManager.lockFor(hex)
        if (lock != null && lock.isLocked(clock.now())) {
            _state.value = QuizUiState.Locked(lock.retryAtMs)
            return
        }
        // A retry after a wrong answer gets a different question.
        val question = generator.generate(plane.aircraft, avoidKind = lock?.failedKind)
        val cachedRoute = routes.cached(plane.aircraft.callsign)
        _state.value = QuizUiState.Asking(
            plane, question, photos.cached(hex), route = cachedRoute,
            pointsAvailable = progress.current().availablePoints,
        )
        // R17: fetch the route in parallel with the photo.
        if (cachedRoute == null) {
            viewModelScope.launch {
                val route = routes.routeFor(plane.aircraft) ?: return@launch
                (_state.value as? QuizUiState.Asking)?.let { _state.value = it.copy(route = route) }
            }
        }
        if (photos.cached(hex) == null) {
            val photo = photos.photoFor(hex)
            (_state.value as? QuizUiState.Asking)?.let { _state.value = it.copy(photo = photo) }
        }
    }

    /** R21: spend points to remove two wrong answers. */
    fun useHint() {
        val asking = _state.value as? QuizUiState.Asking ?: return
        if (asking.submitting || asking.hidden.isNotEmpty() || hinting) return
        hinting = true
        viewModelScope.launch {
            try {
                val available = progress.current().availablePoints
                if (available < GameRules.QUIZ_HINT_COST) {
                    (_state.value as? QuizUiState.Asking)?.let { _state.value = it.copy(pointsAvailable = available) }
                    return@launch
                }
                prefs.addPointsSpent(GameRules.QUIZ_HINT_COST)
                (_state.value as? QuizUiState.Asking)?.let {
                    _state.value = it.copy(
                        hidden = it.question.hintRemovals(),
                        pointsAvailable = available - GameRules.QUIZ_HINT_COST,
                    )
                }
            } finally {
                hinting = false
            }
        }
    }

    private var hinting = false

    fun answer(choice: Int) {
        val asking = _state.value as? QuizUiState.Asking ?: return
        if (asking.submitting) return
        _state.value = asking.copy(submitting = true, chosen = choice)
        viewModelScope.launch {
            val radar = tracker.state.value
            val before = progress.current()
            val result = catchManager.submit(
                plane = asking.plane,
                question = asking.question,
                choice = choice,
                catchCenter = radar.center ?: asking.plane.aircraft.position,
                jumpCode = radar.jumpTarget?.code,
            )
            when (result) {
                is CatchResult.Caught -> {
                    val after = progress.current()
                    val rewards = Rewards.between(before, after)
                    // R44: let the green answer register before the celebration.
                    feedback.play(Sfx.CATCH)
                    delay(REVEAL_MS)
                    _state.value = QuizUiState.Caught(
                        result.plane, result.score, rewards.takeIf { it.any },
                        levelBefore = before.level, levelAfter = after.level,
                    )
                    if (rewards.any) {
                        delay(900)
                        feedback.play(Sfx.REWARD)
                    }
                }
                is CatchResult.Missed -> {
                    feedback.play(Sfx.MISS)
                    delay(REVEAL_MS)
                    _state.value = QuizUiState.Missed(asking.question, choice, result.retryAtMs, result.jumpEnded)
                }
            }
        }
    }

    private companion object {
        /** Planes move ~0.15 mi/s; allow a little drift between the last poll and opening the quiz. */
        const val RANGE_SLACK_MILES = 2.0
    }
}

/** R44: how long the tapped answer shows green or red before moving on. */
private const val REVEAL_MS = 900L
