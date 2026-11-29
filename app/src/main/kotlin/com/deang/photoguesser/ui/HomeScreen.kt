package com.deang.photoguesser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import com.deang.photoguesser.oneui.OneUiShapes
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.Screen
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiCardGroup
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiHeroScaffold
import com.deang.photoguesser.oneui.OneUiListRow
import com.deang.photoguesser.oneui.OneUiSectionLabel
import com.deang.photoguesser.oneui.OneUiTopEdgeVeil
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(vm: AppViewModel) {
    val nearbyGate = rememberNearbyGate()
    val mediaGate = rememberMediaGate()

    val actions = HomeActions(
        onHost = { nearbyGate { vm.hostParty() } },
        onJoin = { vm.go(Screen.Join) },
        onSolo = { mediaGate { vm.startSolo() } },
        onLeaderboard = { vm.refreshBoard(); vm.go(Screen.Leaderboard) },
    )

    val subtitle = "Guess where your photos were taken"
    AdaptivePage {
        if (!isWide()) {
            // Phone: List/Hub archetype — hero header (34.8% of height) collapsing on scroll.
            OneUiHeroScaffold(
                title = "Photo Guesser",
                subtitle = subtitle,
                actions = emptyList(),
                upIcon = painterResource(R.drawable.ic_keyboard_arrow_up), // ONEUI-FALLBACK: keyboard_arrow_up
            ) { homeItems(vm, actions) }
        } else {
            // Tablet: everything on the left (title + actions), a satellite world map with a flying plane on the right.
            val haze = remember { HazeState() }
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(0.42f).fillMaxHeight()) {
                    LazyColumn(
                        Modifier.fillMaxSize().hazeSource(haze),
                        contentPadding = PaddingValues(start = OneUiDimens.PageMargin, end = OneUiDimens.PageMargin, top = top + 56.dp, bottom = bottom + 32.dp),
                    ) {
                        item("title") {
                            Column(Modifier.padding(start = 14.dp, bottom = 24.dp)) {
                                Text("Photo Guesser", style = OneUi.type.hero.copy(fontSize = OneUi.type.hero.fontSize * 1.25f), color = OneUi.colors.onSurface)
                                Spacer(Modifier.height(6.dp))
                                Text(subtitle, style = OneUi.type.heroSubtitle, color = OneUi.colors.onSurfaceVariant)
                            }
                        }
                        homeItems(vm, actions)
                    }
                    OneUiTopEdgeVeil(haze, Modifier.align(Alignment.TopCenter))
                }
                Box(
                    Modifier.weight(0.58f).fillMaxHeight()
                        .padding(top = top + 10.dp, bottom = bottom + 10.dp, end = OneUiDimens.PageMargin)
                        .clip(OneUiShapes.Card),
                ) {
                    FlightMap(Modifier.fillMaxSize())
                    Text(MapStyles.ATTRIBUTION, style = OneUi.type.caption.copy(fontSize = 9.sp), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
                }
            }
        }
    }
}

private class HomeActions(val onHost: () -> Unit, val onJoin: () -> Unit, val onSolo: () -> Unit, val onLeaderboard: () -> Unit)

private fun LazyListScope.homeItems(vm: AppViewModel, a: HomeActions) {
    item("profile") { Column { OneUiSectionLabel("You"); ProfileRow(vm); Spacer(Modifier.height(8.dp)); PhotoPoolRow(vm) } }
    item("party-label") { OneUiSectionLabel("Party mode") }
    item("party") {
        OneUiCardGroup {
            OneUiListRow(
                title = "Host a party",
                summary = "Use this device as the shared screen (best on a tablet). Everyone sends ~10 photos, then guesses each other's.",
                leadingIcon = painterResource(R.drawable.ic_tablet), // One UI icon: list_ic_tablet
                leadingCircleColor = OneUi.colors.accent,
                onClick = a.onHost,
            )
            OneUiListRow(
                title = "Join a party",
                summary = "Your phone suggests photos of places from Samsung Gallery; swap any before sending.",
                leadingIcon = painterResource(R.drawable.ic_smartphone), // ONEUI-FALLBACK: smartphone
                leadingCircleColor = OneUi.colors.positive,
                showDivider = false,
                onClick = a.onJoin,
            )
        }
    }
    item("more-label") { OneUiSectionLabel("More") }
    item("more") {
        OneUiCardGroup {
            OneUiListRow(
                title = "Solo game",
                summary = "10 random photos of places from your gallery. Indoor shots and screenshots are skipped.",
                leadingIcon = painterResource(R.drawable.ic_shuffle), // ONEUI-FALLBACK: shuffle
                leadingCircleColor = OneUi.colors.warning,
                onClick = a.onSolo,
            )
            OneUiListRow(
                title = "Leaderboard",
                summary = "All-time ranking of everyone who played a party on this device.",
                leadingIcon = painterResource(R.drawable.ic_leaderboard), // ONEUI-FALLBACK: leaderboard
                leadingCircleColor = OneUi.colors.negative,
                showDivider = false,
                onClick = a.onLeaderboard,
            )
        }
    }
    item("spacer") { Spacer(Modifier.height(24.dp).background(OneUi.colors.background)) }
}