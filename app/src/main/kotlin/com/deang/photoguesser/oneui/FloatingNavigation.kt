// Floating bottom navigation pill + top action pill + go-to-top (references/06).
package com.deang.photoguesser.oneui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

data class OneUiNavItem(val label: String, val icon: Painter, val selectedIcon: Painter = icon)

/**
 * Floating bottom navigation capsule.
 * Place at Alignment.BottomCenter with Modifier.navigationBarsPadding().padding(bottom = OneUiDimens.BottomNavOffset).
 * Spec [DECODED/MEASURED]: h 56, padding 4 (2 with 5 items), item 56–96 (typical 75, icon-only 58), max 430,
 * selected capsule = item width × 48 (4dp vertical inset), label 10sp bold when selected.
 */
@Composable
fun OneUiFloatingBottomBar(
    items: List<OneUiNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    iconOnly: Boolean = false,
    itemWidth: Dp = if (iconOnly) OneUiDimens.BottomNavItemIconOnly else OneUiDimens.BottomNavItemTypical,
) {
    val c = OneUi.colors
    val pad = if (items.size >= 5) 2.dp else OneUiDimens.BottomNavPadding
    Row(
        modifier
            .widthIn(max = OneUiDimens.BottomNavMaxWidth)
            .height(OneUiDimens.BottomNavHeight)
            .oneUiGlass(hazeState, CircleShape)
            .padding(horizontal = pad),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { i, item ->
            val selected = i == selectedIndex
            // Tab change: indicator jumps (no slide), starts darker and relaxes with the recoil release curve.
            val pulse = remember { Animatable(0f) }
            LaunchedEffect(selected) {
                if (selected) { pulse.snapTo(1f); pulse.animateTo(0f, tween(OneUiDuration.RecoilRelease, easing = OneUiEasing.Default)) }
            }
            Box(
                Modifier
                    .width(itemWidth.coerceIn(OneUiDimens.BottomNavItemMin, OneUiDimens.BottomNavItemMax))
                    .height(OneUiDimens.BottomNavHeight)
                    .padding(vertical = OneUiDimens.SelectedInset)
                    .recoilClickable(RecoilKind.Button, CircleShape, role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { val s = 1f - 0.04f * pulse.value; scaleX = s; scaleY = s }
                            .background(c.selectedCapsule.copy(alpha = c.selectedCapsule.alpha * (1f + 1.6f * pulse.value)), CircleShape)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(if (selected) item.selectedIcon else item.icon, contentDescription = if (iconOnly) item.label else null,
                        tint = c.onSurface, modifier = Modifier.size(OneUiDimens.IconSize))
                    if (!iconOnly) {
                        Spacer(Modifier.height(2.dp))
                        Text(item.label, style = OneUi.type.navLabel.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal), color = c.onSurface, maxLines = 1)
                    }
                }
            }
        }
    }
}

data class OneUiAction(val icon: Painter, val label: String, val onClick: () -> Unit)

/**
 * Top action pill (collapsed toolbar). Place at TopEnd with
 * Modifier.statusBarsPadding().padding(top = OneUiDimens.TopPillTopOffset, end = OneUiDimens.TopPillEndMargin).
 * Width = 8 + 40 × actions (1 → 48 circle, 2 → 88, 3 → 128).
 */
@Composable
fun OneUiTopActionPill(actions: List<OneUiAction>, hazeState: HazeState, modifier: Modifier = Modifier) {
    Row(
        modifier.height(OneUiDimens.TopPillHeight).oneUiGlass(hazeState, CircleShape).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEach { a ->
            Box(
                Modifier.size(OneUiDimens.ActionSlot).recoilClickable(RecoilKind.Button, CircleShape, onClick = a.onClick),
                contentAlignment = Alignment.Center,
            ) { Icon(a.icon, a.label, tint = OneUi.colors.onSurface, modifier = Modifier.size(OneUiDimens.IconSize)) }
        }
    }
}

/** Go-to-top: 40dp glass circle, fades/scales in (200ms) once [visible]. Place 8dp above the bottom bar. */
@Composable
fun OneUiGoToTop(visible: Boolean, icon: Painter, hazeState: HazeState, modifier: Modifier = Modifier, onClick: () -> Unit) {
    AnimatedVisibility(
        visible, modifier,
        enter = fadeIn(tween(OneUiDuration.GoToTop, easing = OneUiEasing.Default)) + scaleIn(tween(OneUiDuration.GoToTop, easing = OneUiEasing.Default), 0.8f),
        exit = fadeOut(tween(OneUiDuration.Short)) + scaleOut(tween(OneUiDuration.Short), 0.8f),
    ) {
        Box(
            Modifier.size(OneUiDimens.GoToTop).oneUiGlass(hazeState, CircleShape).recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, "Scroll to top", tint = OneUi.colors.onSurface, modifier = Modifier.size(20.dp)) }
    }
}
