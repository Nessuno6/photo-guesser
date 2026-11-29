package com.deang.photoguesser.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.recoilClickable
import com.deang.photoguesser.photos.PhotoRepository

/**
 * Photo pool: pick one album (e.g. the photos an iPhone friend just sent to this phone) and future games
 * pick only from it, with no whole-gallery scan and no indoor/outdoor filter. "Whole gallery" = smart pick.
 */
@Composable
fun PhotoPoolDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    val current by vm.pool.collectAsState()
    var albums by remember { mutableStateOf<List<PhotoRepository.Album>?>(null) }
    LaunchedEffect(Unit) { albums = runCatching { vm.albums() }.getOrDefault(emptyList()) }
    val c = OneUi.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 640.dp).clip(OneUiShapes.Panel).background(c.surface).padding(20.dp)) {
            Text("Photo pool", style = OneUi.type.sectionHeader, color = c.onSurface)
            Spacer(Modifier.height(4.dp))
            Text("Games pick photos only from here. Tip: put a friend's photos (e.g. sent from an iPhone) in one album and choose it.",
                style = OneUi.type.listSecondary, color = c.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            PoolOption("Whole gallery", "Smart pick: photos of places only, from different trips", selected = current == null) {
                vm.setPool(null); onDismiss()
            }
            val list = albums
            if (list == null) Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                OneUiSpinner(Modifier.size(18.dp)); Spacer(Modifier.width(10.dp))
                Text("Reading albums…", style = OneUi.type.body, color = c.onSurfaceVariant)
            } else LazyColumn(Modifier.weight(1f, fill = false)) {
                items(list, key = { it.id }) { a ->
                    PoolOption(a.name, "${a.count} photo${if (a.count == 1) "" else "s"}", selected = current?.bucketId == a.id) {
                        vm.setPool(AppViewModel.PhotoPool(a.id, a.name)); onDismiss()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            TonalButton("Close", Modifier.fillMaxWidth(), onClick = onDismiss)
        }
    }
}

@Composable
private fun PoolOption(title: String, summary: String, selected: Boolean, onClick: () -> Unit) {
    val c = OneUi.colors
    Row(
        Modifier.fillMaxWidth().clip(OneUiShapes.Thumb).recoilClickable(RecoilKind.List, OneUiShapes.Thumb, onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Radio: accent ring + dot when selected.
        Column(
            Modifier.size(22.dp).clip(CircleShape).background(if (selected) c.accent else c.surfaceContainerHigh).padding(if (selected) 6.dp else 2.dp),
        ) { Spacer(Modifier.fillMaxWidth().height(if (selected) 10.dp else 18.dp).clip(CircleShape).background(if (selected) Color.White else c.surface)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = OneUi.type.listPrimary, color = c.onSurface)
            Text(summary, style = OneUi.type.listSecondary, color = c.onSurfaceVariant)
        }
    }
}

/** Home / proposals row showing the current pool; opens [PhotoPoolDialog]. */
@Composable
fun PhotoPoolRow(vm: AppViewModel, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val pool by vm.pool.collectAsState()
    val c = OneUi.colors
    val gate = rememberMediaGate()
    Row(
        modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface)
            .recoilClickable(RecoilKind.Card, OneUiShapes.Card) { gate { open = true } }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.size(48.dp).clip(CircleShape).background(c.warning), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon(R.drawable.ic_folder_open), null, tint = Color.White, modifier = Modifier.size(24.dp)) // ONEUI-FALLBACK: folder_open
        }
        Column(Modifier.weight(1f)) {
            Text("Photo pool", style = OneUi.type.listPrimary, color = c.onSurface)
            Text(pool?.let { "Only the album \"${it.name}\"" } ?: "Whole gallery (smart pick)", style = OneUi.type.listSecondary, color = c.accent)
        }
    }
    if (open) PhotoPoolDialog(vm) { open = false }
}