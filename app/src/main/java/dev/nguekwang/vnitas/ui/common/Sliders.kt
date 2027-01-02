package dev.nguekwang.vnitas.ui.common

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.RangeSliderState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Room kept free around a control, so that it never comes close to the one next to it
 * (AGENTS.md: nothing nearly touches).
 */
val Clearance = 8.dp

/** Material's thumb is as high as a button (44dp) and all but touches the row above and below. */
private val Thumb = DpSize(4.dp, 24.dp)

/** The one slider of the app: a short thumb, and room to its left and right. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val touch = remember { MutableInteractionSource() }
    val state = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    state.value = value
    Slider(
        state = state, onValueChange = onValueChange, modifier = modifier.padding(horizontal = Clearance),
        onValueChangeFinished = onValueChangeFinished, interactionSource = touch,
        thumb = { SliderDefaults.Thumb(touch, thumbSize = Thumb) },
    )
}

/** [AppSlider] with two thumbs, for a part of a length. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRangeSlider(
    value: ClosedFloatingPointRange<Float>,
    onValueChange: (ClosedFloatingPointRange<Float>) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val start = remember { MutableInteractionSource() }
    val end = remember { MutableInteractionSource() }
    val state = remember(valueRange) { RangeSliderState(value.start, value.endInclusive, 0, valueRange) }
    state.startValue = value.start
    state.endValue = value.endInclusive
    RangeSlider(
        state = state, onValueChange = onValueChange, modifier = modifier.padding(horizontal = Clearance),
        onValueChangeFinished = onValueChangeFinished,
        startThumbInteractionSource = start, endThumbInteractionSource = end,
        startThumb = { SliderDefaults.Thumb(start, thumbSize = Thumb) },
        endThumb = { SliderDefaults.Thumb(end, thumbSize = Thumb) },
    )
}
