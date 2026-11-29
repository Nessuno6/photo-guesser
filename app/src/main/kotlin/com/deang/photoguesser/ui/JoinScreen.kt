package com.deang.photoguesser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.model.GeoPoint
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiCardGroup
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiListRow
import com.deang.photoguesser.oneui.OneUiSectionLabel
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.party.PlayerPhase
import com.deang.photoguesser.party.PlayerState

@Composable
fun JoinScreen(vm: AppViewModel) {
    val s by vm.player.state.collectAsState()
    val hostAndPlay by vm.hostAndPlay.collectAsState()
    val back = { vm.back(); Unit }
    if (s.requestedName.isEmpty()) { NameStep(vm, back); return }
    Box(Modifier.fillMaxSize()) {
        when (s.phase) {
            PlayerPhase.Searching, PlayerPhase.Connecting -> FindHostStep(vm, s, back)
            PlayerPhase.Picking -> PickPhotosScreen(
                vm, s.hostName.ifBlank { "the tablet" }, s.maxPhotos,
                alreadySent = s.lobby?.players?.firstOrNull { it.name == s.myName }?.photos ?: 0,
                onBack = back,
            )
            PlayerPhase.Sending -> CenteredMessage("Sending photos to ${s.hostName}…  ${s.sent}/${s.toSend}", loading = true, onBack = back)
            PlayerPhase.Waiting -> LobbyStep(vm, s, back)
            PlayerPhase.Guessing, PlayerPhase.Reveal -> PlayerRound(vm, s, back)
            PlayerPhase.Done -> DoneStep(s, back)
            PlayerPhase.Over -> PlayerOver(s, vm.profile.collectAsState().value.second, back)
            PlayerPhase.Disconnected -> CenteredMessage("Lost the connection to ${s.hostName}.", onBack = back) {
                PrimaryButton("Search again", leading = R.drawable.ic_refresh) { vm.joinParty(s.requestedName) } // ONEUI-FALLBACK: refresh
            }
        }
        if (hostAndPlay) {
            HostPlayTogglePill(
                label = "Host",
                iconId = R.drawable.ic_wifi_tethering, // ONEUI-FALLBACK: wifi_tethering
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = OneUiDimens.TopPillTopOffset, end = OneUiDimens.TopPillEndMargin),
                onClick = { vm.go(com.deang.photoguesser.Screen.Host) },
            )
        }
    }
}

@Composable
private fun NameStep(vm: AppViewModel, onBack: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(vm.playerName) }
    val gate = rememberNearbyGate()
    val code by vm.joinCode.collectAsState()
    val go = { if (name.isNotBlank()) gate { vm.joinParty(name) } }
    // Scanning a party QR picks the tablet and joins right away.
    val scan = rememberQrScanner { c -> vm.openJoin(c); go() }
    AdaptivePage {
        Column(Modifier.fillMaxSize().imePadding()) {
            SubpageToolbar("Join a party", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                    Spacer(Modifier.height(32.dp))
                    Text("Who's playing?", style = OneUi.type.hero, color = OneUi.colors.onSurface, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(8.dp))
                    Text("Your name and selfie show up on the tablet's scoreboard.", style = OneUi.type.body, color = OneUi.colors.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                    ProfileEditor(vm, name, { name = it }, onDone = go)
                    Spacer(Modifier.height(16.dp))
                    if (code != null) {
                        PrimaryButton("Join party $code", Modifier.fillMaxWidth(), leading = R.drawable.ic_wifi_tethering, enabled = name.isNotBlank(), onClick = go) // ONEUI-FALLBACK: wifi_tethering
                    } else {
                        PrimaryButton("Scan the party QR", Modifier.fillMaxWidth(), leading = R.drawable.ic_qr_code_scanner, enabled = name.isNotBlank(), onClick = scan) // ONEUI-FALLBACK: qr_code_scanner
                        Spacer(Modifier.height(10.dp))
                        TonalButton("Find nearby tablets", Modifier.fillMaxWidth(), leading = R.drawable.ic_wifi_tethering, enabled = name.isNotBlank(), onClick = go) // ONEUI-FALLBACK: wifi_tethering
                    }
                }
            }
        }
    }
}

