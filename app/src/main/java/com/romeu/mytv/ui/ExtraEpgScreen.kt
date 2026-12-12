package com.romeu.mytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.tr

/** Address of an extra XMLTV guide used alongside the provider's one. */
@Composable
fun ExtraEpgScreen(vm: AppViewModel) {
    var url by remember { mutableStateOf(vm.extraEpg() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().background(C.bg).verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(tr("Guide TV supplémentaire"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            tr("Colle l'adresse d'un guide au format XMLTV (.xml ou .xml.gz). Il complète le guide de ton fournisseur : les chaînes sans programme sont associées par identifiant ou par nom."),
            color = C.muted, fontSize = 15.sp,
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text(tr("Adresse du guide (http://…)")) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = C.text, unfocusedTextColor = C.text,
                focusedBorderColor = C.accent, unfocusedBorderColor = C.panel2,
                focusedLabelColor = C.accent, unfocusedLabelColor = C.muted, cursorColor = C.accent,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let { Text(it, color = C.danger, fontSize = 15.sp) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PillButton(tr("Enregistrer")) {
                val u = url.trim()
                if (u.isNotEmpty() && !u.startsWith("http")) {
                    error = tr("Le lien doit commencer par http:// ou https://")
                } else {
                    vm.setExtraEpg(u.ifEmpty { null })
                    vm.back()
                }
            }
            PillButton(tr("Supprimer")) {
                vm.setExtraEpg(null)
                vm.back()
            }
            PillButton(tr("Annuler")) { vm.back() }
        }
    }
}
