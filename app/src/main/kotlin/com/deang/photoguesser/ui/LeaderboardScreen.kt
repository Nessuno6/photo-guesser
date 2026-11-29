package com.deang.photoguesser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Flavor
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.recoilClickable
import com.deang.photoguesser.party.LeaderboardEntry

/** All-time ranking by device ID (stored on this device, updated after every party game it hosts). */
@Composable
fun LeaderboardScreen(vm: AppViewModel) {
    val board by vm.board.collectAsState()
    LaunchedEffect(Unit) { vm.refreshBoard() }
    var editing by rememberSaveable { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<LeaderboardEntry?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    LaunchedEffect(board.isEmpty()) { if (board.isEmpty()) editing = false }
    val c = OneUi.colors
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar(
                title = "Leaderboard",
                onBack = { vm.back() },
                subtitle = if (editing) "Tap × to remove a player" else "All-time · points follow the player, not the nickname",
            ) {
                if (board.isNotEmpty()) {
                    IconAction(
                        id = if (editing) R.drawable.ic_check else R.drawable.ic_edit, // ONEUI-FALLBACK: check / edit
                        label = if (editing) "Done editing" else "Edit leaderboard",
                        tint = if (editing) c.accent else c.onSurface,
                        onClick = { editing = !editing },
                    )
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = OneUiDimens.PageMargin, end = OneUiDimens.PageMargin, bottom = bottom + 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (board.isEmpty()) {
                    item {
                        InfoCard("No games yet", "Host a party: every finished game adds the players' points here.",
                            iconId = R.drawable.ic_leaderboard, modifier = Modifier.widthIn(max = 640.dp).padding(top = 24.dp)) // ONEUI-FALLBACK: leaderboard
                    }
                }
                board.firstOrNull()?.let { top ->
                    item("sindaco") {
                        SindacoBanner(top.name, top.totalPoints.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), photo = null,
                            modifier = Modifier.widthIn(max = 640.dp).padding(top = 8.dp, bottom = 12.dp))
                    }
                }
                itemsIndexed(board, key = { _, e -> e.id.ifBlank { "name:" + e.name.lowercase() } }) { i, e ->
                    Column(
                        Modifier.widthIn(max = 640.dp).fillMaxWidth()
                            .clip(when { board.size == 1 -> OneUiShapes.Card; i == 0 -> TopCard; i == board.lastIndex -> BottomCard; else -> MiddleCard })
                            .background(c.surface),
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", style = OneUi.type.sectionHeader, color = if (i == 0) Color(0xFFF5B82E) else c.onSurfaceVariant, modifier = Modifier.width(36.dp))
                            Avatar(e.name, 40.dp)
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(e.name, style = OneUi.type.listPrimary.copy(fontWeight = FontWeight.SemiBold), color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (i == 0) {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(icon(R.drawable.ic_crown), Flavor.SINDACO_TITLE, tint = Color(0xFFF5B82E), modifier = Modifier.size(18.dp)) // ONEUI-FALLBACK: workspace_premium
                                    }
                                }
                                Text(
                                    "${e.games} game${if (e.games == 1) "" else "s"} · ${e.wins} win${if (e.wins == 1) "" else "s"} · best ${formatPoints(e.bestGame)} · avg ${formatPoints(e.average)}",
                                    style = OneUi.type.listSecondary, color = c.onSurfaceVariant,
                                )
                            }
                            Text(formatPoints(e.totalPoints.toInt()), style = OneUi.type.button, color = c.onSurface)
                            if (editing) {
                                Spacer(Modifier.width(6.dp))
                                IconAction(R.drawable.ic_close, "Remove ${e.name}", tint = c.negative) { confirmRemove = e } // ONEUI-FALLBACK: close
                            }
                        }
                        if (i < board.lastIndex) HorizontalDivider(Modifier.padding(start = 106.dp, end = 16.dp), thickness = 0.5.dp, color = c.divider)
                    }
                }
                if (editing && board.isNotEmpty()) {
                    item("clear-all") {
                        Spacer(Modifier.height(16.dp))
                        TonalButton("Clear entire leaderboard", Modifier.widthIn(max = 640.dp).fillMaxWidth()) { confirmClear = true }
                    }
                }
            }
        }
    }

    confirmRemove?.let { entry ->
        ConfirmDeleteDialog(
            title = "Remove ${entry.name}?",
            body = "Their ${formatPoints(entry.totalPoints.toInt())} points across ${entry.games} game${if (entry.games == 1) "" else "s"} will be deleted from this device.",
            confirmText = "Remove",
            onDismiss = { confirmRemove = null },
            onConfirm = { vm.removeFromBoard(entry); confirmRemove = null },
        )
    }

    if (confirmClear) {
        ConfirmDeleteDialog(
            title = "Clear leaderboard?",
            body = "All players and scores on this device will be permanently deleted.",
            confirmText = "Clear all",
            onDismiss = { confirmClear = false },
            onConfirm = { vm.clearBoard(); confirmClear = false; editing = false },
        )
    }
}

@Composable
private fun ConfirmDeleteDialog(title: String, body: String, confirmText: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val c = OneUi.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(OneUiShapes.Panel).background(c.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = OneUi.type.sectionHeader, color = c.onSurface)
            Text(body, style = OneUi.type.body, color = c.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TonalButton("Cancel", Modifier.weight(1f), onClick = onDismiss)
                Row(
                    Modifier.weight(1f).height(44.dp).clip(OneUiShapes.Capsule).background(c.negative)
                        .recoilClickable(RecoilKind.Button, OneUiShapes.Capsule, onClick = onConfirm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(confirmText, style = OneUi.type.button, color = Color.White)
                }
            }
        }
    }
}

private val TopCard = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
private val BottomCard = androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
private val MiddleCard = androidx.compose.ui.graphics.RectangleShape