@Composable
private fun FindHostStep(vm: AppViewModel, s: PlayerState, onBack: () -> Unit) {
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            val scan = rememberQrScanner { c -> vm.player.useCode(c) }
            SubpageToolbar("Join a party", onBack, subtitle = if (s.targetCode != null) "Looking for party ${s.targetCode} · playing as ${s.requestedName}" else "Playing as ${s.requestedName}") {
                IconAction(R.drawable.ic_qr_code_scanner, "Scan party QR", onClick = scan) // ONEUI-FALLBACK: qr_code_scanner
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OneUiSectionLabel("Nearby tablets")
                        Spacer(Modifier.weight(1f))
                        OneUiSpinner(Modifier.size(16.dp))
                        Spacer(Modifier.width(14.dp))
                    }
                    if (s.hosts.isEmpty()) {
                        InfoCard(
                            "Looking for a party…",
                            "On the tablet, open Photo Guesser and tap \"Host a party\". Keep both devices close with Bluetooth and Wi-Fi on.",
                            iconId = R.drawable.ic_tablet, // One UI icon: list_ic_tablet
                        )
                    } else {
                        OneUiCardGroup {
                            s.hosts.forEachIndexed { i, h ->
                                OneUiListRow(
                                    title = h.name,
                                    summary = if (s.phase == PlayerPhase.Connecting && s.hostId == h.id) "Connecting…" else "Tap to join",
                                    leadingIcon = painterResource(R.drawable.ic_tablet), // One UI icon: list_ic_tablet
                                    leadingCircleColor = OneUi.colors.accent,
                                    showDivider = i < s.hosts.lastIndex,
                                    onClick = { if (s.phase != PlayerPhase.Connecting) vm.player.join(h) },
                                )
                            }
                        }
                    }
                    s.error?.let { Text(it, style = OneUi.type.caption, color = OneUi.colors.negative, modifier = Modifier.padding(14.dp)) }
                }
            }
        }
    }
}

@Composable
private fun LobbyStep(vm: AppViewModel, s: PlayerState, onBack: () -> Unit) {
    val lobby = s.lobby
    val mine = lobby?.players?.firstOrNull { it.name == s.myName }?.photos ?: s.sent
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar(s.hostName, onBack, subtitle = "You're in as ${s.myName}")
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Spacer(Modifier.height(8.dp))
                    ProfileRow(vm, subtitle = "Tap to change your name or selfie")
                    Spacer(Modifier.height(10.dp))
                    InfoCard(
                        "$mine photo${if (mine == 1) "" else "s"} sent",
                        "Waiting for the host to start the game. Look at the tablet!",
                        iconId = R.drawable.ic_check_circle, // ONEUI-FALLBACK: check_circle
                    ) {
                        if (mine < s.maxPhotos) TonalButton("Add more photos", leading = R.drawable.ic_add, onClick = vm.player::pickMore) // ONEUI-FALLBACK: add
                    }
                    if (lobby != null) {
                        OneUiSectionLabel("Players · ${lobby.totalPhotos} photos")
                        PlayersCard(lobby.players.map { Triple(it.name, "${it.photos} photos" + if (!it.connected) " · away" else "", it.ready) }, me = s.myName, avatarOf = { s.avatars[it] })
                    }
                }
            }
        }
    }
}

@Composable
fun PlayersCard(
    rows: List<Triple<String, String, Boolean>>,
    me: String? = null,
    avatarOf: (String) -> Any? = { null },
    trailing: (@Composable (String) -> Unit)? = null,
) {
    OneUiCardGroup {
        if (rows.isEmpty()) {
            Text("No one yet", style = OneUi.type.body, color = OneUi.colors.onSurfaceVariant, modifier = Modifier.padding(16.dp))
        }
        rows.forEachIndexed { i, (name, summary, ready) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(name, photo = avatarOf(name))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(name + if (name == me) " (you)" else "", style = OneUi.type.listPrimary, color = OneUi.colors.onSurface)
                    Text(summary, style = OneUi.type.listSecondary, color = OneUi.colors.onSurfaceVariant)
                }
                if (ready) Icon(icon(R.drawable.ic_check_circle), "Ready", tint = OneUi.colors.positive, modifier = Modifier.size(22.dp)) // ONEUI-FALLBACK: check_circle
                trailing?.invoke(name)
            }
            if (i < rows.lastIndex) HorizontalDivider(Modifier.padding(start = 66.dp, end = 16.dp), thickness = 0.5.dp, color = OneUi.colors.divider)
        }
    }
}

