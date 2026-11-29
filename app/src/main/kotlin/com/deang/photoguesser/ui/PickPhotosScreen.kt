package com.deang.photoguesser.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.model.SelectedPhoto
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiDimens
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.oneUiGlass
import com.deang.photoguesser.oneui.recoilClickable
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import java.text.DateFormat
import java.util.Date

/**
 * The phone proposes [maxPhotos] photos picked at random (with care) from Samsung Gallery: places only,
 * spread over different areas. Only this player sees the list; any photo can be rerolled before sending,
 * and a rerolled photo is never proposed again.
 */
@Composable
fun PickPhotosScreen(vm: AppViewModel, hostName: String, maxPhotos: Int, alreadySent: Int, onBack: () -> Unit) {
    val selection by vm.selection.collectAsState()
    val status by vm.proposal.collectAsState()
    val gallery by vm.gallery.collectAsState()
    val mediaGate = rememberMediaGate()
    val haze = remember { HazeState() }
    var preview by remember { mutableStateOf<SelectedPhoto?>(null) }
    val count = (maxPhotos - alreadySent).coerceAtLeast(0)
    val pool by vm.pool.collectAsState()
    // Changing the pool empties the list: propose again from the new pool.
    LaunchedEffect(pool) { mediaGate { vm.propose(count) } }

    LaunchedEffect(count) { mediaGate { vm.propose(count) } }

    AdaptivePage {
        Column(Modifier.fillMaxSize()) {
            SubpageToolbar(
                title = "Your photos",
                subtitle = "$count for $hostName · only you can see this list",
                onBack = onBack,
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(if (isWide()) 200.dp else 160.dp),
                    modifier = Modifier.fillMaxSize().hazeSource(haze),
                    contentPadding = PaddingValues(start = OneUiDimens.PageMargin, end = OneUiDimens.PageMargin, bottom = 160.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) { PhotoPoolRow(vm, Modifier.padding(bottom = 10.dp)) }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            (when (pool.size) {
                                0 -> "Picked at random from your Samsung Gallery: photos of places, from different trips. "
                                1 -> "Picked at random from the album \"${pool[0].name}\", spread over different places. "
                                else -> "Picked at random from ${pool.size} selected albums, spread over different places. "
                            }) +
                                "Don't want to share one? Tap ↻ to swap it (↶ undoes a swap).",
                            style = OneUi.type.body, color = OneUi.colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 10.dp),
                        )
                    }
                    items(selection, key = { it.photo.key }) { sel ->
                        ProposalTile(sel, rerolling = sel.photo.key in status.rerolling, onOpen = { preview = sel }) { vm.reroll(sel.photo.key) }
                    }
                    if (status.working) {
                        items(count - selection.size) { ProposalPlaceholder() }
                    }
                    if (!status.working && status.shortBy > 0) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            InfoCard(
                                "Not enough photos of places",
                                "Found ${selection.size} of $count. Turn on Location tags in Samsung Camera settings so new photos can be used.",
                                iconId = R.drawable.ic_location_on, // ONEUI-FALLBACK: location_on
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }

                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = OneUiDimens.PageMargin, vertical = 8.dp)
                        .widthIn(max = 640.dp).fillMaxWidth().oneUiGlass(haze, OneUiShapes.Card).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (status.working) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OneUiSpinner(Modifier.size(18.dp))
                            Text(
                                if (gallery.loading) "  Reading your gallery… ${gallery.photos.size}" else "  Choosing photos of places…",
                                style = OneUi.type.caption, color = OneUi.colors.onSurfaceVariant,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        // Undo the last swap (one step per tap).
                        Box(
                            Modifier.size(48.dp).clip(CircleShape).background(OneUi.colors.surfaceContainer)
                                .recoilClickable(RecoilKind.Button, CircleShape, enabled = status.canUndo && status.rerolling.isEmpty()) { vm.undoReroll() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icon(R.drawable.ic_undo), "Undo swap", modifier = Modifier.size(22.dp), // ONEUI-FALLBACK: undo
                                tint = OneUi.colors.onSurface.copy(alpha = if (status.canUndo) 1f else 0.3f))
                        }
                        TonalButton("Reroll all", Modifier.weight(1f), leading = R.drawable.ic_refresh, enabled = !status.working) { vm.rerollAll(count) } // ONEUI-FALLBACK: refresh
                        PrimaryButton(
                            "Send ${selection.size}", Modifier.weight(1f), leading = R.drawable.ic_send, // ONEUI-FALLBACK: send
                            enabled = selection.isNotEmpty() && !status.working && status.rerolling.isEmpty(),
                        ) { vm.sendSelection() }
                    }
                }
            }
        }

        // Full-screen preview: check a photo properly before sending it.
        AnimatedVisibility(preview != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
            val p = preview
            if (p != null) Box(Modifier.fillMaxSize().background(Color.Black)) {
                AsyncImage(p.photo.uri, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                Box(Modifier.statusBarsPadding().padding(12.dp).size(48.dp).clip(CircleShape).background(Color(0x99252528)), contentAlignment = Alignment.Center) {
                    IconAction(R.drawable.ic_close, "Close", tint = Color.White) { preview = null } // ONEUI-FALLBACK: close
                }
                Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp)) {
                    PrimaryButton("Swap this photo", leading = R.drawable.ic_refresh) { vm.reroll(p.photo.key); preview = null } // ONEUI-FALLBACK: refresh
                }
            }
        }
    }
    BackHandler(enabled = preview != null) { preview = null }
}

@Composable
private fun ProposalTile(sel: SelectedPhoto, rerolling: Boolean, onOpen: () -> Unit, onReroll: () -> Unit) {
    val c = OneUi.colors
    Box(Modifier.aspectRatio(0.8f).clip(OneUiShapes.Thumb).background(c.surfaceContainer)) {
        AsyncImage(sel.photo.uri, null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().recoilClickable(RecoilKind.Card, OneUiShapes.Thumb, onClick = onOpen))
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0x66000000)).padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(sel.photo.takenAt)), style = OneUi.type.caption, color = Color.White)
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(8.dp).size(40.dp).clip(CircleShape).background(Color(0x99252528))
                .recoilClickable(RecoilKind.Button, CircleShape, enabled = !rerolling, onClick = onReroll),
            contentAlignment = Alignment.Center,
        ) {
            if (rerolling) OneUiSpinner(Modifier.size(20.dp), color = Color.White)
            else Icon(icon(R.drawable.ic_refresh), "Swap photo", tint = Color.White, modifier = Modifier.size(22.dp)) // ONEUI-FALLBACK: refresh
        }
        if (rerolling) Box(Modifier.fillMaxSize().background(Color(0x55000000)))
    }
}

@Composable
private fun ProposalPlaceholder() {
    Box(Modifier.aspectRatio(0.8f).clip(OneUiShapes.Thumb).background(OneUi.colors.surfaceContainer), contentAlignment = Alignment.Center) {
        OneUiSpinner(Modifier.size(24.dp))
    }
}
