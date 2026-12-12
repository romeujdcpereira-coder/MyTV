package com.romeu.mytv.ui

import androidx.compose.foundation.background
import com.romeu.mytv.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.Screen
import com.romeu.mytv.data.Playlist
import com.romeu.mytv.data.SourceType

@Composable
fun PlaylistsScreen(vm: AppViewModel) {
    var menuFor by remember { mutableStateOf<Playlist?>(null) }
    val firstFocus = remember { FocusRequester() }
    Column(
        Modifier.fillMaxSize().background(C.bg).padding(48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Logo()
        Spacer(Modifier.height(24.dp))
        Text(tr("Choisis ta liste"), color = C.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(36.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            itemsIndexed(vm.playlists, key = { _, p -> p.id }) { i, p ->
                FocusBox(
                    modifier = Modifier.size(width = 240.dp, height = 160.dp),
                    selected = p.id == vm.current?.id,
                    shape = RoundedCornerShape(18.dp),
                    focusRequester = if (i == 0) firstFocus else null,
                    onLongClick = { menuFor = p },
                    onClick = { vm.openPlaylist(p, navigate = true) },
                ) { f ->
                    Column(
                        Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            p.name, color = if (f) C.accentDark else C.text, fontSize = 24.sp,
                            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (p.type == SourceType.XTREAM) "Xtream" else "M3U",
                            color = if (f) C.accentDark else C.muted, fontSize = 16.sp,
                        )
                    }
                }
            }
            item {
                FocusBox(
                    modifier = Modifier.size(width = 240.dp, height = 160.dp),
                    shape = RoundedCornerShape(18.dp),
                    focusRequester = if (vm.playlists.isEmpty()) firstFocus else null,
                    onClick = { vm.push(Screen.EditPlaylist(null)) },
                ) { f ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(tr("+ Ajouter une liste"), color = if (f) C.accentDark else C.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Text(tr("Appui long sur une liste pour la modifier ou la supprimer"), color = C.muted, fontSize = 15.sp)
    }
    AutoFocus(firstFocus)
    menuFor?.let { p ->
        MenuDialog(
            title = p.name,
            items = listOf(
                MenuItem(tr("Modifier")) { vm.push(Screen.EditPlaylist(p)) },
                MenuItem(tr("Supprimer")) { vm.deletePlaylist(p) },
            ),
            onDismiss = { menuFor = null },
        )
    }
}

@Composable
fun EditPlaylistScreen(vm: AppViewModel, existing: Playlist?) {
    var type by remember { mutableStateOf(existing?.type ?: SourceType.XTREAM) }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var url by remember { mutableStateOf(existing?.url ?: "") }
    var server by remember { mutableStateOf(existing?.server ?: "") }
    var user by remember { mutableStateOf(existing?.username ?: "") }
    var pass by remember { mutableStateOf(existing?.password ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }

    Column(
        Modifier.fillMaxSize().background(C.bg).padding(horizontal = 120.dp, vertical = 32.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(if (existing == null) tr("Nouvelle liste") else tr("Modifier la liste"), color = C.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            FocusBox(selected = type == SourceType.XTREAM, focusRequester = firstFocus, onClick = { type = SourceType.XTREAM }) { f ->
                Text(tr("Xtream (serveur + identifiants)"), color = if (f) C.accentDark else C.text, fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
            FocusBox(selected = type == SourceType.M3U, onClick = { type = SourceType.M3U }) { f ->
                Text(tr("Lien M3U"), color = if (f) C.accentDark else C.text, fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }
        Field(tr("Nom de la liste"), name) { name = it }
        if (type == SourceType.M3U) {
            Field(tr("Lien M3U (http://…)"), url, keyboard = KeyboardType.Uri) { url = it }
        } else {
            Field(tr("Serveur (http://exemple.com:8080)"), server, keyboard = KeyboardType.Uri) { server = it }
            Field(tr("Nom d'utilisateur"), user) { user = it }
            Field(tr("Mot de passe"), pass, password = true) { pass = it }
        }
        error?.let { Text(it, color = C.danger, fontSize = 17.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PillButton(tr("Enregistrer")) {
                val n = name.trim().ifEmpty { if (type == SourceType.XTREAM) "Ma liste Xtream" else "Ma liste M3U" }
                error = when {
                    type == SourceType.M3U && !url.trim().startsWith("http") -> tr("Le lien doit commencer par http:// ou https://")
                    type == SourceType.XTREAM && (server.isBlank() || user.isBlank() || pass.isBlank()) ->
                        tr("Remplis le serveur, l'utilisateur et le mot de passe")
                    else -> null
                }
                if (error == null) {
                    vm.savePlaylist(
                        existing,
                        Playlist(
                            id = existing?.id ?: "", name = n, type = type,
                            url = url.trim(), server = server.trim(), username = user.trim(), password = pass,
                        ),
                    )
                }
            }
            if (vm.playlists.isNotEmpty()) PillButton(tr("Annuler")) { vm.back() }
        }
    }
    AutoFocus(firstFocus)
}

@Composable
private fun Field(
    label: String,
    value: String,
    keyboard: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboard, imeAction = ImeAction.Next),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = C.text, unfocusedTextColor = C.text,
            focusedBorderColor = C.accent, unfocusedBorderColor = C.panel2,
            focusedLabelColor = C.accent, unfocusedLabelColor = C.muted,
            cursorColor = C.accent,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun Logo(size: Int = 44) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size((size * 1.3f).dp, size.dp).background(C.accent, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("▶", color = C.accentDark, fontSize = (size * 0.5f).sp)
        }
        Spacer(Modifier.width(14.dp))
        Text("My", color = C.text, fontSize = (size * 0.9f).sp, fontWeight = FontWeight.Light)
        Text("TV", color = C.accent, fontSize = (size * 0.9f).sp, fontWeight = FontWeight.Black)
    }
}
