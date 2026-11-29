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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Flavor
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiShapes

/** All-time ranking by nickname (stored on this device, updated after every party game it hosts). */
@Composable
fun LeaderboardScreen(vm: AppViewModel) {
    val board by vm.board.collectAsState()
    LaunchedEffect(Unit) { vm.refreshBoard() }
    val c = OneUi.colors
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar("Leaderboard", { vm.back() }, subtitle = "All-time · points follow the player, not the nickname")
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
                        }
                        if (i < board.lastIndex) HorizontalDivider(Modifier.padding(start = 106.dp, end = 16.dp), thickness = 0.5.dp, color = c.divider)
                    }
                }
            }
        }
    }
}

private val TopCard = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
private val BottomCard = androidx.compose.foundation.shape.RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp)
private val MiddleCard = androidx.compose.ui.graphics.RectangleShape
