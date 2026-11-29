package com.deang.photoguesser.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiEasing

/**
 * One UI-style indeterminate spinner, re-implemented (no Samsung code or assets): a thin rounded arc that
 * rotates at a constant speed while its length breathes with the One UI looping curve
 * (sine_in_out_33 = cubic-bezier(0.33, 0, 0.67, 1), the skill's curve for looping/progress motion).
 * // INFERRED: exact Samsung timings are not in the skill; 1.2 s turn, 0.9 s breathe.
 */
@Composable
fun OneUiSpinner(modifier: Modifier = Modifier, color: Color = OneUi.colors.accent) {
    val t = rememberInfiniteTransition(label = "spinner")
    val rotation by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "rot")
    val sweep by t.animateFloat(40f, 250f, infiniteRepeatable(tween(900, easing = OneUiEasing.SineInOut33), RepeatMode.Reverse), label = "sweep")
    val track = color.copy(alpha = 0.16f)
    Canvas(modifier) {
        val w = size.minDimension * 0.11f
        val inset = w / 2
        val arcSize = androidx.compose.ui.geometry.Size(size.minDimension - w, size.minDimension - w)
        val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
        drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(w))
        drawArc(color, rotation - sweep / 2, sweep, false, topLeft, arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}
