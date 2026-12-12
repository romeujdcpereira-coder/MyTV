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
import com.romeu.mytv.player.FrameRate
import android.widget.Toast
import androidx.compose.runtime.LaunchedEffect
import com.romeu.mytv.ui.C
import com.romeu.mytv.ui.EditPlaylistScreen
import com.romeu.mytv.ui.FullscreenScreen
import com.romeu.mytv.ui.HomeScreen
import com.romeu.mytv.ui.LiveScreen
import com.romeu.mytv.ui.PlaylistsScreen
import com.romeu.mytv.ui.SettingsScreen
import com.romeu.mytv.ui.ManageGroupsScreen
import com.romeu.mytv.ui.GuideScreen
import com.romeu.mytv.ui.ExtraEpgScreen
import com.romeu.mytv.ui.MovieDetailScreen
import com.romeu.mytv.ui.SeriesDetailScreen
import com.romeu.mytv.ui.VodBrowseScreen
import com.romeu.mytv.ui.VodPlayerScreen

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Match the TV's refresh rate to the video (25/50 fps channels on a 60 Hz screen judder otherwise).
        PlayerHolder.onFrameRate = { fps -> if (vm.matchFrameRate) FrameRate.match(this, fps) }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = C.accent, background = C.bg, surface = C.panel)) {
                Box(Modifier.fillMaxSize().background(C.bg)) {
                    BackHandler {
                        if (!vm.back()) finish()
                    }
                    val s = vm.screen
                    // Back to menus: give the screen its normal refresh rate again.
                    LaunchedEffect(s) {
                        if (s != Screen.Live && s != Screen.Fullscreen && s !is Screen.VodPlayer) FrameRate.reset(this@MainActivity)
                    }
                    vm.notice?.let { msg ->
                        LaunchedEffect(msg) {
                            Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                            vm.notice = null
                        }
                    }
                    key(s) {
                        when (s) {
                            Screen.Playlists -> PlaylistsScreen(vm)
                            is Screen.EditPlaylist -> EditPlaylistScreen(vm, s.existing)
                            Screen.Home -> HomeScreen(vm)
                            Screen.Live -> LiveScreen(vm)
                            Screen.Fullscreen -> FullscreenScreen(vm)
                            Screen.Settings -> SettingsScreen(vm)
                            is Screen.ManageGroups -> ManageGroupsScreen(vm, s.kind)
                            Screen.Guide -> GuideScreen(vm)
                            Screen.ExtraEpg -> ExtraEpgScreen(vm)
                            is Screen.VodBrowse -> VodBrowseScreen(vm, s.series)
                            is Screen.MovieDetail -> MovieDetailScreen(vm, s.item)
                            is Screen.SeriesDetail -> SeriesDetailScreen(vm, s.item)
                            is Screen.VodPlayer -> VodPlayerScreen(vm, s)
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        (vm.screen as? Screen.VodPlayer)?.let { s ->
            val p = PlayerHolder.get(this)
            if (p.duration > 0) vm.savePosition(s.key, p.currentPosition, p.duration)
        }
        PlayerHolder.stop()
    }

    override fun onStart() {
        super.onStart()
        (vm.screen as? Screen.VodPlayer)?.let { s -> PlayerHolder.playAt(this, s.url, vm.position(s.key)) }
        if (vm.screen == Screen.Live || vm.screen == Screen.Fullscreen) vm.replayCurrent()
    }
}
