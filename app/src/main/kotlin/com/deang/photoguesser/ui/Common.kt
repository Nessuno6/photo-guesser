package com.deang.photoguesser.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deang.photoguesser.R
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.oneUiGlass
import com.deang.photoguesser.oneui.recoilClickable
import dev.chrisbanes.haze.HazeState
import kotlin.math.absoluteValue

/** Window size class used everywhere: < 600dp = phone layout, ≥ 600dp = tablet layout (One UI rule 12). */
enum class WidthClass { Compact, Medium, Expanded }

val LocalWidthClass = staticCompositionLocalOf { WidthClass.Compact }

fun widthClassOf(width: Dp) = when {
    width < 600.dp -> WidthClass.Compact
    width < 840.dp -> WidthClass.Medium
    else -> WidthClass.Expanded
}

@Composable
fun isWide() = LocalWidthClass.current != WidthClass.Compact

@Composable
fun icon(@DrawableRes id: Int) = painterResource(id)

/** Accent-filled capsule: the one primary action of a screen. */
@Composable
fun PrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    @DrawableRes leading: Int? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = OneUi.colors
    Row(
        modifier.heightIn(min = 48.dp).clip(CircleShape)
            .background(if (enabled) c.accent else c.surfaceContainer)
            .recoilClickable(RecoilKind.Button, CircleShape, enabled = enabled, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val fg = if (enabled) Color.White else c.onSurfaceVariant
        if (leading != null) {
            Icon(icon(leading), null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = OneUi.type.button, color = fg, maxLines = 1)
    }
}

/** Tonal capsule (secondary). */
@Composable
fun TonalButton(text: String, modifier: Modifier = Modifier, @DrawableRes leading: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    val c = OneUi.colors
    Row(
        modifier.heightIn(min = 44.dp).clip(CircleShape).background(c.surfaceContainer)
            .recoilClickable(RecoilKind.Button, CircleShape, enabled = enabled, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val fg = c.onSurface.copy(alpha = if (enabled) 1f else 0.4f)
        if (leading != null) { Icon(icon(leading), null, tint = fg, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = OneUi.type.button, color = fg, maxLines = 1)
    }
}

/** 40dp round icon button (toolbar / glass pills). */
@Composable
fun IconAction(@DrawableRes id: Int, label: String, modifier: Modifier = Modifier, tint: Color = OneUi.colors.onSurface, onClick: () -> Unit) {
    Box(modifier.size(OneUiDimens.ActionSlot).recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon(id), label, tint = tint, modifier = Modifier.size(OneUiDimens.IconSize))
    }
}

/**
 * Detail / sub-page toolbar (64dp): back chevron, compact left title, optional trailing content.
 * Sits on the page background (it is not a coloured bar).
 */
@Composable
fun SubpageToolbar(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, subtitle: String? = null, trailing: @Composable () -> Unit = {}) {
    val c = OneUi.colors
    Row(
        modifier.fillMaxWidth().statusBarsPadding().height(OneUiDimens.ToolbarHeight).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconAction(R.drawable.ic_arrow_back_ios_new, "Back", onClick = onBack) // ONEUI-FALLBACK: arrow_back_ios_new
        else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = OneUi.type.subpageTitle, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = OneUi.type.caption, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
        Spacer(Modifier.width(8.dp))
    }
}

/** Capsule text field (One UI search/input style) on a card surface. */
@Composable
fun CapsuleField(value: String, onValueChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    val c = OneUi.colors
    Box(
        modifier.fillMaxWidth().height(OneUiDimens.InputPillHeight + 6.dp).clip(CircleShape).background(c.surface).padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) Text(placeholder, style = OneUi.type.listPrimary, color = c.onSurfaceTertiary)
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true,
            textStyle = OneUi.type.listPrimary.copy(color = c.onSurface),
            cursorBrush = SolidColor(c.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Small glass capsule for floating status (round counter, timer). */
@Composable
fun GlassChip(hazeState: HazeState, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.height(40.dp).oneUiGlass(hazeState, CircleShape).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) { content() }
}

/** Empty / info state inside a card. */
@Composable
fun InfoCard(title: String, body: String, modifier: Modifier = Modifier, @DrawableRes iconId: Int? = null, action: (@Composable () -> Unit)? = null) {
    val c = OneUi.colors
    Column(
        modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (iconId != null) Icon(icon(iconId), null, tint = c.onSurfaceVariant, modifier = Modifier.size(32.dp))
        Text(title, style = OneUi.type.sectionHeader, color = c.onSurface)
        Text(body, style = OneUi.type.body, color = c.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(8.dp)); action() }
    }
}

/** Page background box that records the window width class for children. */
@Composable
fun AdaptivePage(content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(OneUi.colors.background)) {
        androidx.compose.runtime.CompositionLocalProvider(LocalWidthClass provides widthClassOf(maxWidth)) { content() }
    }
}

/** Stable per-player colour for map pins and avatars. */
private val playerPalette = listOf(
    Color(0xFF3E91FF), Color(0xFFE8453C), Color(0xFF25B871), Color(0xFFF59E1B), Color(0xFF9B5CF6),
    Color(0xFF14B8C4), Color(0xFFEC4899), Color(0xFF8D6E63), Color(0xFF64748B), Color(0xFF84CC16),
)

fun playerColor(name: String): Color = playerPalette[name.hashCode().absoluteValue % playerPalette.size]

/** The real location pin colour. */
val ActualColor = Color(0xFF17171A)

/** Player avatar: their selfie when [photo] is set, otherwise a coloured initial. */
@Composable
fun Avatar(name: String, size: Dp = 36.dp, dimmed: Boolean = false, photo: Any? = null) {
    Box(
        Modifier.size(size).clip(CircleShape).background(playerColor(name).copy(alpha = if (dimmed) 0.35f else 1f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(name.take(1).uppercase(), style = OneUi.type.button, color = Color.White)
        if (photo != null) coil3.compose.AsyncImage(
            photo, name, contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.matchParentSize(), alpha = if (dimmed) 0.4f else 1f,
        )
    }
}

fun formatPoints(p: Int): String = String.format(java.util.Locale.getDefault(), "%,d", p)

fun formatSeconds(s: Int): String = "%d:%02d".format(s / 60, s % 60)
