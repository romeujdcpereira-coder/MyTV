package com.romeu.mytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.Screen
import com.romeu.mytv.UpdateState
import com.romeu.mytv.player.Vpn
import com.romeu.mytv.tr
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE)
private val dateTimeFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE)

@OptIn(ExperimentalLayoutApi::class)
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

    BoxWithConstraints(Modifier.fillMaxSize().background(C.bg)) {
        // Build version, bottom right.
        val version = remember {
            runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
        }
        Text(
            "v$version", color = C.muted, fontSize = 13.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 10.dp),
        )
        // Phones in landscape are short: shrink everything so the whole screen fits.
        val compact = maxHeight < 560.dp
        val tileW: Dp = if (compact) 165.dp else 230.dp
        val tileH: Dp = if (compact) 120.dp else 190.dp

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 32.dp, vertical = if (compact) 14.dp else 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Logo(if (compact) 34 else 52)
            Spacer(Modifier.height(if (compact) 8.dp else 16.dp))
            Text(tr("Liste : %s", vm.current?.name ?: "-"), color = C.text, fontSize = if (compact) 17.sp else 22.sp)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val acc = content?.account
                when {
                    vm.loading -> Badge(tr("Chargement…"), C.muted)
                    content?.offline == true -> Badge(tr("Hors ligne · liste du %s", dateTimeFmt.format(Date(content!!.fetchedAt))), C.warn)
                    acc != null && acc.active -> Badge(tr("Actif"), C.accent)
                    acc != null -> Badge(tr("Compte : %s", acc.status), C.danger)
                    content != null -> Badge(tr("%d chaînes", content.channels.size), C.accent)
                }
                content?.account?.expiresAt?.let { Badge(tr("Expire le %s", dateFmt.format(Date(it))), C.muted) }
                Badge(if (vpn) tr("VPN actif") else tr("VPN inactif"), if (vpn) C.accent else C.muted)
                if (vm.update is UpdateState.Available) Badge(tr("Mise à jour disponible"), C.warn)
            }
            vm.loadError?.let {
                Spacer(Modifier.height(8.dp))
                Text(tr("Impossible de charger la liste : %s", it), color = C.danger, fontSize = 16.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(if (compact) 14.dp else 32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 28.dp)) {
                Tile("📺", tr("Direct"), null, content != null, tileW, tileH, compact, liveFocus) { vm.push(Screen.Live) }
                Tile("🎬", tr("Films"), null, vm.current != null, tileW, tileH, compact) { vm.push(Screen.VodBrowse(series = false)) }
                Tile("🎞️", tr("Séries"), null, vm.current != null, tileW, tileH, compact) { vm.push(Screen.VodBrowse(series = true)) }
                Tile("📅", tr("Guide TV"), null, content != null, tileW, tileH, compact) { vm.push(Screen.Guide) }
            }
            if (vm.loading && content == null) {
                Spacer(Modifier.height(16.dp))
                CircularProgressIndicator(color = C.accent)
            }
            Spacer(Modifier.height(if (compact) 14.dp else 32.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton(tr("Actualiser")) { vm.refresh(force = true) }
                PillButton(tr("Changer de liste")) { vm.push(Screen.Playlists) }
                PillButton("☰ " + tr("Menu")) { vm.push(Screen.Settings) }
            }
            Spacer(Modifier.height(10.dp))
            Text(tr("MyTV est un lecteur : aucune chaîne n'est fournie avec l'appli."), color = C.muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            Text(COPYRIGHT, color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
        }

        // Always reachable, even if the screen is too short to show the buttons above.
        Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) {
            PillButton("☰") { vm.push(Screen.Settings) }
        }
    }
    AutoFocus(liveFocus, key = content != null)
}

@Composable
private fun Tile(
    icon: String,
    label: String,
    subtitle: String?,
    enabled: Boolean,
    w: Dp,
    h: Dp,
    compact: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    FocusBox(
        modifier = Modifier.size(width = w, height = h),
        dimmed = !enabled,
        shape = RoundedCornerShape(18.dp),
        focusRequester = focusRequester,
        onClick = { if (enabled) onClick() },
    ) { f ->
        Column(
            Modifier.fillMaxWidth().fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(icon, fontSize = if (compact) 34.sp else 54.sp)
            Spacer(Modifier.height(if (compact) 4.dp else 10.dp))
            Text(label, color = if (f) C.accentDark else C.text, fontSize = if (compact) 21.sp else 28.sp, fontWeight = FontWeight.Bold)
            subtitle?.let { Text(it, color = if (f) C.accentDark else C.muted, fontSize = 13.sp) }
        }
    }
}
