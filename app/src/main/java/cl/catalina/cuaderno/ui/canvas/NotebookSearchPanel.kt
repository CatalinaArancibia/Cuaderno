package cl.catalina.cuaderno.ui.canvas

import cl.catalina.cuaderno.ui.theme.Shadows
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cl.catalina.cuaderno.search.SearchResult
import cl.catalina.cuaderno.ui.theme.Cuaderno
import cl.catalina.cuaderno.ui.theme.GlassIconButton
import cl.catalina.cuaderno.ui.theme.Radii
import cl.catalina.cuaderno.ui.theme.Spacing
import cl.catalina.cuaderno.ui.theme.Sym
import cl.catalina.cuaderno.ui.theme.SymbolIcon
import kotlinx.coroutines.delay

/**
 * Panel "Buscar" del editor: busca dentro del cuaderno abierto (escritura reconocida, bloques de
 * texto y texto de PDF) y, al tocar un resultado, abre esa página con la zona resaltada.
 */
@Composable
fun NotebookSearchPanel(
    search: suspend (String) -> List<SearchResult>,
    onOpen: (SearchResult, String) -> Unit,
    onClose: () -> Unit,
) {
    val c = Cuaderno.colors
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResult>?>(null) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(250) // espera a que dejes de escribir
        results = search(query)
    }
    GlassPanel("panel-buscar", Modifier.width(360.dp)) {
        Column(Modifier.padding(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Buscar en este cuaderno", style = MaterialTheme.typography.titleMedium, color = c.ink, modifier = Modifier.weight(1f))
                GlassIconButton(Sym.close, "Cerrar", onClose, elevation = Shadows.none)
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                leadingIcon = { SymbolIcon(Sym.search, null, tint = c.inkMuted) },
                placeholder = { Text("Palabra escrita a mano, texto o PDF") },
                shape = RoundedCornerShape(Radii.small),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Spacer(Modifier.padding(top = Spacing.s))
            val list = results
            when {
                list == null -> Text(
                    "Busca palabras en tu escritura (ya indexada), en los textos y en los PDF.",
                    style = MaterialTheme.typography.bodySmall, color = c.inkMuted,
                )
                list.isEmpty() -> Text("Sin resultados", style = MaterialTheme.typography.bodyMedium, color = c.inkMuted)
                else -> LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(list, key = { it.pageId }) { r ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radii.small))
                                .clickable { onOpen(r, query) }
                                .padding(horizontal = Spacing.s, vertical = Spacing.s),
                        ) {
                            Text("Página ${r.pageNumber}", style = MaterialTheme.typography.labelLarge, color = c.accent)
                            Text(r.snippet, style = MaterialTheme.typography.bodyMedium, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
