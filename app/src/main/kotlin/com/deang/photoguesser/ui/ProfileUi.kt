package com.deang.photoguesser.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.deang.photoguesser.AppViewModel
import com.deang.photoguesser.R
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiShapes
import com.deang.photoguesser.oneui.RecoilKind
import com.deang.photoguesser.oneui.recoilClickable
import java.io.File

/** Camera "take a quick picture" intent that asks for the front (selfie) camera. */
private class TakeSelfie : ActivityResultContracts.TakePicturePreview() {
    override fun createIntent(context: Context, input: Void?): Intent = super.createIntent(context, input).apply {
        putExtra("android.intent.extras.CAMERA_FACING", 1)
        putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
        putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
    }
}

/** Round profile picture (selfie) or coloured initial. [version] forces a reload after a new selfie. */
@Composable
fun ProfilePicture(name: String, file: File?, size: Dp, version: Long = 0) {
    if (file != null) {
        val ctx = androidx.compose.ui.platform.LocalContext.current
        AsyncImage(
            ImageRequest.Builder(ctx).data(file).memoryCacheKey("${file.path}#$version").diskCacheKey("${file.path}#$version").build(),
            contentDescription = name, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape).background(playerColor(name)),
        )
    } else Avatar(name, size)
}

/** Name + selfie editor (used on the join screen and in the profile dialog). */
@Composable
fun ProfileEditor(vm: AppViewModel, name: String, onName: (String) -> Unit, onDone: () -> Unit = {}) {
    val (version, file) = vm.profile.collectAsState().value
    val camera = rememberLauncherForActivityResult(TakeSelfie()) { bmp -> if (bmp != null) vm.setAvatar(bmp) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.recoilClickable(RecoilKind.Button, CircleShape) { runCatching { camera.launch(null) } }) {
            ProfilePicture(name.ifBlank { "?" }, file, 112.dp, version)
            Box(
                Modifier.align(Alignment.BottomEnd).size(36.dp).clip(CircleShape).background(OneUi.colors.accent),
                contentAlignment = Alignment.Center,
            ) { Icon(icon(R.drawable.ic_photo_camera), "Take a selfie", tint = Color.White, modifier = Modifier.size(20.dp)) } // ONEUI-FALLBACK: photo_camera
        }
        Text(if (file == null) "Tap to take a selfie" else "Tap to retake", style = OneUi.type.caption, color = OneUi.colors.onSurfaceVariant)
        if (file != null) TextLink("Remove photo") { vm.removeAvatar() }
        CapsuleField(name, { onName(it.take(24)) }, "Your name", onDone = onDone)
    }
}

@Composable
private fun TextLink(text: String, onClick: () -> Unit) {
    Box(Modifier.clip(CircleShape).recoilClickable(RecoilKind.Button, CircleShape, onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp)) {
        Text(text, style = OneUi.type.chip, color = OneUi.colors.accent)
    }
}

/** One UI dialog card for editing the profile; also renames you on the tablet during a party. */
@Composable
fun ProfileDialog(vm: AppViewModel, onDismiss: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(vm.playerName) }
    val save = { vm.rename(name); onDismiss() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(OneUiShapes.Panel).background(OneUi.colors.surface).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Your profile", style = OneUi.type.sectionHeader, color = OneUi.colors.onSurface)
            Spacer(Modifier.height(16.dp))
            ProfileEditor(vm, name, { name = it }, onDone = save)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TonalButton("Cancel", Modifier.weight(1f), onClick = onDismiss)
                PrimaryButton("Save", Modifier.weight(1f), enabled = name.isNotBlank(), onClick = save)
            }
        }
    }
}

/** "You" row: picture + name + edit, opens [ProfileDialog]. */
@Composable
fun ProfileRow(vm: AppViewModel, modifier: Modifier = Modifier, subtitle: String = "Edit name and selfie") {
    var editing by rememberSaveable { mutableStateOf(false) }
    val (version, file) = vm.profile.collectAsState().value
    val c = OneUi.colors
    Row(
        modifier.fillMaxWidth().clip(OneUiShapes.Card).background(c.surface)
            .recoilClickable(RecoilKind.Card, OneUiShapes.Card) { editing = true }.padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfilePicture(vm.playerName, file, 48.dp, version)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(vm.playerName, style = OneUi.type.listPrimary, color = c.onSurface)
            Text(subtitle, style = OneUi.type.listSecondary, color = c.onSurfaceVariant)
        }
        Icon(icon(R.drawable.ic_edit), "Edit profile", tint = c.onSurfaceVariant, modifier = Modifier.size(22.dp)) // ONEUI-FALLBACK: edit
    }
    if (editing) ProfileDialog(vm) { editing = false }
}
