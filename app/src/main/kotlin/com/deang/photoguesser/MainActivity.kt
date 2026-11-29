package com.deang.photoguesser

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.deang.photoguesser.oneui.OneUi
import com.deang.photoguesser.oneui.OneUiNavTransitions
import com.deang.photoguesser.oneui.OneUiTheme
import com.deang.photoguesser.party.HostPhase
import com.deang.photoguesser.ui.HomeScreen
import com.deang.photoguesser.ui.HostScreen
import com.deang.photoguesser.ui.JoinScreen
import com.deang.photoguesser.ui.SoloScreen
import org.osmdroid.config.Configuration
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleJoinLink(intent)
    }

    /** photoguesser://join?code=4821 → open the Join screen for that party. */
    private fun handleJoinLink(intent: android.content.Intent?) {
        com.deang.photoguesser.party.PartyQr.parse(intent?.dataString)?.let { vm.openJoin(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = File(cacheDir, "osmdroid")
            osmdroidTileCache = File(cacheDir, "osmdroid/tiles")
        }
        if (savedInstanceState == null) handleJoinLink(intent)
        enableEdgeToEdge()
        setContent {
            OneUiTheme {
                val screen by vm.screen.collectAsState()
                val hostState by vm.host.state.collectAsState()
                BackHandler(enabled = screen != Screen.Home) {
                    // During a game, back on the tablet returns to the lobby instead of ending the party.
                    if (screen == Screen.Host && hostState.phase != HostPhase.Lobby) vm.host.backToLobby() else vm.back()
                }
                Box(Modifier.fillMaxSize().background(OneUi.colors.background)) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = {
                            if (targetState == Screen.Home) OneUiNavTransitions.popEnter(this) togetherWith OneUiNavTransitions.popExit(this)
                            else OneUiNavTransitions.enter(this) togetherWith OneUiNavTransitions.exit(this)
                        },
                        label = "screens",
                    ) { s ->
                        when (s) {
                            Screen.Home -> HomeScreen(vm)
                            Screen.Solo -> SoloScreen(vm)
                            Screen.Host -> HostScreen(vm)
                            Screen.Join -> JoinScreen(vm)
                            Screen.Leaderboard -> com.deang.photoguesser.ui.LeaderboardScreen(vm)
                        }
                    }
                }
            }
        }
    }
}
