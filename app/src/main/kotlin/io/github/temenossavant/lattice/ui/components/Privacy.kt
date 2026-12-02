package io.github.temenossavant.lattice.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.random.Random

/** True while "Public mode" is on: wallet content is scrambled until you press and hold it. */
val LocalPublicMode = compositionLocalOf { false }

/** True while the finger is down on the surrounding [Peek] area. */
private val LocalPeeking = compositionLocalOf { false }

/** Whether content here should be scrambled right now. */
@Composable
fun isHidden(): Boolean = LocalPublicMode.current && !LocalPeeking.current

/**
 * An area that reveals its content only while it's being pressed (in Public mode). It reacts on
 * the very first touch and hides again the moment the finger lifts or the gesture is cancelled.
 * Touches aren't consumed, so taps and scrolling still work as usual underneath.
 */
@Composable
fun Peek(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val public = LocalPublicMode.current
    val outer = LocalPeeking.current
    var pressed by remember { mutableStateOf(false) }
    val m = if (!public) modifier else modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            pressed = true
            try {
                while (true) {
                    val e = awaitPointerEvent(PointerEventPass.Initial)
                    if (e.changes.none { it.pressed }) break
                }
            } finally {
                pressed = false
            }
        }
    }
    Box(m) {
        CompositionLocalProvider(LocalPeeking provides (pressed || outer || !public)) { content() }
    }
}

private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz#%&@$?!ΣΞΛΨΩ"

/** Same-length gibberish (spaces kept so layout doesn't jump), stable for a given text. */
fun scramble(text: String): String {
    val r = Random(text.hashCode() * 31 + SESSION_SALT)
    return buildString(text.length) {
        for (c in text) append(
            when {
                c == ' ' || c == '\n' -> c
                c.isDigit() -> ('0' + r.nextInt(10))
                else -> LETTERS[r.nextInt(LETTERS.length)]
            },
        )
    }
}

private val SESSION_SALT = Random.nextInt()

/** This text, or gibberish while Public mode hides it. */
@Composable
fun String.shown(): String = if (isHidden()) scramble(this) else this
