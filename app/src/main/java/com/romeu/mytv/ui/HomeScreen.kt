package com.romeu.mytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.Screen
import com.romeu.mytv.player.Vpn
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
private val dateTimeFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)

@Composable
fun HomeScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val liveFocus = remember { FocusRequester() }
    var vpn by remember { mutableStateOf(Vpn.isActive(ctx)) }
    LaunchedEffect(Unit) {
        while (true) {
            vpn = Vpn.isActive(ctx)
            delay(3000)
        }
    }
    val content = vm.content

    Column(
        Modifier.fillMaxSize().background(C.bg).padding(horizontal = 48.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Logo(52)
        Spacer(Modifier.height(18.dp))
        Text("Liste : ${vm.current?.name ?: "-"}", color = C.text, fontSize = 22.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            val acc = content?.account
            when {
                vm.loading -> Badge("Chargement…", C.muted)
                content?.offline == true -> Badge("Hors ligne · liste du ${dateTimeFmt.format(Date(content!!.fetchedAt))}", C.warn)
                acc != null && acc.active -> Badge("Actif", C.accent)
                acc != null -> Badge("Compte : ${acc.status}", C.danger)
                content != null -> Badge("${content.channels.size} chaînes", C.accent)
            }
            content?.account?.expiresAt?.let { Badge("Expire le ${dateFmt.format(Date(it))}", C.muted) }
            Badge(if (vpn) "VPN actif" else "VPN inactif", if (vpn) C.accent else C.muted)
        }
        vm.loadError?.let {
            Spacer(Modifier.height(10.dp))
            Text("Impossible de charger la liste : $it", color = C.danger, fontSize = 17.sp, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(36.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Tile("📺", "Direct", enabled = content != null, focusRequester = liveFocus) { vm.push(Screen.Live) }
            Tile("🎬", "Films", subtitle = "Bientôt", enabled = false) {}
            Tile("🎞️", "Séries", subtitle = "Bientôt", enabled = false) {}
        }
        if (vm.loading && content == null) {
            Spacer(Modifier.height(20.dp))
            CircularProgressIndicator(color = C.accent)
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PillButton("Actualiser") { vm.refresh(force = true) }
            PillButton("Changer de liste") { vm.push(Screen.Playlists) }
            PillButton("Réglages") { vm.push(Screen.Settings) }
        }
        Spacer(Modifier.height(12.dp))
        Text("MyTV est un lecteur : aucune chaîne n'est fournie avec l'appli.", color = C.muted, fontSize = 14.sp)
    }
    AutoFocus(liveFocus, key = content != null)
}

@Composable
private fun Tile(
    icon: String,
    label: String,
    subtitle: String? = null,
    enabled: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    FocusBox(
        modifier = Modifier.size(width = 260.dp, height = 190.dp),
        dimmed = !enabled,
        shape = RoundedCornerShape(20.dp),
        focusRequester = focusRequester,
        onClick = { if (enabled) onClick() },
    ) { f ->
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(icon, fontSize = 54.sp)
            Spacer(Modifier.height(10.dp))
            Text(label, color = if (f) C.accentDark else C.text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            subtitle?.let { Text(it, color = if (f) C.accentDark else C.muted, fontSize = 15.sp) }
        }
    }
}
