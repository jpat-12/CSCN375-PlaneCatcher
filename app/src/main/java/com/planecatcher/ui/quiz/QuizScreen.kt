package com.planecatcher.ui.quiz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.ui.common.PlanePhoto
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.common.formatDuration
import com.planecatcher.ui.theme.color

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
                Button(onClick = onDone) { Text("Back to radar") }
            }
            is QuizUiState.Asking -> Asking(s, vm::answer)
            is QuizUiState.Caught -> Caught(s, onDone = onDone, onView = { onOpenCollection(s.plane.hex) })
            is QuizUiState.Missed -> {
                Text("Not quite!", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.error)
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
                Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Back to radar") }
            }
        }
    }
}

@Composable
private fun Asking(s: QuizUiState.Asking, onAnswer: (Int) -> Unit) {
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
    Text(
        "Answer correctly to catch ${a.callsign ?: a.registration ?: "this plane"}. " +
            // R15: the plane was snapshotted when the quiz opened, so leaving range doesn't matter.
            "Take your time: you can finish even if it flies out of range.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(s.question.prompt, style = MaterialTheme.typography.headlineSmall)
    s.question.options.forEachIndexed { i, option ->
        OutlinedButton(
            onClick = { onAnswer(i) },
            enabled = !s.submitting,
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
            border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) {
            Text(
                "${'A' + i}.  $option",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Start,
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
    Text(
        "Miss it and this plane locks for ${formatDuration(com.planecatcher.core.rules.GameRules.QUIZ_LOCK_MS)}.",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Caught(s: QuizUiState.Caught, onDone: () -> Unit, onView: () -> Unit) {
    val scale = remember { Animatable(0.2f) }
    val spin = remember { Animatable(-180f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        fade.animateTo(1f, tween(250))
        spin.animateTo(0f, tween(600))
    }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    val p = s.plane
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.size(12.dp))
        Icon(
            Icons.Filled.Verified,
            contentDescription = null,
            tint = p.tier.color,
            modifier = Modifier.size(96.dp).scale(scale.value).rotate(spin.value).alpha(fade.value),
        )
        Text("Caught!", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        TierBadge(p.tier)
        Text(
            p.typeName ?: AircraftCatalog.lookup(p.typeCode)?.fullName ?: p.typeCode ?: "Unknown type",
            style = MaterialTheme.typography.titleLarge,
        )
        Text("+${s.score.total} points", style = MaterialTheme.typography.titleMedium)
        ScoreBreakdown(s.score)
        s.rewards?.let { RewardsCard(it) }
        if (p.jumpCode != null) {
            Text(
                "Your Location Jump has ended with this catch. The next one unlocks in 24 hours.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        PlanePhoto(p.photoUrl, p.tier, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        Button(onClick = onView, modifier = Modifier.fillMaxWidth()) { Text("View in Hangar") }
        OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Back to radar") }
    }
}

/** R3-R6: where the points came from, and how many of this type you now have. */
@Composable
private fun ScoreBreakdown(score: com.planecatcher.core.progress.CatchScore) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Text("${score.base} for the tier", color = muted)
        if (score.newTypeBonus > 0) Text("+${score.newTypeBonus} new type bonus!", color = MaterialTheme.colorScheme.primary)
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
    Button(onClick = onDone) { Text("Back to radar") }
}
