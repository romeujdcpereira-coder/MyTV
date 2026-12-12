package com.romeu.mytv.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import com.romeu.mytv.player.Vpn
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val first = remember { FocusRequester() }
    var vpn by remember { mutableStateOf(Vpn.isActive(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            vpn = Vpn.isActive(ctx)
            delay(2000)
        }
    }
    val version = remember {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
        } catch (e: Exception) {
            ""
        }
    }
    val yesNo = { b: Boolean -> if (b) "Oui" else "Non" }

    Column(
        Modifier.fillMaxSize().background(C.bg).padding(horizontal = 140.dp, vertical = 32.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Réglages", color = C.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))

        Section("Lecture")
        SettingRow("Relancer la dernière chaîne au démarrage", yesNo(vm.autoplayLast), focusRequester = first) {
            vm.setAutoplay(!vm.autoplayLast)
        }

        Section("Liste")
        SettingRow("Mise à jour de la liste", vm.refreshMode.label) { vm.cycleRefreshMode() }
        SettingRow("Tri des catégories", vm.groupSort.label) { vm.cycleGroupSort() }
        SettingRow("Tri des chaînes", vm.channelSort.label) { vm.cycleChannelSort() }
        SettingRow(
            "Éléments masqués",
            "${vm.hiddenGroups.size} catégories, ${vm.hiddenChannels.size} chaînes · Tout réafficher",
        ) { vm.unhideAll() }

        Section("VPN")
        SettingRow("État du VPN", if (vpn) "Actif" else "Inactif") {}
        SettingRow("Ouvrir Windscribe", "") {
            if (!Vpn.openWindscribe(ctx)) {
                Toast.makeText(ctx, "Windscribe n'est pas installé sur cet appareil", Toast.LENGTH_LONG).show()
            }
        }
        SettingRow("Mettre la lecture en pause si le VPN se coupe", yesNo(vm.pauseWithoutVpn)) {
            vm.setPauseNoVpn(!vm.pauseWithoutVpn)
        }

        Spacer(Modifier.height(10.dp))
        Text("MyTV $version · lecteur uniquement, aucune chaîne incluse", color = C.muted, fontSize = 14.sp)
    }
    AutoFocus(first)
}

@Composable
private fun Section(title: String) {
    Text(title, color = C.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
}
