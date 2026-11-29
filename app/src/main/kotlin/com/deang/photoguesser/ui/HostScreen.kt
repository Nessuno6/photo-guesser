package com.deang.photoguesser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Geo
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiCardGroup
import com.deang.photoguesser.oneui.OneUiChip
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiSectionLabel
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.oneUiGlass
import com.deang.photoguesser.oneui.recoilClickable
import com.deang.photoguesser.party.HostController
import com.deang.photoguesser.party.HostPhase
import com.deang.photoguesser.party.HostState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun HostScreen(vm: AppViewModel) {
    val s by vm.host.state.collectAsState()
    val hostAndPlay by vm.hostAndPlay.collectAsState()
    val back = { vm.back(); Unit }
    // In Host & Play mode, automatically jump into the player screen when the game begins.
    LaunchedEffect(hostAndPlay, s.phase) {
        if (hostAndPlay && (s.phase == HostPhase.Guessing || s.phase == HostPhase.Live)) {
            vm.go(com.deang.photoguesser.Screen.Join)
        }
    }
    Box(Modifier.fillMaxSize()) {
        when (s.phase) {
            HostPhase.Lobby -> HostLobby(vm.host, s, vm.hostName, back)
            HostPhase.Guessing -> HostGuessing(vm.host, s)
            HostPhase.Reveal -> HostReveal(vm.host, s)
            HostPhase.Live -> HostLive(vm.host, s)
            HostPhase.Over -> HostOver(vm.host, s, back)
        }
        if (hostAndPlay) {
            HostPlayTogglePill(
                label = "Play",
                iconId = R.drawable.ic_play_arrow, // ONEUI-FALLBACK: play_arrow
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = OneUiDimens.TopPillTopOffset, end = OneUiDimens.TopPillEndMargin),
                onClick = { vm.go(com.deang.photoguesser.Screen.Join) },
            )
        }
    }
}

/** One UI 9 top-end floating capsule pill (48dp tall) to switch between Host controls and Player view. */
@Composable
fun HostPlayTogglePill(label: String, @androidx.annotation.DrawableRes iconId: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = OneUi.colors
    Row(
        modifier
            .height(OneUiDimens.TopPillHeight)
            .clip(OneUiShapes.Capsule)
            .background(c.accent)
            .recoilClickable(RecoilKind.Button, OneUiShapes.Capsule, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon(iconId), null, tint = Color.White, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = OneUi.type.button, color = Color.White)
    }
}

// ---------------------------------------------------------------------------------------------- lobby

