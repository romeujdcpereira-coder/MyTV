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
fun ManageGroupsScreen(vm: AppViewModel, kind: String) {
    val first = remember { FocusRequester() }
    val live = kind == "live"
    val groups = if (live) vm.orderedGroups() else vm.vodGroupsAll(kind)
    val hiddenSet = if (live) vm.hiddenGroups else vm.vodHidden(kind)
    val sort = if (live) vm.groupSort else vm.vodSort(kind)
    val choose: (SortMode) -> Unit = { m -> if (live) vm.chooseGroupSort(m) else vm.chooseVodSort(kind, m) }
    val allHidden: (Boolean) -> Unit = { h -> if (live) vm.setAllGroupsHidden(h) else vm.setAllVodGroupsHidden(kind, h) }
    val move: (String, Int) -> Unit = { g, d -> if (live) vm.moveGroup(g, d) else vm.moveVodGroup(kind, g, d) }
    val toggle: (String) -> Unit = { g -> if (live) vm.toggleHiddenGroup(g) else vm.toggleVodGroup(kind, g) }
    val counter: (String) -> String = { g ->
        when (kind) {
            "live" -> tr("%d chaînes", vm.content?.channels?.count { it.group == g } ?: 0)
            "m" -> tr("%d films", vm.vod?.movies?.count { it.group == g } ?: 0)
            else -> tr("%d séries", vm.vod?.series?.count { it.group == g } ?: 0)
        }
    }
    Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = 24.dp, vertical = 18.dp)) {
        Text(
            tr("Gérer les catégories") + " · " + when (kind) { "m" -> tr("Films"); "s" -> tr("Séries"); else -> tr("Direct") },
            color = C.text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            (if (live) tr("Masque un pays entier ou une liste, et range les listes avec ▲ ▼.") else tr("Masque les catégories inutiles et range-les dans ton ordre avec ▲ ▼.")),
            color = C.muted, fontSize = 14.sp,
        )
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(tr("Tout afficher"), small = true, focusRequester = first) { allHidden(false) }
            PillButton(tr("Tout masquer"), small = true) { allHidden(true) }
            PillButton(tr("Ordre du fournisseur"), small = true, selected = sort == SortMode.PROVIDER) { choose(SortMode.PROVIDER) }
            PillButton(tr("De A à Z"), small = true, selected = sort == SortMode.ALPHA) { choose(SortMode.ALPHA) }
            PillButton(tr("Mon ordre"), small = true, selected = sort == SortMode.CUSTOM) { choose(SortMode.CUSTOM) }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
            if (live) item(key = "countries") {
                val countries = vm.content?.groups?.map { countryOf(it) }?.distinct() ?: emptyList()
                Column {
                    Text(tr("Pays entiers"), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        countries.forEach { c ->
                            val h = vm.isCountryHidden(c)
                            PillButton((if (h) "✗ " else "✓ ") + countryName(c), small = true, selected = !h) {
                                vm.setCountryHidden(c, !h)
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr("Listes"), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
            itemsIndexed(groups, key = { _, g -> g }) { i, g ->
                val hidden = g in hiddenSet
                Row(
                    Modifier.fillMaxWidth().background(C.panel, androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(g, color = if (hidden) C.muted else C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(counter(g), color = C.muted, fontSize = 12.sp)
                    }
                    if (i > 0) PillButton("▲", small = true) { move(g, -1) }
                    if (i < groups.size - 1) PillButton("▼", small = true) { move(g, 1) }
                    PillButton(if (hidden) "✗ " + tr("Masquée") else "✓ " + tr("Visible"), small = true, selected = !hidden) {
                        toggle(g)
                    }
                }
            }
        }
    }
    AutoFocus(first)
}
