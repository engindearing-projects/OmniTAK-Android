package soy.engindearing.omnitak.mobile.ui.screens

import android.app.Application
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * #287 - on a phone in landscape with the keyboard up, Vehicle Connect's bottom bar (it applies the whole keyboard
 * height as padding) and the top bar left the form no height, so the field being typed in could not be seen. The
 * button now moves into the form while that is so ([rememberActionJoinsForm], [formKeyboardInset]).
 *
 * The two screens are Scaffolds with a top bar, a bar for the button and the form. This composes that arrangement
 * with the real helpers, puts a phone's status bar, gesture bar and keyboard on it through the window insets, and
 * measures the box the form fills. Sizes are those of the emulator the bug was seen on: 411 dp high in landscape,
 * a keyboard of 263 dp (690 of 1080 px).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], application = Application::class)
class FormActionPlacementTest {

    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var buttonInForm: Boolean? = null
    private var form = IntSize.Zero

    private fun px(dp: Int) = (dp * compose.activity.resources.displayMetrics.density).toInt()

    /**
     * The screens' arrangement: a top bar of 64 dp under the status bar, the form, and while [pinnedAlways] or the
     * keyboard is not up in landscape, a bar for the button (40 dp, 12 dp of padding above and below) that rides above
     * the keyboard. [pinnedAlways] is the screens as they were before #287.
     */
    private fun showScreen(pinnedAlways: Boolean = false) {
        compose.runOnUiThread { WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false) }
        compose.setContent {
            val actionJoinsForm = rememberActionJoinsForm() && !pinnedAlways
            SideEffect { buttonInForm = actionJoinsForm }
            Scaffold(
                topBar = { Box(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).height(64.dp)) },
                bottomBar = {
                    if (!actionJoinsForm) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(WindowInsets.navigationBars)
                                .imePadding()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) { Box(Modifier.fillMaxWidth().height(40.dp)) }
                    }
                },
            ) { inner ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(inner)
                        .formKeyboardInset(inner, actionJoinsForm)
                        .onSizeChanged { form = it },
                )
            }
        }
        compose.waitForIdle()
    }

    /** The keyboard at [heightPx] (0 hides it) on a phone with a status bar and a gesture bar of 24 dp each. */
    private fun keyboard(heightPx: Int) {
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(24), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, px(24)))
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, heightPx))
                .setVisible(WindowInsetsCompat.Type.ime(), heightPx > 0)
                .build()
            composeView(compose.activity.window.decorView)?.let { ViewCompat.dispatchApplyWindowInsets(it, insets) }
        }
        compose.waitForIdle()
    }

    private fun composeView(v: View): View? {
        if (v.javaClass.name.endsWith("AndroidComposeView")) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) composeView(v.getChildAt(i))?.let { return it }
        return null
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun in_landscape_with_the_keyboard_up_the_button_joins_the_form_and_the_form_keeps_the_height_the_keyboard_leaves() {
        showScreen()
        keyboard(px(263))

        assertEquals(true, buttonInForm)
        // 411 dp, less the status bar and the top bar (24 + 64 dp) and the keyboard. The keyboard's inset includes
        // the gesture bar, which is not to be counted twice.
        assertEquals(px(411) - px(24) - px(64) - px(263), form.height)
        assertTrue("room for a field: ${form.height} px", form.height >= px(56))
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun with_the_bar_pinned_as_it_was_the_form_has_no_height_at_all() {
        // The bug: the bar adds the whole keyboard to its own height, so the top bar, that bar and the keyboard take the screen.
        showScreen(pinnedAlways = true)
        keyboard(px(263))

        assertEquals(false, buttonInForm)
        assertEquals(0, form.height)
    }

    @Test @Config(qualifiers = "w891dp-h411dp-land-xxhdpi")
    fun in_landscape_with_the_keyboard_down_the_bar_is_back_and_the_form_is_as_it_was() {
        showScreen()
        keyboard(px(263))
        keyboard(0)

        assertEquals(false, buttonInForm)
        // Above the pinned bar: its button (40 dp), its padding (24 dp) and the gesture bar (24 dp).
        assertEquals(px(411) - px(24) - px(64) - (px(24) + px(24) + px(40)), form.height)
    }

    @Test @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun in_portrait_with_the_keyboard_up_the_bar_rides_above_it_as_before() {
        showScreen()
        keyboard(px(300))

        assertEquals(false, buttonInForm)
        // The bar is as tall as the keyboard plus its button and padding; the form has what is left above it.
        assertEquals(px(891) - px(24) - px(64) - (px(300) + px(12) + px(40) + px(12)), form.height)
    }
}