@Composable
private fun HostLobby(host: HostController, s: HostState, deviceName: String, onBack: () -> Unit) {
    val haze = remember { HazeState() }
    val c = OneUi.colors
    var editingFlavor by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar("Party lobby", onBack, subtitle = s.partyDir?.name)
            val joinCard: @Composable ColumnScope.() -> Unit = {
                Column(Modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface).padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(44.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                            Icon(icon(R.drawable.ic_wifi_tethering), null, tint = Color.White, modifier = Modifier.size(24.dp)) // ONEUI-FALLBACK: wifi_tethering
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (s.advertising) "Open for players" else "Starting…", style = OneUi.type.sectionHeader, color = c.onSurface)
                            Text("Hosting as \"${s.hostName}\"", style = OneUi.type.listSecondary, color = c.onSurfaceVariant)
                        }
                        if (!s.advertising && s.error == null) OneUiSpinner(Modifier.size(20.dp))
                    }
                    // Unified QR: iPhone camera opens Safari on local Wi-Fi; Android in-app scanner reads ?code=.
                    if (s.code.isNotEmpty()) {
                        val qrPayload = s.webUrl ?: com.deang.photoguesser.party.PartyQr.link(s.code)
                        val qr = remember(qrPayload) { com.deang.photoguesser.party.PartyQr.bitmap(qrPayload, 720).asImageBitmap() }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.foundation.Image(qr, "QR code to join party ${s.code}",
                                modifier = Modifier.size(if (isWide()) 220.dp else 168.dp).clip(OneUiShapes.TileSmall))
                            Spacer(Modifier.width(18.dp))
                            Column {
                                Text("Party code", style = OneUi.type.sectionLabel, color = c.onSurfaceVariant)
                                Text(s.code, style = OneUi.type.displayBold.copy(letterSpacing = 6.sp), color = c.onSurface)
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    if (s.webUrl != null) "Scan with any camera: iPhone opens Safari; Android opens the app (or GitHub Releases if not installed)."
                                    else "Scan with the phone camera, or open Photo Guesser → Join a party → Scan QR.",
                                    style = OneUi.type.body, color = c.onSurfaceVariant,
                                )
                                s.webUrl?.let { url ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(url.substringBefore("?"), style = OneUi.type.caption, color = c.accent)
                                    Text("iPhone / browser: $url&web=1", style = OneUi.type.caption, color = c.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    Text("Each phone suggests ${s.maxPhotos} random photos of places from its Samsung Gallery; players can swap any of them before sending.",
                        style = OneUi.type.caption, color = c.onSurfaceVariant)
                    s.error?.let { Text(it, style = OneUi.type.caption, color = c.negative) }
                }
                OneUiSectionLabel("Rules")
                Column(Modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Time per photo", style = OneUi.type.listPrimary, color = c.onSurface)
                    Row { listOf(30, 60, 90, 120).forEach { sec -> OneUiChip(formatSeconds(sec), selected = s.roundSeconds == sec) { host.setRoundSeconds(sec) } } }
                    Spacer(Modifier.height(4.dp))
                    Text("Photos per player", style = OneUi.type.listPrimary, color = c.onSurface)
                    Row { listOf(5, 10, 15, 20).forEach { n -> OneUiChip("$n", selected = s.maxPhotos == n) { host.setMaxPhotos(n) } } }
                    Spacer(Modifier.height(4.dp))
                    Text(if (s.speedBonus) "End game early" else "End round early", style = OneUi.type.listPrimary, color = c.onSurface)
                    Text(
                        if (s.speedBonus) "When this share of players has finished all photos, the game ends for everyone."
                        else "When this share of players has guessed, the round ends for everyone.",
                        style = OneUi.type.listSecondary, color = c.onSurfaceVariant,
                    )
                    Row { listOf(0 to "Off", 50 to "50%", 66 to "66%", 75 to "75%").forEach { (p, l) -> OneUiChip(l, selected = s.endEarlyPercent == p) { host.setEndEarly(p) } } }
                    Spacer(Modifier.height(4.dp))
                    Spacer(Modifier.height(4.dp))
                    SwitchRow(
                        "Speed bonus",
                        if (s.speedBonus) "Up to +1,000 for fast, close guesses. Everyone plays at their own pace: the next photo comes right after each guess."
                        else "Only distance counts. Everyone sees the same photo together; the host can reveal early.",
                        s.speedBonus, host::setSpeedBonus,
                    )
                    if (s.speedBonus) SwitchRow(
                        "Different order per player",
                        if (s.randomOrder) "Everyone gets the photos in their own random order." else "Everyone gets the photos in the same order.",
                        s.randomOrder, host::setRandomOrder,
                    )
                    SwitchRow(
                        "Photo owner can guess",
                        "The person who took the photo plays that round too.",
                        s.ownerCanGuess, host::setOwnerCanGuess,
                    )
                    SwitchRow(
                        "Roasts & quotes",
                        "${s.flavor.roasts.size} roasts · ${s.flavor.quotes.size} quotes",
                        s.flavor.enabled, host::setFlavorEnabled,
                    )
                    TonalButton("Edit roasts & quotes", Modifier.fillMaxWidth(), leading = R.drawable.ic_edit) { editingFlavor = true } // ONEUI-FALLBACK: edit
                }
                if (editingFlavor) FlavorEditorDialog(
                    config = s.flavor,
                    onEnabled = host::setFlavorEnabled,
                    onAddRoast = host::addRoast, onAddQuote = host::addQuote,
                    onRemoveRoast = host::removeRoast, onRemoveQuote = host::removeQuote,
                    onReset = host::resetFlavor,
                    onDismiss = { editingFlavor = false },
                )
                Text("Received photos stay on this tablet only during the party and are deleted automatically when it ends.",
                    style = OneUi.type.caption, color = c.onSurfaceTertiary, modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp))
            }
            val playersCard: @Composable ColumnScope.() -> Unit = {
                OneUiSectionLabel("Players · ${s.players.count { it.connected }} connected")
                PlayersCard(
                    s.players.map { p -> Triple(p.name, "${s.photosOf(p.name)} photos" + if (!p.connected) " · away" else "", p.ready) },
                    avatarOf = s::avatarOf,
                    trailing = { name -> IconAction(R.drawable.ic_close, "Remove $name", tint = c.onSurfaceVariant) { host.removePlayer(name) } }, // ONEUI-FALLBACK: close
                )
                OneUiSectionLabel("Photos · ${s.photos.size}" + if (s.receiving > 0) " · receiving ${s.receiving}…" else "")
                if (s.photos.isEmpty()) {
                    InfoCard("No photos yet", "They appear here (blurred, no peeking) as players send them.", iconId = R.drawable.ic_photo_library) // ONEUI-FALLBACK: photo_library
                } else {
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        Modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface).padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        s.photos.forEach { p ->
                            Box(Modifier.size(72.dp).clip(OneUiShapes.Thumb)) {
                                AsyncImage(p.file, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(14.dp))
                                Box(Modifier.align(Alignment.BottomEnd).padding(4.dp)) { Avatar(p.owner, 22.dp, photo = s.avatarOf(p.owner)) }
                            }
                        }
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (isWide()) {
                    Row(Modifier.fillMaxSize().hazeSource(haze).padding(horizontal = OneUiDimens.PageMargin), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(0.45f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 120.dp), content = joinCard)
                        Column(Modifier.weight(0.55f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = 120.dp), content = playersCard)
                    }
                } else {
                    Column(Modifier.fillMaxSize().hazeSource(haze).verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).padding(bottom = 140.dp)) {
                        joinCard(); playersCard()
                    }
                }
                FloatingActionPanelHost(haze) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val hint = when {
                            s.players.none { it.connected } -> "Waiting for phones to join"
                            s.photos.isEmpty() -> "Waiting for photos"
                            s.receiving > 0 -> "Receiving photos…"
                            else -> "${s.photos.size} photos · about ${formatSeconds(s.photos.size * s.roundSeconds)} of play"
                        }
                        Text(hint, style = OneUi.type.caption, color = c.onSurfaceVariant)
                        PrimaryButton("Start game", Modifier.fillMaxWidth(), leading = R.drawable.ic_play_arrow, enabled = s.canStart, onClick = host::startGame) // ONEUI-FALLBACK: play_arrow
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.FloatingActionPanelHost(haze: HazeState, content: @Composable () -> Unit) {
    Box(
        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = OneUiDimens.BottomNavOffset, start = 16.dp, end = 16.dp)
            .widthIn(max = 520.dp).fillMaxWidth().oneUiGlass(haze, OneUiShapes.Card).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

// ---------------------------------------------------------------------------------------------- round

@Composable
private fun HostGuessing(host: HostController, s: HostState) {
    val photo = s.current ?: return
    val c = OneUi.colors
    val guessers = s.players.filter { it.connected && (s.ownerCanGuess || it.name != photo.owner) }
    val side: @Composable ColumnScope.() -> Unit = {
        Text("Photo ${s.round} of ${s.total}", style = OneUi.type.sectionLabel, color = c.onSurfaceVariant)
        Text("Where was this taken?", style = OneUi.type.hero, color = c.onSurface)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(photo.owner, 28.dp, photo = s.avatarOf(photo.owner)); Spacer(Modifier.width(8.dp))
            Text("Photo by ${photo.owner}", style = OneUi.type.listPrimary, color = c.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        Text(formatSeconds(s.secondsLeft), style = OneUi.type.displayLight.copy(fontSize = 88.sp, lineHeight = 92.sp),
            color = if (s.secondsLeft <= 10) c.negative else c.onSurface)
        s.flavor.quote(s.round * 13)?.let { FlavorLine(it, roast = false) }
        Spacer(Modifier.height(8.dp))
        val needed = if (s.endEarlyPercent > 0 && guessers.size >= 2) " · round ends at ${s.endEarlyPercent}%" else ""
        OneUiSectionLabel("${s.guesses.size} of ${guessers.size} guessed$needed")
        OneUiCardGroup {
            guessers.forEachIndexed { i, p ->
                val done = p.name in s.guesses
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.name, 32.dp, dimmed = !done, photo = s.avatarOf(p.name)); Spacer(Modifier.width(12.dp))
                    Text(p.name, style = OneUi.type.listPrimary, color = c.onSurface, modifier = Modifier.weight(1f))
                    if (done) Icon(icon(R.drawable.ic_check_circle), "Guessed", tint = c.positive, modifier = Modifier.size(22.dp)) // ONEUI-FALLBACK: check_circle
                    else Text("thinking…", style = OneUi.type.caption, color = c.onSurfaceTertiary)
                }
                if (i < guessers.lastIndex) androidx.compose.material3.HorizontalDivider(Modifier.padding(start = 60.dp, end = 16.dp), thickness = 0.5.dp, color = c.divider)
            }
        }
        Spacer(Modifier.height(16.dp))
        // Skipping ahead would make speed points unfair, so it's only offered without the speed bonus.
        if (!s.speedBonus) TonalButton("Reveal now", Modifier.fillMaxWidth(), onClick = host::revealNow)
    }
    AdaptivePage {
        if (isWide()) {
            Row(Modifier.fillMaxSize().padding(OneUiDimens.PageMargin).padding(top = 24.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                PhotoPane(photo.file, Modifier.weight(0.64f).fillMaxHeight().padding(top = 8.dp))
                Column(Modifier.weight(0.36f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 24.dp, end = 8.dp), content = side)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).padding(top = 48.dp, bottom = 24.dp)) {
                PhotoPane(photo.file, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                Spacer(Modifier.height(16.dp))
                side()
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- reveal

@Composable
private fun HostReveal(host: HostController, s: HostState) {
    val r = s.reveal ?: return
    val photo = s.current
    val c = OneUi.colors
    val pins = r.results.mapNotNull { res -> if (res.lat != null && res.lng != null) MapPin(GeoPoint(res.lat, res.lng), res.name, playerColor(res.name), photo = s.avatarOf(res.name)) else null } +
        MapPin(r.actual, "", ActualColor, big = true)
    val lines = r.results.mapNotNull { res -> if (res.lat != null && res.lng != null) MapLine(GeoPoint(res.lat, res.lng), r.actual, playerColor(res.name)) else null }
    val last = r.round >= r.total
    val side: @Composable ColumnScope.() -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (photo != null) PhotoPane(photo.file, Modifier.size(96.dp))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("Photo ${r.round} of ${r.total}", style = OneUi.type.sectionLabel, color = c.onSurfaceVariant)
                Text("${r.owner}'s photo", style = OneUi.type.toolbarTitle, color = c.onSurface)
            }
        }
        OneUiSectionLabel("This round")
        OneUiCardGroup {
            if (r.results.isEmpty()) Text("Nobody guessed", style = OneUi.type.body, color = c.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            r.results.forEachIndexed { i, res ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(res.name, 32.dp, photo = s.avatarOf(res.name)); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(res.name, style = OneUi.type.listPrimary, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            res.km?.let { Geo.formatKm(it) + " away · " + (res.seconds?.let { s -> "${s}s" } ?: "") } ?: "No guess",
                            style = OneUi.type.listSecondary, color = c.onSurfaceVariant,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("+${formatPoints(res.points)}", style = OneUi.type.button, color = if (i == 0 && res.points > 0) c.positive else c.onSurface)
                        if (res.speedPoints > 0) Text("incl. +${formatPoints(res.speedPoints)} speed", style = OneUi.type.caption, color = c.onSurfaceTertiary)
                    }
                }
            }
        }
        // Roast whoever did worst this round (host's lines; off when roasts & quotes are disabled).
        r.roast?.let {
            Spacer(Modifier.height(10.dp))
            FlavorLine(it, roast = true)
        }
        OneUiSectionLabel("Scoreboard")
        StandingsList(r.standings, avatarOf = s::avatarOf)
        Spacer(Modifier.height(16.dp))
        PrimaryButton(if (last) "Final scores" else "Next photo", Modifier.fillMaxWidth(), leading = if (last) R.drawable.ic_emoji_events else R.drawable.ic_play_arrow) { // ONEUI-FALLBACK: emoji_events / play_arrow
            if (last) host.finish() else host.nextRound()
        }
    }
    AdaptivePage {
        if (isWide()) {
            Row(Modifier.fillMaxSize().padding(OneUiDimens.PageMargin).padding(top = 24.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Box(Modifier.weight(0.64f).fillMaxHeight().padding(top = 8.dp).clip(OneUiShapes.Card)) {
                    GuessMap(Modifier.fillMaxSize(), pins = pins, lines = lines, fitKey = "host-reveal-${r.round}")
                }
                Column(Modifier.weight(0.36f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 16.dp, end = 8.dp, bottom = 16.dp), content = side)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).padding(top = 48.dp, bottom = 24.dp)) {
                Box(Modifier.fillMaxWidth().height(360.dp).clip(OneUiShapes.Card)) {
                    GuessMap(Modifier.fillMaxSize(), pins = pins, lines = lines, fitKey = "host-reveal-${r.round}")
                }
                Spacer(Modifier.height(12.dp))
                side()
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- final

@Composable
private fun HostOver(host: HostController, s: HostState, onBack: () -> Unit) {
    val c = OneUi.colors
    val standings = s.standings
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar("Final scores", onBack, subtitle = "Leaving deletes all received photos")
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(16.dp))
                    // Easter egg: the top scorer is crowned "Il Sindaco".
                    standings.firstOrNull()?.takeIf { it.score > 0 }?.let { w ->
                        SindacoBanner(w.name, w.score, photo = s.avatarOf(w.name), avatarSize = 120.dp)
                    } ?: Icon(icon(R.drawable.ic_emoji_events), null, tint = c.warning, modifier = Modifier.size(72.dp)) // ONEUI-FALLBACK: emoji_events
                    s.finalRoast?.let {
                        Spacer(Modifier.height(12.dp))
                        FlavorLine(it, roast = true)
                    }
                    Spacer(Modifier.height(24.dp))
                    StandingsList(standings, avatarOf = s::avatarOf)
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TonalButton("Back to lobby", Modifier.weight(1f), onClick = host::backToLobby)
                        PrimaryButton("Play again", Modifier.weight(1f), leading = R.drawable.ic_refresh, onClick = host::startGame) // ONEUI-FALLBACK: refresh
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------- self-paced

/**
 * Self-paced game on the tablet: live progress on the left, and on the right a carousel of the photos
 * everyone has already guessed, each with all the pins on the map.
 */
@Composable
private fun HostLive(host: HostController, s: HostState) {
    val c = OneUi.colors
    val live = s.live
    val completed = live.completed
    var index by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    // Jump to each newly finished photo, then rotate every 9 s.
    LaunchedEffect(completed.size) { if (completed.isNotEmpty()) index = completed.lastIndex }
    LaunchedEffect(completed.size, index) {
        kotlinx.coroutines.delay(9000)
        if (completed.isNotEmpty()) index = (index + 1) % completed.size
    }
    val shown = completed.getOrNull(index.coerceIn(0, (completed.size - 1).coerceAtLeast(0)))

    val side: @Composable ColumnScope.() -> Unit = {
        Text("Everyone at their own pace", style = OneUi.type.sectionLabel, color = c.onSurfaceVariant)
        Text("Live", style = OneUi.type.hero, color = c.onSurface)
        val done = live.progress.count { it.finished }
        val endNote = if (s.endEarlyPercent > 0) " · ends at ${s.endEarlyPercent}%" else ""
        OneUiSectionLabel("$done of ${live.progress.size} finished$endNote")
        OneUiCardGroup {
            live.progress.forEachIndexed { i, p ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${i + 1}", style = OneUi.type.button, color = if (i == 0) c.warning else c.onSurfaceVariant, modifier = Modifier.width(22.dp))
                    Avatar(p.name, 36.dp, photo = s.avatarOf(p.name))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = OneUi.type.listPrimary, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        // Progress bar (One UI usage bar: 6dp capsule).
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(c.surfaceContainer)) {
                            Box(Modifier.fillMaxWidth(if (p.total == 0) 0f else p.done.toFloat() / p.total).height(6.dp).clip(CircleShape)
                                .background(if (p.finished) c.positive else c.accent))
                        }
                        Text("${p.done}/${p.total}", style = OneUi.type.caption, color = c.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(formatPoints(p.score), style = OneUi.type.button, color = c.onSurface)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        TonalButton("End game now", Modifier.fillMaxWidth(), leading = R.drawable.ic_emoji_events, onClick = host::finish) // ONEUI-FALLBACK: emoji_events
    }

    val carousel: @Composable (Modifier) -> Unit = { m ->
        Box(m.clip(OneUiShapes.Card)) {
            if (shown == null) {
                FlightMap(Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.BottomCenter).padding(16.dp).clip(OneUiShapes.Card).background(c.surface.copy(alpha = 0.92f)).padding(16.dp)) {
                    Text("Photos appear here once everyone has guessed them.", style = OneUi.type.body, color = c.onSurface)
                }
            } else {
                val r = shown.results
                val pins = r.mapNotNull { res -> if (res.lat != null && res.lng != null) MapPin(GeoPoint(res.lat, res.lng), res.name, playerColor(res.name), photo = s.avatarOf(res.name)) else null } +
                    MapPin(shown.photo.location, "", ActualColor, big = true)
                val lines = r.mapNotNull { res -> if (res.lat != null && res.lng != null) MapLine(GeoPoint(res.lat, res.lng), shown.photo.location, playerColor(res.name)) else null }
                GuessMap(Modifier.fillMaxSize(), pins = pins, lines = lines, fitKey = "live-${shown.photo.id}")
                // Photo + who took it, top-left.
                Column(Modifier.align(Alignment.TopStart).padding(12.dp).width(240.dp).clip(OneUiShapes.Card).background(c.surface.copy(alpha = 0.94f))) {
                    PhotoPane(shown.photo.file, Modifier.fillMaxWidth().aspectRatio(4f / 3f))
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(shown.photo.owner, 24.dp, photo = s.avatarOf(shown.photo.owner)); Spacer(Modifier.width(8.dp))
                        Text("${shown.photo.owner}'s photo", style = OneUi.type.chip, color = c.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // Results of this photo, bottom.
                Column(
                    Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 560.dp).fillMaxWidth()
                        .clip(OneUiShapes.Card).background(c.surface.copy(alpha = 0.94f)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Photo ${index + 1} of ${completed.size} finished", style = OneUi.type.sectionLabel, color = c.onSurfaceVariant)
                    r.take(4).forEach { res ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar(res.name, 26.dp, photo = s.avatarOf(res.name)); Spacer(Modifier.width(8.dp))
                            Text(res.name, style = OneUi.type.listPrimary, color = c.onSurface, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(res.km?.let { Geo.formatKm(it) } ?: "no guess", style = OneUi.type.caption, color = c.onSurfaceVariant)
                            Spacer(Modifier.width(10.dp))
                            Text("+${formatPoints(res.points)}", style = OneUi.type.button, color = c.onSurface)
                        }
                    }
                    if (r.size >= 2) s.flavor.roastFor(r.last().name, shown.photo.id.hashCode())?.let { FlavorLine(it, roast = true) }
                }
            }
        }
    }

    AdaptivePage {
        if (isWide()) {
            Row(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(OneUiDimens.PageMargin), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(0.34f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 16.dp, start = 8.dp), content = side)
                carousel(Modifier.weight(0.66f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = OneUiDimens.PageMargin).padding(top = 16.dp, bottom = 24.dp)) {
                carousel(Modifier.fillMaxWidth().height(420.dp))
                Spacer(Modifier.height(16.dp))
                side()
            }
        }
    }
}