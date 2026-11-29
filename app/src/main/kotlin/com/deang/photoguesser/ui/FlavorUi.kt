package com.deang.photoguesser.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.setValue
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Flavor
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiEasing
import com.deang.photoguesser.oneui.OneUiShapes

private val Gold = Color(0xFFF5B82E)

/** Easter egg for the top scorer: "Jakinop! — <name> è Il Sindaco", with a bobbing crown. */
@Composable
fun SindacoBanner(name: String, points: Int, photo: Any?, modifier: Modifier = Modifier, avatarSize: Dp = 96.dp) {
    val t = rememberInfiniteTransition(label = "sindaco")
    val bob by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = OneUiEasing.SineInOut33), RepeatMode.Reverse), label = "bob")
    Column(
        modifier.fillMaxWidth().clip(OneUiShapes.Card)
            .background(Brush.verticalGradient(listOf(Gold.copy(alpha = 0.28f), OneUi.colors.surface)))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon(R.drawable.ic_crown), null, tint = Gold, // ONEUI-FALLBACK: workspace_premium (crown)
            modifier = Modifier.size(44.dp).offset(y = (-4 * bob).dp).graphicsLayer { rotationZ = -8f + 16f * bob })
        Box(Modifier.size(avatarSize)) { Avatar(name, avatarSize, photo = photo) }
        Spacer(Modifier.height(12.dp))
        Text(Flavor.SINDACO_SHOUT, style = OneUi.type.displayBold.copy(fontSize = 34.sp, lineHeight = 38.sp), color = Gold)
        Text("$name è ${Flavor.SINDACO_TITLE}", style = OneUi.type.hero.copy(fontSize = 26.sp, lineHeight = 30.sp), color = OneUi.colors.onSurface, textAlign = TextAlign.Center)
        Text("${formatPoints(points)} points", style = OneUi.type.body.copy(fontWeight = FontWeight.SemiBold), color = OneUi.colors.onSurfaceVariant)
    }
}

/** Roast (red-ish) or motivational quote (blue-ish) line. */
@Composable
fun FlavorLine(text: String, roast: Boolean, modifier: Modifier = Modifier) {
    val tint = if (roast) OneUi.colors.negative else OneUi.colors.accent
    Text(
        if (roast) text else "“$text”",
        style = OneUi.type.body.copy(fontWeight = if (roast) FontWeight.SemiBold else FontWeight.Normal),
        color = tint, textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth().clip(OneUiShapes.Thumb).background(tint.copy(alpha = 0.10f)).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** One UI-style switch: capsule track (accent when on), white thumb, eased slide. */
@Composable
fun OneUiSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = OneUi.colors
    val pos by androidx.compose.animation.core.animateFloatAsState(if (checked) 1f else 0f, tween(250, easing = OneUiEasing.Default), label = "switch")
    Box(
        modifier.size(width = 46.dp, height = 26.dp).clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.lerp(c.surfaceContainerHigh, c.accent, pos))
            .toggleable(checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
            .padding(3.dp),
    ) {
        Box(Modifier.offset(x = (20 * pos).dp).size(20.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White))
    }
}


/** Row with title, summary and a switch on the right (tapping the row toggles). */
@Composable
fun SwitchRow(title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.fillMaxWidth().clip(OneUiShapes.Thumb)
            .toggleable(checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = OneUi.type.listPrimary, color = OneUi.colors.onSurface)
            Text(summary, style = OneUi.type.listSecondary, color = OneUi.colors.onSurfaceVariant)
        }
        Spacer(Modifier.size(12.dp))
        OneUiSwitch(checked, onChange)
    }
}

/**
 * Editor for the host's roasts & quotes: switch them on/off, add your own lines, delete any line,
 * or go back to the built-in ones. Saved on this device.
 */
@Composable
fun FlavorEditorDialog(
    config: com.deang.photoguesser.model.FlavorConfig,
    onEnabled: (Boolean) -> Unit,
    onAddRoast: (String) -> Unit,
    onAddQuote: (String) -> Unit,
    onRemoveRoast: (Int) -> Unit,
    onRemoveQuote: (Int) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    var draft by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("") }
    val c = OneUi.colors
    val lines = if (tab == 0) config.roasts else config.quotes
    val add = { if (draft.isNotBlank()) { if (tab == 0) onAddRoast(draft) else onAddQuote(draft); draft = "" } }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 640.dp).fillMaxWidth().heightIn(max = 760.dp)
                .clip(OneUiShapes.Panel).background(c.surface).padding(20.dp),
        ) {
            Text("Roasts & quotes", style = OneUi.type.sectionHeader, color = c.onSurface)
            Spacer(Modifier.height(8.dp))
            SwitchRow("Show roasts & quotes", "Worst guess of each round gets roasted; others get a quote.", config.enabled, onEnabled)
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.Row {
                com.deang.photoguesser.oneui.OneUiChip("Roasts (${config.roasts.size})", selected = tab == 0) { tab = 0 }
                com.deang.photoguesser.oneui.OneUiChip("Quotes (${config.quotes.size})", selected = tab == 1) { tab = 1 }
            }
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                items(lines.size) { i ->
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(lines[i], style = OneUi.type.body, color = c.onSurface, modifier = Modifier.weight(1f))
                        IconAction(R.drawable.ic_close, "Delete line", tint = c.onSurfaceVariant) { if (tab == 0) onRemoveRoast(i) else onRemoveQuote(i) } // ONEUI-FALLBACK: close
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (tab == 0) Text("Write {name} where the player's name goes, e.g. \"{name} needs a compass\".", style = OneUi.type.caption, color = c.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            CapsuleField(draft, { draft = it.take(160) }, if (tab == 0) "New roast…" else "New quote…", onDone = add)
            Spacer(Modifier.height(10.dp))
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                TonalButton("Reset", Modifier.weight(1f), leading = R.drawable.ic_refresh, onClick = onReset) // ONEUI-FALLBACK: refresh
                TonalButton("Add", Modifier.weight(1f), leading = R.drawable.ic_add, enabled = draft.isNotBlank(), onClick = add) // ONEUI-FALLBACK: add
                PrimaryButton("Done", Modifier.weight(1f), onClick = onDismiss)
            }
        }
    }
}