@Composable
private fun PlayerRound(vm: AppViewModel, s: PlayerState, onBack: () -> Unit) {
    val myAvatar = vm.profile.collectAsState().value.second
    val r = s.round ?: return
    val reveal = s.reveal?.takeIf { it.round == r.round }
    val c = OneUi.colors
    val pins = buildList {
        if (reveal != null) {
            reveal.results.forEach { res -> if (res.lat != null && res.lng != null) add(MapPin(GeoPoint(res.lat, res.lng), res.name, playerColor(res.name), big = res.name == s.myName, photo = if (res.name == s.myName) myAvatar ?: s.avatars[res.name] else s.avatars[res.name])) }
            add(MapPin(reveal.actual, "", ActualColor, big = true))
        } else s.myGuess?.let { add(MapPin(it, s.myName, playerColor(s.myName), big = true, photo = myAvatar)) }
    }
    val lines = reveal?.results?.mapNotNull { res ->
        if (res.lat != null && res.lng != null) MapLine(GeoPoint(res.lat, res.lng), reveal.actual, playerColor(res.name)) else null
    }.orEmpty()

    GameLayout(
        photo = s.roundPhoto,
        onBack = onBack,
        status = { haze -> RoundStatus(haze, r.round, r.total, if (reveal == null) s.secondsLeft else null) },
        photoOverlay = {
            Box(Modifier.align(Alignment.BottomStart).padding(10.dp).clip(OneUiShapes.Thumb).background(Color(0x99000000)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                Text(if (s.isMyPhoto) "Your photo" else "Photo by ${r.owner}", style = OneUi.type.caption, color = Color.White)
            }
        },
        map = { m ->
            GuessMap(
                m, pins = pins, lines = lines,
                onTap = if (reveal == null && !s.submitted && !s.watchOnly) vm.player::setGuess else null,
                fitKey = reveal?.let { "reveal-${it.round}" },
            )
        },
        bottom = { haze ->
            FloatingActionPanel(haze) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        reveal != null -> {
                            val mine = reveal.results.firstOrNull { it.name == s.myName }
                            if (mine != null) ResultSummary(mine.km, mine.points, "Round ${reveal.round}",
                                breakdown = if (mine.km != null) "${formatPoints(mine.distPoints)} for distance + ${formatPoints(mine.speedPoints)} for speed" else null)
                            else Text("Everyone guessed your photo!", style = OneUi.type.body, color = c.onSurface)
                            val rank = reveal.standings.indexOfFirst { it.name == s.myName } + 1
                            if (rank > 0) Text("You're #$rank · ${formatPoints(reveal.standings[rank - 1].score)} pts", style = OneUi.type.caption, color = c.onSurfaceVariant)
                            // Host's lines: the round's worst guess gets roasted; the bottom half gets a quote.
                            val n = reveal.standings.size
                            if (reveal.roast != null && reveal.roastTarget == s.myName) FlavorLine(reveal.roast, roast = true)
                            else if (reveal.quote != null && n >= 2 && rank > n / 2) FlavorLine(reveal.quote, roast = false)
                            Text("Next photo when the host is ready", style = OneUi.type.caption, color = c.onSurfaceTertiary)
                        }
                        s.watchOnly -> {
                            Text("This is your photo", style = OneUi.type.sectionHeader, color = c.onSurface)
                            Text("Watch the others guess. ${s.guessed.size} guessed so far.", style = OneUi.type.caption, color = c.onSurfaceVariant)
                        }
                        s.submitted && r.selfPaced -> {
                            Text("Guess sent", style = OneUi.type.sectionHeader, color = c.onSurface)
                            Text("Next photo coming…", style = OneUi.type.caption, color = c.onSurfaceVariant)
                        }
                        s.submitted -> {
                            Text("Guess sent", style = OneUi.type.sectionHeader, color = c.onSurface)
                            Text("${s.guessed.size} guessed · waiting for the others", style = OneUi.type.caption, color = c.onSurfaceVariant)
                        }
                        else -> {
                            // Self-paced: how the previous photo went, without stopping the game.
                            s.lastResult?.takeIf { r.selfPaced && it.round == r.round - 1 }?.let { last ->
                                val res = last.result
                                Text(
                                    "Previous photo: " + (res.km?.let { com.deang.photoguesser.model.Geo.formatKm(it) + " away · +" + formatPoints(res.points) } ?: "no guess · +0") + " · total " + formatPoints(last.score),
                                    style = OneUi.type.caption, color = if (res.points > 0) c.positive else c.negative,
                                )
                            }
                            if (s.isMyPhoto) Text("Your own photo — you should know this one!", style = OneUi.type.caption, color = c.onSurfaceVariant)
                            if (s.myGuess == null) Text("Tap the map where it was taken", style = OneUi.type.body, color = c.onSurfaceVariant)
                            PrimaryButton("Guess", Modifier.fillMaxWidth(), leading = R.drawable.ic_location_on, enabled = s.myGuess != null, onClick = vm.player::submitGuess) // ONEUI-FALLBACK: location_on
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun PlayerOver(s: PlayerState, myAvatar: Any?, onBack: () -> Unit) {
    val rank = s.standings.indexOfFirst { it.name == s.myName } + 1
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar("Final scores", onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(16.dp))
                    val winner = s.standings.firstOrNull()
                    if (winner != null && winner.score > 0) SindacoBanner(winner.name, winner.score, photo = if (winner.name == s.myName) myAvatar ?: s.avatars[winner.name] else s.avatars[winner.name])
                    Spacer(Modifier.height(16.dp))
                    Text(if (rank == 1) "You're the Sindaco!" else if (rank > 0) "You finished #$rank" else "Game over", style = OneUi.type.hero, color = OneUi.colors.onSurface)
                    val over = s.over
                    if (over?.roast != null && over.roastTarget == s.myName) { Spacer(Modifier.height(10.dp)); FlavorLine(over.roast, roast = true) }
                    else if (over?.quote != null && rank > 1) { Spacer(Modifier.height(10.dp)); FlavorLine(over.quote, roast = false) }
                    Spacer(Modifier.height(16.dp))
                    StandingsList(s.standings, me = s.myName, avatarOf = { s.avatars[it] })
                    Spacer(Modifier.height(16.dp))
                    Text("Stay here: if the host starts another game you'll join automatically.", style = OneUi.type.caption, color = OneUi.colors.onSurfaceVariant, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

/** Self-paced: you've guessed all your photos; wait for the others (or the end-early rule). */
@Composable
private fun DoneStep(s: PlayerState, onBack: () -> Unit) {
    val progress = s.progress
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar(s.hostName, onBack, subtitle = "You're in as ${s.myName}")
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max = 640.dp).fillMaxWidth()) {
                    Spacer(Modifier.height(16.dp))
                    InfoCard(
                        "All done! ${formatPoints(s.lastResult?.score ?: 0)} points",
                        "Waiting for the others to finish. The scoreboard is on the tablet." +
                            (if ((progress?.endsAtPercent ?: 0) > 0) " The game ends when ${progress!!.endsAtPercent}% of players are done." else ""),
                        iconId = R.drawable.ic_check_circle, // ONEUI-FALLBACK: check_circle
                    )
                    if (progress != null) {
                        OneUiSectionLabel("Progress")
                        PlayersCard(
                            progress.players.map { Triple(it.name, "${it.done}/${it.total} photos · ${formatPoints(it.score)} pts", it.finished) },
                            me = s.myName, avatarOf = { s.avatars[it] },
                        )
                    }
                }
            }
        }
    }
}