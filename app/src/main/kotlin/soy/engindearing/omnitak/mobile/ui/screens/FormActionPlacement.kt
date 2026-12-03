package soy.engindearing.omnitak.mobile.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity

/**
 * Where the main button of a form screen lives (#287).
 *
 * Vehicle Connect and Add Server keep Connect / Save Server in the Scaffold's bottom
 * bar, which rides above the keyboard. On a phone in landscape the keyboard covers
 * about two thirds of the height, so the top bar, the bar with its button and the
 * keyboard leave the form no height at all and the field being typed in cannot be
 * seen.
 *
 * While this is true the screen drops the bottom bar and puts the same button at the
 * end of its scrolling form, and the form takes the keyboard inset itself (see
 * [formKeyboardInset]). The form then has the whole height above the keyboard, and
 * the button scrolls into view.
 *
 * It is true only in landscape with the keyboard up. Portrait, and landscape with the
 * keyboard down, keep the pinned bar as it was.
 */
@Composable
internal fun rememberActionJoinsForm(): Boolean {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    // Derived, so the screen is recomposed when the keyboard comes or goes and not on
    // every frame of its animation. Not read at all in portrait.
    val keyboardUp by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    return landscape && keyboardUp
}

/**
 * The form column's keyboard handling for [rememberActionJoinsForm].
 *
 * Without a bottom bar the Scaffold's [inner] padding no longer follows the keyboard,
 * so the column applies it. [inner] is declared consumed first: it already holds the
 * navigation bar inset, which the keyboard inset includes, and the two are not to be
 * added. When the button is still in the bottom bar this changes nothing, because
 * that bar applies the keyboard inset and [inner] follows it.
 */
internal fun Modifier.formKeyboardInset(inner: PaddingValues, actionJoinsForm: Boolean): Modifier =
    if (actionJoinsForm) consumeWindowInsets(inner).imePadding() else this
