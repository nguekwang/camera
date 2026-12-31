package dev.nguekwang.unitas

import android.Manifest
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/**
 * Runs on an emulator against the r8check build (the release build after R8), so code that R8
 * removed or renamed but is still needed shows up as a crash here, not on the phone.
 * Opens every bottom tab, then goes back to fons.
 */
@RunWith(AndroidJUnit4::class)
class R8TabsTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(GrantPermissionRule.grant(
            Manifest.permission.CAMERA,
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS,
        ))
        .around(compose)

    @Test
    fun everyTabOpens() {
        for (tab in listOf(TopTab.OFFICINA, TopTab.HORREA, TopTab.TEMPERATIO, TopTab.FONS)) {
            compose.onNodeWithContentDescription(tab.label).performClick()
            compose.waitForIdle()
        }
    }
}
