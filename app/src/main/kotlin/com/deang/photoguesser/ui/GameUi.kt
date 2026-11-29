package com.deang.photoguesser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Geo
import com.deang.photoguesser.model.Standing
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiEasing
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.oneUiGlass
import com.deang.photoguesser.oneui.recoilClickable
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

/**
 * Photo + map game layout.
 *  Phone (compact): photo card on top (~40%), full-bleed map below, floating glass action at the bottom.
 *  Tablet (≥600dp): photo pane and map pane side by side; the action floats over the map pane.
 */
@Composable
fun GameLayout(
    photo: Any?,
    onBack: () -> Unit,
    status: @Composable (HazeState) -> Unit,
    map: @Composable (Modifier) -> Unit,
    bottom: @Composable BoxScope.(HazeState) -> Unit,
    photoOverlay: @Composable BoxScope.() -> Unit = {},
) {
    val haze = remember { HazeState() }
    var fullscreen by remember { mutableStateOf(false) }
    AdaptivePage {
        if (!isWide()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxWidth().weight(0.42f).statusBarsPadding().padding(start = OneUiDimens.PageMargin, end = OneUiDimens.PageMargin, top = 56.dp, bottom = 10.dp)) {
                    PhotoPane(photo, Modifier.fillMaxSize()) { fullscreen = true }
                    photoOverlay()
                }
                Box(Modifier.fillMaxWidth().weight(0.58f).clip(OneUiShapes.Panel)) {
                    map(Modifier.fillMaxSize().hazeSource(haze))
                    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = OneUiDimens.BottomNavOffset)) { bottom(haze) }
                }
            }
            Row(Modifier.statusBarsPadding().padding(horizontal = 4.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconAction(R.drawable.ic_arrow_back_ios_new, "Leave", onClick = onBack) // ONEUI-FALLBACK: arrow_back_ios_new
                Spacer(Modifier.width(4.dp))
                status(haze)
            }
        } else {
            Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(OneUiDimens.PageMargin), horizontalArrangement = Arrangement.spacedBy(OneUiDimens.PageMargin)) {
                Box(Modifier.weight(0.5f).fillMaxHeight()) {
                    PhotoPane(photo, Modifier.fillMaxSize()) { fullscreen = true }
                    photoOverlay()
                    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).oneUiGlass(haze, CircleShape), contentAlignment = Alignment.Center) {
                            IconAction(R.drawable.ic_arrow_back_ios_new, "Leave", onClick = onBack) // ONEUI-FALLBACK: arrow_back_ios_new
                        }
                        Spacer(Modifier.width(8.dp))
                        status(haze)
                    }
                }
                Box(Modifier.weight(0.5f).fillMaxHeight().clip(OneUiShapes.Card)) {
                    map(Modifier.fillMaxSize().hazeSource(haze))
                    Box(Modifier.fillMaxSize().padding(bottom = 16.dp)) { bottom(haze) }
                }
            }
        }
        AnimatedVisibility(fullscreen, enter = fadeIn(tween(220, easing = OneUiEasing.Default)), exit = fadeOut(tween(150))) {
            FullscreenPhoto(photo) { fullscreen = false }
        }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }
}

@Composable
fun PhotoPane(photo: Any?, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier.clip(OneUiShapes.Card).background(Color(0xFF0B0B0C))
            .then(if (onClick != null) Modifier.recoilClickable(RecoilKind.Card, OneUiShapes.Card, onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (photo == null) OneUiSpinner(Modifier.size(32.dp), color = Color.White)
        else AsyncImage(model = photo, contentDescription = "Photo to guess", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun FullscreenPhoto(photo: Any?, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AsyncImage(
            model = photo, contentDescription = "Photo", contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
        )
        Box(Modifier.statusBarsPadding().padding(12.dp).size(48.dp).clip(CircleShape).background(Color(0x99252528)), contentAlignment = Alignment.Center) {
            IconAction(R.drawable.ic_close, "Close", tint = Color.White, onClick = onClose) // ONEUI-FALLBACK: close
        }
    }
}

/** Round counter + timer chip. */
@Composable
fun RoundStatus(haze: HazeState, round: Int, total: Int, secondsLeft: Int?) {
    GlassChip(haze) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$round / $total", style = OneUi.type.chip, color = OneUi.colors.onSurface)
            if (secondsLeft != null) {
                Spacer(Modifier.width(12.dp))
                Icon(icon(R.drawable.ic_timer), null, tint = if (secondsLeft <= 10) OneUi.colors.negative else OneUi.colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) // ONEUI-FALLBACK: timer
                Spacer(Modifier.width(4.dp))
                Text(formatSeconds(secondsLeft), style = OneUi.type.chip.copy(fontWeight = FontWeight.SemiBold), color = if (secondsLeft <= 10) OneUi.colors.negative else OneUi.colors.onSurface)
            }
        }
    }
}

/** Bottom floating glass panel holding the primary action, centred. */
@Composable
fun BoxScope.FloatingActionPanel(haze: HazeState, content: @Composable () -> Unit) {
    Box(
        Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).widthIn(max = 520.dp)
            .oneUiGlass(haze, OneUiShapes.Card).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** "1,234 km · 2,345 pts" reveal summary for one player. */
@Composable
fun ResultSummary(km: Double?, points: Int, caption: String, breakdown: String? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(caption, style = OneUi.type.sectionLabel, color = OneUi.colors.onSurfaceVariant)
        Text("${formatPoints(points)} pts", style = OneUi.type.displayBold.copy(fontSize = OneUi.type.displayBold.fontSize * 0.8f), color = OneUi.colors.onSurface)
        Text(if (km != null) "${Geo.formatKm(km)} away" else "No guess", style = OneUi.type.body, color = OneUi.colors.onSurfaceVariant)
        if (breakdown != null) Text(breakdown, style = OneUi.type.caption, color = OneUi.colors.onSurfaceTertiary)
    }
}

@Composable
fun StandingsList(standings: List<Standing>, me: String? = null, modifier: Modifier = Modifier, avatarOf: (String) -> Any? = { null }) {
    val c = OneUi.colors
    Column(modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface).padding(vertical = 6.dp)) {
        standings.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${i + 1}", style = OneUi.type.button, color = if (i == 0) c.warning else c.onSurfaceVariant, modifier = Modifier.width(24.dp))
                Avatar(s.name, 32.dp, photo = avatarOf(s.name))
                Spacer(Modifier.width(12.dp))
                Text(s.name + if (s.name == me) " (you)" else "", style = OneUi.type.listPrimary.copy(fontWeight = if (s.name == me) FontWeight.SemiBold else FontWeight.Normal),
                    color = c.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatPoints(s.score), style = OneUi.type.button, color = c.onSurface)
            }
        }
    }
}
