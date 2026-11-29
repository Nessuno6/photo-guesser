package com.deang.photoguesser.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.model.Geo
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiCardGroup
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiListRow
import java.text.DateFormat
import java.util.Date

@Composable
fun SoloScreen(vm: AppViewModel) {
    val s by vm.solo.collectAsState()
    val back = { vm.back(); Unit }
    when {
        s.loading -> CenteredMessage(
            "Finding photos of places in your gallery…" + if (s.scanned > 0) "\n${s.scanned} photos checked" else "",
            loading = true, onBack = back,
        )
        s.error != null -> CenteredMessage(s.error!!, onBack = back)
        s.finished -> SoloSummary(vm, back)
        else -> {
            val round = s.current ?: return
            val actual = round.photo.location!!
            val revealed = s.revealed
            val guess = round.guess ?: s.pending
            val pins = buildList {
                if (guess != null) add(MapPin(guess, "Y", OneUi.colors.accent))
                if (revealed) add(MapPin(actual, "", ActualColor, big = true))
            }
            GameLayout(
                photo = round.photo.uri,
                onBack = back,
                status = { haze -> RoundStatus(haze, s.index + 1, s.rounds.size, null) },
                map = { m ->
                    GuessMap(
                        modifier = m, pins = pins,
                        lines = if (revealed && guess != null) listOf(MapLine(guess, actual, OneUi.colors.accent)) else emptyList(),
                        onTap = if (revealed) null else vm::soloSetGuess,
                        fitKey = if (revealed) "reveal-${s.index}" else null,
                    )
                },
                bottom = { haze ->
                    FloatingActionPanel(haze) {
                        if (!revealed) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (s.pending == null) Text("Tap the map where this photo was taken", style = OneUi.type.body, color = OneUi.colors.onSurfaceVariant)
                                PrimaryButton("Guess", Modifier.fillMaxWidth(), leading = R.drawable.ic_location_on, enabled = s.pending != null, onClick = vm::soloSubmit) // ONEUI-FALLBACK: location_on
                            }
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                ResultSummary(round.km, round.points ?: 0, DateFormat.getDateInstance(DateFormat.LONG).format(Date(round.photo.takenAt)))
                                PrimaryButton(if (s.index + 1 >= s.rounds.size) "See results" else "Next photo", Modifier.fillMaxWidth(), onClick = vm::soloNext)
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun SoloSummary(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.solo.collectAsState()
    val c = OneUi.colors
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar("Results", onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = OneUiDimens.PageMargin).navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(24.dp))
                Text(formatPoints(s.score), style = OneUi.type.displayBold, color = c.onSurface)
                Text("out of ${formatPoints(s.rounds.size * Geo.MAX_POINTS)}", style = OneUi.type.body, color = c.onSurfaceVariant)
                Spacer(Modifier.height(24.dp))
                Column(Modifier.widthIn(max = 640.dp)) {
                    RoundsList(s.rounds.map { (it.km to (it.points ?: 0)) })
                    Spacer(Modifier.height(24.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TonalButton("Home", Modifier.weight(1f), onClick = onBack)
                        PrimaryButton("Play again", Modifier.weight(1f), leading = R.drawable.ic_refresh, onClick = { vm.startSolo() }) // ONEUI-FALLBACK: refresh
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun RoundsList(rounds: List<Pair<Double?, Int>>) {
    OneUiCardGroup {
        rounds.forEachIndexed { i, (km, pts) ->
            OneUiListRow(
                title = "Photo ${i + 1}",
                summary = km?.let { Geo.formatKm(it) + " away" } ?: "No guess",
                showDivider = i < rounds.lastIndex,
                trailing = { Text("${formatPoints(pts)} pts", style = OneUi.type.button, color = OneUi.colors.onSurface) },
            )
        }
    }
}

@Composable
fun CenteredMessage(text: String, loading: Boolean = false, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null) {
    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar("", onBack)
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.widthIn(max = 480.dp)) {
                    if (loading) OneUiSpinner(Modifier.size(40.dp))
                    Text(text, style = OneUi.type.body, color = OneUi.colors.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    action?.invoke()
                }
            }
        }
    }
}
