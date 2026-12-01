package com.planecatcher.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.planecatcher.core.radar.NearbyPlane
import com.planecatcher.core.rules.GameRules
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.core.rules.JumpTarget
import com.planecatcher.data.FlightRoute
import com.planecatcher.data.PhotoRepository
import com.planecatcher.data.RouteRepository
import com.planecatcher.data.PlanePhoto
import com.planecatcher.data.local.CaughtPlaneDao
import com.planecatcher.data.local.QuizLockDao
import com.planecatcher.data.prefs.UserPrefs
import com.planecatcher.data.prefs.UserSettings
import com.planecatcher.data.time.TrustedClock
import com.planecatcher.core.progress.ProgressSummary
import com.planecatcher.domain.JumpManager
import com.planecatcher.domain.PopupMemory
import com.planecatcher.domain.ProgressRepository
import com.planecatcher.feedback.Feedback
import com.planecatcher.feedback.Sfx
import com.planecatcher.domain.RadarState
import com.planecatcher.domain.RadarTracker
import com.planecatcher.domain.ticker
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PopupState(
    val plane: NearbyPlane,
    val photo: PlanePhoto?,
    val photoLoading: Boolean,
    val caught: Boolean,
    /** Non-null while the plane's quiz is locked after a wrong answer. */
    val lockedUntilMs: Long?,
    /** R17: where the flight is coming from and going to, when known. */
    val route: FlightRoute? = null,
)

