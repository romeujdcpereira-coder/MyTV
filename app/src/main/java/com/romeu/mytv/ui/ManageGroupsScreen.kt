package com.romeu.mytv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romeu.mytv.AppViewModel
import com.romeu.mytv.data.SortMode
import com.romeu.mytv.tr

/** Show/hide and reorder the live categories. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ManageGroupsScreen(vm: AppViewModel) {
    val first = remember { FocusRequester() }
    val groups = vm.orderedGroups()
    Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = 24.dp, vertical = 18.dp)) {
        Text(tr("Gérer les catégories"), color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            tr("Masque les catégories inutiles et range-les dans ton ordre avec ▲ ▼."),
            color = C.muted, fontSize = 14.sp,
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("Tout afficher"), small = true, focusRequester = first) { vm.setAllGroupsHidden(false) }
            PillButton(tr("Tout masquer"), small = true) { vm.setAllGroupsHidden(true) }
            PillButton(tr("Ordre du fournisseur"), small = true, selected = vm.groupSort == SortMode.PROVIDER) { vm.chooseGroupSort(SortMode.PROVIDER) }
            PillButton(tr("De A à Z"), small = true, selected = vm.groupSort == SortMode.ALPHA) { vm.chooseGroupSort(SortMode.ALPHA) }
            PillButton(tr("Mon ordre"), small = true, selected = vm.groupSort == SortMode.CUSTOM) { vm.chooseGroupSort(SortMode.CUSTOM) }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            itemsIndexed(groups, key = { _, g -> g }) { i, g ->
                val hidden = g in vm.hiddenGroups
                Row(
                    Modifier.fillMaxWidth().background(C.panel, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(g, color = if (hidden) C.muted else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(tr("%d chaînes", vm.content?.channels?.count { it.group == g } ?: 0), color = C.muted, fontSize = 12.sp)
                    }
                    if (i > 0) PillButton("▲", small = true) { vm.moveGroup(g, -1) }
                    if (i < groups.size - 1) PillButton("▼", small = true) { vm.moveGroup(g, 1) }
                    PillButton(if (hidden) "✗ " + tr("Masquée") else "✓ " + tr("Visible"), small = true, selected = !hidden) {
                        vm.toggleHiddenGroup(g)
                    }
                }
            }
        }
    }
    AutoFocus(first)
}
