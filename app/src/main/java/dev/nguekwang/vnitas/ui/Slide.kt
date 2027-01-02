package dev.nguekwang.vnitas.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.navigationevent.NavigationEvent

/**
 * How one screen moves over another (owner, 2027-01-01): the upper screen slides in from the right
 * and out to the right, while the one under it moves a quarter as far. Nothing shrinks or fades.
 * During the back gesture the upper screen follows the finger; let go early and it comes back.
 * The video player is its own activity and has the same movement in res/anim/slide_*.xml.
 */
object Slide {
    const val MILLIS = 250
    private const val UNDER = 4

    private fun spec(easing: Easing) = tween<androidx.compose.ui.unit.IntOffset>(MILLIS, easing = easing)

    val open: EnterTransition = slideInHorizontally(spec(FastOutSlowInEasing)) { it }
    val cover: ExitTransition = slideOutHorizontally(spec(FastOutSlowInEasing)) { -it / UNDER }
    val uncover: EnterTransition = slideInHorizontally(spec(FastOutSlowInEasing)) { -it / UNDER }
    val close: ExitTransition = slideOutHorizontally(spec(FastOutSlowInEasing)) { it }

    /** The music player swiped down: it goes on down, off the screen under it, which stays. */
    val down: ExitTransition = slideOutVertically(spec(FastOutSlowInEasing)) { it }

    /** Linear, so the screen stays under the finger; it leaves the way the finger goes. */
    fun uncoverByFinger(edge: Int): EnterTransition = slideInHorizontally(spec(LinearEasing)) { -way(edge) * it / UNDER }
    fun closeByFinger(edge: Int): ExitTransition = slideOutHorizontally(spec(LinearEasing)) { way(edge) * it }

    private fun way(edge: Int) = if (edge == NavigationEvent.EDGE_RIGHT) -1 else 1
}