data class HomeUiState(
    val radar: RadarState = RadarState(),
    val jump: JumpStatus = JumpStatus.Ready,
    val caughtHexes: Set<String> = emptySet(),
    val locks: Map<String, Long> = emptyMap(),
    val settings: UserSettings = UserSettings(),
    val popup: PopupState? = null,
    val nowMs: Long = 0L,
) {
    fun lockedUntil(hex: String): Long? = locks[hex]?.takeIf { it > nowMs }
}

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val tracker: RadarTracker,
    private val jumpManager: JumpManager,
    private val photos: PhotoRepository,
    private val routes: RouteRepository,
    private val billing: com.planecatcher.data.BillingRepository,
    private val clock: TrustedClock,
    private val feedback: Feedback,
    private val popupMemory: PopupMemory,
    progressRepository: ProgressRepository,
    caughtDao: CaughtPlaneDao,
    lockDao: QuizLockDao,
    prefs: UserPrefs,
) : ViewModel() {
    private val prefsForPasses = prefs


    private data class PopupSelection(
        val plane: NearbyPlane,
        val photo: PlanePhoto?,
        val loading: Boolean,
        val route: FlightRoute? = null,
    )

    private val selection = MutableStateFlow<PopupSelection?>(null)

    /** R43: a plane that just flew into range, shown as a tap-to-catch banner instead of a blocking dialog. */
    private val _spotted = MutableStateFlow<NearbyPlane?>(null)
    val spotted: StateFlow<NearbyPlane?> = _spotted
    private val dismissedAt get() = popupMemory.dismissedAt
    private val autoShown get() = popupMemory.autoShown
    private var photoJob: Job? = null
    private var routeJob: Job? = null
    private var holding = false
    /** A plane a notification asked us to show, waiting for the radar to report it. */
    private var pendingHex: String? = null

    private val caught = caughtDao.observeHexes().map { it.toSet() }
    private val locks = lockDao.observeAll().map { list -> list.associate { it.planeHex to it.retryAt } }
    private val now = ticker().map { clock.now() }

    val state: StateFlow<HomeUiState> = combine(
        combine(tracker.state, jumpManager.status, caught, ::Triple),
        combine(locks, prefs.settings, selection, now) { l, s, sel, n -> Quad(l, s, sel, n) },
    ) { (radar, jump, caughtSet), (lockMap, settings, sel, nowMs) ->
        val popup = sel?.let { s ->
            // Keep the pop-up's distance and position live while the plane is still tracked.
            val live = radar.planes.firstOrNull { it.hex == s.plane.hex } ?: s.plane
            PopupState(
                plane = live,
                photo = s.photo,
                photoLoading = s.loading,
                caught = live.hex in caughtSet,
                lockedUntilMs = lockMap[live.hex]?.takeIf { it > nowMs },
                route = s.route,
            )
        }
        HomeUiState(radar, jump, caughtSet, lockMap, settings, popup, nowMs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    val progress: StateFlow<ProgressSummary?> = progressRepository.summary
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        // Auto pop-up: the nearest uncaught, unlocked plane that hasn't been shown or recently dismissed.
        viewModelScope.launch {
            combine(tracker.state, caught, locks, ::Triple).collect { (radar, caughtSet, lockMap) ->
                val t = clock.now()
                pendingHex?.let { hex ->
                    radar.planes.firstOrNull { it.hex == hex }?.let {
                        pendingHex = null
                        _spotted.value = it
                        return@collect
                    }
                }
                // R37: close a pop-up for a plane far from where the radar is now (e.g. a jump ended).
                val c = radar.center
                selection.value?.let { sel ->
                    if (c != null && com.planecatcher.core.geo.Geo.distanceMiles(c, sel.plane.aircraft.position) >
                        GameRules.CATCH_RANGE_MILES + 2.0
                    ) {
                        selection.value = null
                    }
                }
                // Drop the banner once its plane is caught, locked or out of range; keep it live otherwise.
                _spotted.value?.let { cur ->
                    val live = radar.planes.firstOrNull { it.hex == cur.hex && it.inRange }
                    _spotted.value = live?.takeIf { it.hex !in caughtSet && (lockMap[it.hex] ?: 0L) <= t }
                }
                if (selection.value != null || _spotted.value != null) return@collect
                val candidate = radar.planes.firstOrNull { p ->
                    p.inRange &&
                        p.hex !in caughtSet &&
                        p.hex !in autoShown &&
                        (lockMap[p.hex] ?: 0L) <= t &&
                        (dismissedAt[p.hex]?.let { t - it > GameRules.DISMISS_SNOOZE_MS } ?: true)
                }
                if (candidate != null) {
                    autoShown += candidate.hex
                    _spotted.value = candidate
                    feedback.play(Sfx.PING)
                }
            }
        }
    }

    /** Start polling while the Home screen is visible. */
    fun onVisible() {
        if (!holding) {
            holding = true
            tracker.acquire()
        }
    }

    fun onHidden() {
        if (holding) {
            holding = false
            tracker.release()
        }
    }

    fun onPlaneTapped(hex: String) {
        tracker.state.value.planes.firstOrNull { it.hex == hex }?.let(::open)
    }

    /** Shows [hex] as the spotted banner now, or as soon as the radar sees it (e.g. from a notification). */
    fun requestPopup(hex: String) {
        val plane = tracker.state.value.planes.firstOrNull { it.hex == hex }
        if (plane != null) _spotted.value = plane else pendingHex = hex
    }

    /** R43: the banner was tapped (catch started) or swiped away. */
    fun clearSpotted(dismissed: Boolean) {
        _spotted.value?.let { if (dismissed) dismissedAt[it.hex] = clock.now() }
        _spotted.value = null
    }

    fun dismissPopup() {
        selection.value?.let { dismissedAt[it.plane.hex] = clock.now() }
        selection.value = null
        photoJob?.cancel()
    }

    fun refresh() = tracker.refreshNow()

    suspend fun photoFor(hex: String): PlanePhoto? = photos.photoFor(hex)

    fun activateJump(target: JumpTarget) {
        viewModelScope.launch { jumpManager.activate(target) }
    }

    /** R9: jump passes bought in the store. */
    val jumpPasses: StateFlow<Int> = prefsForPasses.jumpPasses
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val store: StateFlow<com.planecatcher.data.StoreState> = billing.state
    val storeMessage: StateFlow<String?> = billing.message

    fun connectStore() = billing.connect()
    fun buyPasses(activity: android.app.Activity) = billing.buy(activity)
    fun clearStoreMessage() = billing.clearMessage()

    fun useJumpPass() {
        viewModelScope.launch {
            if (jumpManager.usePass().isSuccess) feedback.play(Sfx.REWARD)
        }
    }

    /** R8: spend points to skip the jump cooldown. */
    fun rechargeJump() {
        viewModelScope.launch {
            if (jumpManager.recharge().isSuccess) feedback.play(Sfx.REWARD)
        }
    }

    fun endJump() {
        viewModelScope.launch { jumpManager.endEarly() }
    }

    private fun open(plane: NearbyPlane) {
        photoJob?.cancel()
        routeJob?.cancel()
        val cachedPhoto = photos.cached(plane.hex)
        val cachedRoute = routes.cached(plane.aircraft.callsign)
        selection.value = PopupSelection(plane, cachedPhoto, loading = cachedPhoto == null, route = cachedRoute)
        // R17: look up the flight's route alongside the photo.
        if (cachedRoute == null) {
            routeJob = viewModelScope.launch {
                val route = routes.routeFor(plane.aircraft) ?: return@launch
                selection.value = selection.value
                    ?.takeIf { it.plane.hex == plane.hex }
                    ?.copy(route = route)
                    ?: selection.value
            }
        }
        if (cachedPhoto == null) {
            photoJob = viewModelScope.launch {
                val photo = photos.photoFor(plane.hex)
                selection.value = selection.value
                    ?.takeIf { it.plane.hex == plane.hex }
                    ?.copy(photo = photo, loading = false)
                    ?: selection.value
            }
        }
    }

    override fun onCleared() {
        onHidden()
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
