package com.romeu.mytv

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import com.romeu.mytv.player.PlayerHolder
import com.romeu.mytv.ui.C
import com.romeu.mytv.ui.EditPlaylistScreen
import com.romeu.mytv.ui.FullscreenScreen
import com.romeu.mytv.ui.HomeScreen
import com.romeu.mytv.ui.LiveScreen
import com.romeu.mytv.ui.PlaylistsScreen
import com.romeu.mytv.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = C.accent, background = C.bg, surface = C.panel)) {
                Box(Modifier.fillMaxSize().background(C.bg)) {
                    BackHandler {
                        if (!vm.back()) finish()
                    }
                    val s = vm.screen
                    key(s) {
                        when (s) {
                            Screen.Playlists -> PlaylistsScreen(vm)
                            is Screen.EditPlaylist -> EditPlaylistScreen(vm, s.existing)
                            Screen.Home -> HomeScreen(vm)
                            Screen.Live -> LiveScreen(vm)
                            Screen.Fullscreen -> FullscreenScreen(vm)
                            Screen.Settings -> SettingsScreen(vm)
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        PlayerHolder.stop()
    }

    override fun onStart() {
        super.onStart()
        if (vm.onPlayerScreen) vm.replayCurrent()
    }
}
