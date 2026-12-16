package com.planecatcher

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.planecatcher.core.model.Tier
import com.planecatcher.core.rules.JumpStatus
import com.planecatcher.ui.common.TierBadge
import com.planecatcher.ui.home.JumpCard
import com.planecatcher.ui.theme.PlaneCatcherTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** R24: renders a few real screens' parts to catch crashes in Compose code. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ComposeSmokeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun jump_card_and_tier_badge_render() {
        compose.setContent {
            PlaneCatcherTheme {
                androidx.compose.foundation.layout.Column {
                    JumpCard(JumpStatus.Ready, onOpen = {}, onEnd = {})
                    TierBadge(Tier.LEGENDARY)
                }
            }
        }
        compose.onNodeWithText("Location Jump ready").assertIsDisplayed()
        compose.onNodeWithText("♛ LEGENDARY").assertIsDisplayed()
    }
}
