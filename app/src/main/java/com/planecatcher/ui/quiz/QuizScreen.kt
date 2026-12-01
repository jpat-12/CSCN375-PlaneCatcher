package com.planecatcher.ui.quiz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.ui.common.PlanePhoto
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.common.formatDuration
import com.planecatcher.ui.theme.color
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun QuizScreen(
    onDone: () -> Unit,
    onOpenCollection: (String) -> Unit,
    vm: QuizViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (val s = state) {
            QuizUiState.Loading -> Text("Loading question…")
            QuizUiState.NotFound -> Message("That plane has flown out of reach.", onDone)
            QuizUiState.AlreadyCaught -> Message("You've already caught this plane.", onDone)
            QuizUiState.MockLocation -> Message(
                "Mock location detected. Turn off location spoofing to catch planes, or use a Location Jump.",
                onDone,
            )
            is QuizUiState.Locked -> {
                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(48.dp))
                Text("This plane's quiz is locked", style = MaterialTheme.typography.headlineSmall)
                Text("Try again in ${formatDuration(s.retryAtMs - now)}. You can still try other planes.")
                Button(onClick = onDone) { Text("Keep hunting") }
            }
            is QuizUiState.Asking -> Asking(s, vm::answer, vm::useHint)
            is QuizUiState.Caught -> Caught(s, onDone = onDone, onView = { onOpenCollection(s.plane.hex) })
            is QuizUiState.Missed -> {
                Text("It got away!", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.error)
                Text(s.question.prompt, style = MaterialTheme.typography.titleMedium)
                Text("You answered: ${s.question.options[s.chosenIndex]}")
                Text("Correct answer: ${s.question.correctAnswer}", color = MaterialTheme.colorScheme.primary)
                Text(
                    "The plane got away. Its quiz is locked for ${formatDuration(s.retryAtMs - now)}, " +
                        "and you'll get a new question next time. Other planes are still fair game.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s.jumpEnded) {
                    // R1/R2: say which cooldown started.
                    Text(
                        "Your Location Jump has ended because of the wrong answer. " +
                            "The next one unlocks in 3 hours (not 24, since you didn't catch anything).",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Keep hunting", style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun Asking(s: QuizUiState.Asking, onAnswer: (Int) -> Unit, onHint: () -> Unit) {
    val a = s.plane.aircraft
    PlanePhoto(s.photo?.url, s.plane.tier, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
    if (s.photo != null) {
        Text(
            "Photo © ${s.photo.photographer ?: "unknown"} · planespotters.net",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    // R35: catch card of the Radar Night look: tier, type name, then the question.
    TierBadge(s.plane.tier)
    Text(
        AircraftCatalog.lookup(a.typeCode)?.fullName ?: a.typeCode ?: "Unknown aircraft",
        style = MaterialTheme.typography.headlineMedium,
    )
    // R17: route, e.g. "ATL Atlanta → MCO Orlando".
    s.route?.let { route ->
        Text(
            if (route.confirmed) route.label else "${route.label} (unconfirmed)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Text(
        "Answer correctly to catch ${a.callsign ?: a.registration ?: "this plane"}. " +
            // R15: the plane was snapshotted when the quiz opened, so leaving range doesn't matter.
            "Take your time: you can finish even if it flies out of range.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(s.question.prompt, style = MaterialTheme.typography.headlineSmall)
    s.question.options.forEachIndexed { i, option ->
        val look = when {
            s.chosen == null -> AnswerLook.Idle
            i == s.question.correctIndex -> AnswerLook.Right
            i == s.chosen -> AnswerLook.Wrong
            else -> AnswerLook.Dim
        }
        // R21: answers removed by a hint stay in place but fade out and can't be tapped.
        val removed = i in s.hidden && s.chosen == null
        AnswerButton(
            "${'A' + i}.  $option",
            if (removed) AnswerLook.Dim else look,
            enabled = !s.submitting && !removed,
            onClick = { onAnswer(i) },
        )
    }
    HintButton(s, onHint)
    Text(
        "Miss it and this plane locks for ${formatDuration(com.planecatcher.core.rules.GameRules.QUIZ_LOCK_MS)}.",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** R45: the catch celebration: spark burst, points counting up, XP bar filling, then back to the hunt. */
@Composable
private fun Caught(s: QuizUiState.Caught, onDone: () -> Unit, onView: () -> Unit) {
    val scale = remember { Animatable(0.2f) }
    val spin = remember { Animatable(-180f) }
    val fade = remember { Animatable(0f) }
    val burst = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        fade.animateTo(1f, tween(250))
        spin.animateTo(0f, tween(600))
    }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(Unit) { burst.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    var pointsTarget by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { pointsTarget = s.score.total }
    val points by animateIntAsState(pointsTarget, tween(1200, delayMillis = 300), label = "points")

    val p = s.plane
    val tierColor = p.tier.color
    val accent = MaterialTheme.colorScheme.primary
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val t = burst.value
                val maxR = size.minDimension * 0.55f
                for (i in 0 until 28) {
                    val angle = Math.toRadians(i * (360.0 / 28) + (i % 3) * 7.0)
                    val r = maxR * t * (0.6f + (i % 4) * 0.13f)
                    val c = Offset(
                        center.x + (r * cos(angle)).toFloat(),
                        center.y + (r * sin(angle)).toFloat(),
                    )
                    drawCircle(
                        color = if (i % 2 == 0) tierColor else accent,
                        radius = (if (i % 3 == 0) 6f else 4f) * density * (1f - t * 0.6f),
                        center = c,
                        alpha = (1f - t).coerceIn(0f, 1f),
                    )
                }
                drawCircle(tierColor.copy(alpha = 0.18f * (1f - t)), radius = maxR * t, center = center)
            }
            Icon(
                Icons.Filled.Verified,
                contentDescription = null,
                tint = tierColor,
                modifier = Modifier.size(104.dp).scale(scale.value).rotate(spin.value).alpha(fade.value),
            )
        }
        Text("Caught!", style = MaterialTheme.typography.displayMedium, color = accent)
        TierBadge(p.tier)
        Text(
            p.typeName ?: AircraftCatalog.lookup(p.typeCode)?.fullName ?: p.typeCode ?: "Unknown type",
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Text("+$points", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
        ScoreBreakdown(s.score)
        if (s.levelBefore != null && s.levelAfter != null) XpBar(s.levelBefore, s.levelAfter)
        s.rewards?.let { RewardsCard(it) }
        if (p.jumpCode != null) {
            Text(
                "Your Location Jump has ended with this catch. The next one unlocks in 24 hours.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Text("Keep hunting", style = MaterialTheme.typography.titleMedium)
        }
        OutlinedButton(onClick = onView, modifier = Modifier.fillMaxWidth()) { Text("View in Hangar") }
        // R19: share the catch as an image card.
        val context = androidx.compose.ui.platform.LocalContext.current
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        TextButton(
            onClick = { scope.launch { com.planecatcher.ui.common.ShareCard.share(context, p, s.score.total) } },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Share this catch") }
    }
}

/** R45: XP bar that fills from where you were to where you are, rolling over on a level-up. */
@Composable
private fun XpBar(before: com.planecatcher.core.progress.LevelInfo, after: com.planecatcher.core.progress.LevelInfo) {
    val fill = remember { Animatable(before.fraction) }
    var shownLevel by remember { mutableIntStateOf(before.level) }
    LaunchedEffect(Unit) {
        delay(400)
        if (after.level > before.level) {
            fill.animateTo(1f, tween(700))
            shownLevel = after.level
            fill.snapTo(0f)
        }
        fill.animateTo(after.fraction, tween(800))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Text("Level $shownLevel", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Text(
                "${after.xpForNext - after.xpIntoLevel} XP to level ${after.level + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LinearProgressIndicator(
            progress = { fill.value },
            modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(50)),
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

private enum class AnswerLook { Idle, Right, Wrong, Dim }

private val RightGreen = Color(0xFF3DDC84)
private val WrongRed = Color(0xFFFF6B6B)

/** R44: an answer that lights up green or red (with a shake) the moment you tap it. */
@Composable
private fun AnswerButton(text: String, look: AnswerLook, enabled: Boolean, onClick: () -> Unit) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(look) {
        if (look == AnswerLook.Wrong) {
            for (x in listOf(-14f, 12f, -9f, 6f, -3f, 0f)) shake.animateTo(x, tween(55))
        }
    }
    val pop by animateFloatAsState(if (look == AnswerLook.Right) 1.04f else 1f, spring(dampingRatio = 0.4f), label = "pop")
    val c = MaterialTheme.colorScheme
    val edge = when (look) {
        AnswerLook.Right -> RightGreen
        AnswerLook.Wrong -> WrongRed
        else -> c.outline
    }
    val fill = when (look) {
        AnswerLook.Right -> RightGreen.copy(alpha = 0.18f)
        AnswerLook.Wrong -> WrongRed.copy(alpha = 0.18f)
        else -> c.surfaceContainer
    }
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .offset { IntOffset(shake.value.roundToInt(), 0) }
            .scale(pop)
            .alpha(if (look == AnswerLook.Dim) 0.45f else 1f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(if (look == AnswerLook.Idle || look == AnswerLook.Dim) 1.5.dp else 2.5.dp, edge),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = fill,
            contentColor = c.onSurface,
            disabledContainerColor = fill,
            disabledContentColor = c.onSurface,
        ),
    ) {
        Text(
            text + when (look) {
                AnswerLook.Right -> "  ✓"
                AnswerLook.Wrong -> "  ✗"
                else -> ""
            },
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Start,
            style = MaterialTheme.typography.titleSmall,
        )
    }
}

/** R3-R6: where the points came from, and how many of this type you now have. */
@Composable
private fun ScoreBreakdown(score: com.planecatcher.core.progress.CatchScore) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text("${score.base} for the tier", color = muted)
        if (score.newTypeBonus > 0) Text("+${score.newTypeBonus} new type bonus!", color = MaterialTheme.colorScheme.primary)
        // R13
        if (score.eventBonus > 0) {
            val title = com.planecatcher.core.events.WeekendEvents.activeOn(java.time.LocalDate.now())?.title ?: "Weekend event"
            Text("+${score.eventBonus} $title bonus!", color = MaterialTheme.colorScheme.primary)
        }
        if (score.milestoneBonus > 0) {
            Text("+${score.milestoneBonus} for your ${score.typeCount}th of this type!", color = MaterialTheme.colorScheme.primary)
        }
        if (score.typeCount > 1) {
            val next = com.planecatcher.core.progress.Scoring.nextMilestone(score.typeCount)
            Text(
                "You've caught ${score.typeCount} of this type" +
                    (next?.let { (n, pts) -> ". Catch $n for +$pts." } ?: "."),
                color = muted,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RewardsCard(r: com.planecatcher.domain.Rewards) {
    androidx.compose.material3.Card(
        modifier = Modifier.fillMaxWidth(),
        colors = androidx.compose.material3.CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            r.levelUpTo?.let {
                Text(
                    "Level up! You're now level $it: ${com.planecatcher.core.progress.Levels.titleFor(it)}",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            r.challengesDone.forEach { (title, pts) -> Text("Daily challenge done: $title (+$pts)") }
            r.setsDone.forEach { (name, pts) -> Text("Set complete: $name (+$pts)") }
        }
    }
}

@Composable
private fun Message(text: String, onDone: () -> Unit) {
    Text(text, style = MaterialTheme.typography.titleMedium)
    Button(onClick = onDone) { Text("Keep hunting") }
}

/** R21: spend points to remove two wrong answers, with a confirm like the jump recharge (R40). */
@Composable
private fun HintButton(s: QuizUiState.Asking, onHint: () -> Unit) {
    val cost = com.planecatcher.core.rules.GameRules.QUIZ_HINT_COST
    var confirming by remember { mutableStateOf(false) }
    when {
        s.hidden.isNotEmpty() -> Text(
            "Hint used: two wrong answers removed.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        s.chosen != null -> Unit
        else -> TextButton(
            onClick = { confirming = true },
            enabled = !s.submitting && s.pointsAvailable >= cost,
        ) {
            Text(
                if (s.pointsAvailable >= cost) "Use a hint: remove two wrong answers ($cost pts)"
                else "Hints cost $cost points (you have ${s.pointsAvailable})",
            )
        }
    }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text("Spend $cost points?") },
            text = { Text("Two wrong answers will be removed. You have ${s.pointsAvailable} points.") },
            confirmButton = {
                TextButton(onClick = { confirming = false; onHint() }) { Text("Spend $cost") }
            },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
        )
    }
}
