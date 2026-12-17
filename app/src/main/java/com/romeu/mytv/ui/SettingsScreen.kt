package com.romeu.mytv.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.I18n
import com.romeu.mytv.Screen
import com.romeu.mytv.UpdateState
import com.romeu.mytv.data.Playlist
import com.romeu.mytv.data.SourceType
import com.romeu.mytv.player.Updater
import com.romeu.mytv.player.Vpn
import com.romeu.mytv.tr
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val first = remember { FocusRequester() }
    var vpn by remember { mutableStateOf(Vpn.isActive(ctx)) }
    var playlistMenu by remember { mutableStateOf<Playlist?>(null) }
    var languageMenu by remember { mutableStateOf(false) }
    var themeMenu by remember { mutableStateOf(false) }
    var playerMenu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            vpn = Vpn.isActive(ctx)
            delay(2000)
        }
    }
    val version = remember { Updater.installedName(ctx) }
    val yesNo = { b: Boolean -> if (b) tr("Oui") else tr("Non") }

    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
        val side = if (maxWidth < 900.dp) 24.dp else 140.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = side, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr("Réglages"), color = C.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)

            // ---- playlists ----
            Section(tr("Mes listes"))
            vm.playlists.forEachIndexed { i, p ->
                val active = p.id == vm.current?.id
                SettingRow(
                    (if (active) "✓ " else "") + p.name,
                    if (active) tr("Liste active") else if (p.type == SourceType.XTREAM) "Xtream" else "M3U",
                    focusRequester = if (i == 0) first else null,
                ) { playlistMenu = p }
            }
            SettingRow(tr("+ Ajouter une liste"), "", focusRequester = if (vm.playlists.isEmpty()) first else null) {
                vm.push(Screen.EditPlaylist(null))
            }

            // ---- language ----
            Section(tr("Langue"))
            SettingRow(tr("Langue de l'appli"), I18n.name(I18n.lang)) { languageMenu = true }

            // ---- updates ----
            Section(tr("Mises à jour"))
            SettingRow(tr("Version installée"), version) {}
            val u = vm.update
            val (label, action) = when (u) {
                UpdateState.Idle, UpdateState.UpToDate, is UpdateState.Failed ->
                    tr("Rechercher une mise à jour") to { vm.checkUpdate(silent = false) }
                UpdateState.Checking -> tr("Recherche…") to {}
                is UpdateState.Available -> tr("Installer la version %s", "1.0.${u.code}") to { vm.installUpdate() }
                is UpdateState.Downloading -> tr("Téléchargement… %d %%", u.percent) to {}
            }
            val status = when (u) {
                UpdateState.UpToDate -> tr("MyTV est à jour")
                is UpdateState.Failed -> tr("Échec : %s", u.message)
                else -> ""
            }
            SettingRow(label, status, onClick = action)

            // ---- appearance ----
            Section(tr("Apparence"))
            SettingRow(tr("Thème"), tr(C.palette.name)) { themeMenu = true }
            SettingRow(
                tr("Disposition du direct"),
                if (vm.liveLayout == "list") tr("Liste large, OK = plein écran") else tr("3 colonnes avec aperçu"),
            ) { vm.changeLiveLayout(if (vm.liveLayout == "list") "preview" else "list") }
            SettingRow(tr("Taille des affiches"), if (vm.bigPosters) tr("Grandes") else tr("Petites")) {
                vm.changeBigPosters(!vm.bigPosters)
            }

            // ---- playback ----
            Section(tr("Lecture"))
            SettingRow(tr("Lecteur vidéo"), if (vm.engine == "vlc") tr("VLC (intégré)") else tr("MyTV (intégré)")) { playerMenu = true }
            SettingRow(tr("Adapter la fréquence de l'écran à la vidéo (fluidité)"), yesNo(vm.matchFrameRate)) {
                vm.changeMatchFrameRate(!vm.matchFrameRate)
            }
            SettingRow(tr("Mode tunnel (Shield, à tester)"), yesNo(vm.tunneling)) { vm.changeTunneling(!vm.tunneling) }
            SettingRow(tr("Relancer la dernière chaîne au démarrage"), yesNo(vm.autoplayLast)) {
                vm.setAutoplay(!vm.autoplayLast)
            }

            // ---- guide ----
            Section(tr("Guide TV"))
            if (remember(vm.content) { vm.hasPtChannels() }) {
                var on by remember { mutableStateOf(vm.ptGuideOn()) }
                val n = remember(vm.guide, on) { if (on) vm.ptGuideCount() else 0 }
                SettingRow(
                    tr("Guide TV Portugal (intégré)"),
                    yesNo(on) + if (n > 0) " · " + tr("%d chaînes", n) else "",
                ) {
                    vm.togglePtGuide()
                    on = vm.ptGuideOn()
                }
            }
            SettingRow(tr("Guide TV supplémentaire"), vm.extraEpg()?.let { tr("Défini") } ?: tr("Aucun")) {
                vm.push(Screen.ExtraEpg)
            }

            // ---- list options ----
            Section(tr("Liste"))
            SettingRow(tr("Mise à jour de la liste"), tr(vm.refreshMode.label)) { vm.cycleRefreshMode() }
            SettingRow(tr("Tri des catégories"), tr(vm.groupSort.label)) { vm.cycleGroupSort() }
            SettingRow(tr("Tri des chaînes"), tr(vm.channelSort.label)) { vm.cycleChannelSort() }
            SettingRow(
                tr("Éléments masqués"),
                tr("%d catégories, %d chaînes · Tout réafficher", vm.hiddenGroups.size, vm.hiddenChannels.size),
            ) { vm.unhideAll() }

            // ---- VPN ----
            Section("VPN")
            SettingRow(tr("État du VPN"), if (vpn) tr("Actif") else tr("Inactif")) {}
            SettingRow(tr("Ouvrir Windscribe"), "") {
                if (!Vpn.openWindscribe(ctx)) {
                    Toast.makeText(ctx, tr("Windscribe n'est pas installé sur cet appareil"), Toast.LENGTH_LONG).show()
                }
            }
            SettingRow(tr("Mettre la lecture en pause si le VPN se coupe"), yesNo(vm.pauseWithoutVpn)) {
                vm.setPauseNoVpn(!vm.pauseWithoutVpn)
            }

            Spacer(Modifier.height(10.dp))
            Text("MyTV $version · " + tr("lecteur uniquement, aucune chaîne incluse"), color = C.muted, fontSize = 13.sp)
            Text(COPYRIGHT, color = C.muted, fontSize = 13.sp)
        }
    }
    AutoFocus(first)

    playlistMenu?.let { p ->
        MenuDialog(
            title = p.name,
            items = listOf(
                MenuItem(tr("Ouvrir")) { vm.openPlaylist(p, navigate = true) },
                MenuItem(tr("Modifier")) { vm.push(Screen.EditPlaylist(p)) },
                MenuItem(tr("Supprimer")) { vm.deletePlaylist(p) },
            ),
            onDismiss = { playlistMenu = null },
        )
    }
    if (themeMenu) {
        MenuDialog(
            title = tr("Thème"),
            items = PALETTES.map { p -> MenuItem((if (p.id == vm.themeId) "✓ " else "") + tr(p.name)) { vm.setTheme(p.id) } },
            onDismiss = { themeMenu = false },
        )
    }
    if (playerMenu) {
        MenuDialog(
            title = tr("Lecteur vidéo"),
            items = listOf(
                MenuItem((if (vm.engine == "exo") "✓ " else "") + tr("MyTV (intégré)") + " · " + tr("rapide, conseillé")) { vm.changeEngine("exo") },
                MenuItem((if (vm.engine == "vlc") "✓ " else "") + tr("VLC (intégré)") + " · " + tr("meilleur pour les chaînes entrelacées (sport)")) { vm.changeEngine("vlc") },
            ),
            onDismiss = { playerMenu = false },
        )
    }
    if (languageMenu) {
        MenuDialog(
            title = tr("Langue de l'appli"),
            items = I18n.languages.map { (code, name) ->
                MenuItem((if (code == I18n.lang) "✓ " else "") + name) { vm.setLanguage(code) }
            },
            onDismiss = { languageMenu = false },
        )
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = C.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
}
