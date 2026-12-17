package com.mochi.guide.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochi.guide.data.Franchise
import com.mochi.guide.data.Kind
import com.mochi.guide.data.Production
import com.mochi.guide.data.Relation

/** Crear o editar la ficha de una franquicia. */
@Composable
fun FranchiseDialog(
    existing: Franchise?,
    initialTitle: String = "",
    onDismiss: () -> Unit,
    onSave: (title: String, alt: String, synopsis: String) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var title by remember { mutableStateOf(existing?.title ?: initialTitle) }
    var alt by remember { mutableStateOf(existing?.altTitles ?: "") }
    var synopsis by remember { mutableStateOf(existing?.synopsis ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar «${existing?.title}»?") },
            text = { Text("Se borran la ficha, todas sus producciones y tu progreso en ellas. No se puede deshacer.") },
            confirmButton = { BotonTexto(onClick = onDelete) { Text("Borrar", color = Color(0xFFFFB4B4)) } },
            dismissButton = { BotonTexto(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Agregar anime" else "Editar ficha") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CampoTele(RoundedCornerShape(8.dp)) { campo -> OutlinedTextField(title, { title = it }, label = { Text("Título principal") }, singleLine = true, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().then(campo).tecladoConOk()) }
                CampoTele(RoundedCornerShape(8.dp)) { campo -> OutlinedTextField(alt, { alt = it }, label = { Text("Otros títulos (separados por coma)") }, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().then(campo).tecladoConOk()) }
                CampoTele(RoundedCornerShape(8.dp)) { campo -> OutlinedTextField(synopsis, { synopsis = it }, label = { Text("Sinopsis (opcional)") }, minLines = 3, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().then(campo).tecladoConOk()) }
                if (onDelete != null) {
                    BotonTexto(onClick = { confirmDelete = true }) { Text("Borrar ficha", color = Color(0xFFFFB4B4)) }
                }
            }
        },
        confirmButton = {
            BotonTexto(enabled = title.isNotBlank(), onClick = { onSave(title.trim(), alt.trim(), synopsis.trim()) }) { Text("Guardar") }
        },
        dismissButton = { BotonTexto(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Crear o editar una temporada, película, OVA o especial. */
@Composable
fun ProductionDialog(
    existing: Production?,
    defaultKind: Kind,
    suggestedTitle: String,
    others: List<Production>,
    onDismiss: () -> Unit,
    onSave: (kind: Kind, title: String, total: Int?, relation: Relation, relatedTo: Long?) -> Unit,
    onDelete: (() -> Unit)? = null,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onPickCover: (() -> Unit)? = null,
    onRemoveCover: (() -> Unit)? = null,
) {
    var kind by remember { mutableStateOf(existing?.kind ?: defaultKind) }
    var title by remember { mutableStateOf(existing?.title ?: suggestedTitle) }
    var total by remember { mutableStateOf(existing?.totalEpisodes?.toString() ?: "") }
    var relation by remember { mutableStateOf(existing?.relation ?: Relation.ORIGINAL) }
    var relatedTo by remember { mutableStateOf(existing?.relatedTo) }
    var confirmDelete by remember { mutableStateOf(false) }

    if (confirmDelete && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("¿Borrar «${existing?.title}»?") },
            text = { Text("Se borra esta producción y tu progreso en ella. El resto de la franquicia no cambia.") },
            confirmButton = { BotonTexto(onClick = onDelete) { Text("Borrar", color = Color(0xFFFFB4B4)) } },
            dismissButton = { BotonTexto(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
        return
    }

    val totalNumber = total.trim().toIntOrNull()
    val totalValid = total.isBlank() || (totalNumber != null && totalNumber in 1..9999)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Agregar producción" else "Editar producción") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tipo", color = Pal.Muted, fontSize = 12.sp)
                PillRow { Kind.entries.forEach { k -> Pill(k.label, k == kind, onClick = { kind = k }) } }
                CampoTele(RoundedCornerShape(8.dp)) { campo -> OutlinedTextField(title, { title = it }, label = { Text("Nombre") }, singleLine = true, keyboardOptions = tecladoOpciones(), modifier = Modifier.fillMaxWidth().then(campo).tecladoConOk()) }
                CampoTele(RoundedCornerShape(8.dp)) { campo -> OutlinedTextField(
                    total, { v -> total = v.filter { it.isDigit() }.take(4) },
                    label = { Text("Episodios en total (vacío si no se sabe)") },
                    singleLine = true,
                    isError = !totalValid,
                    keyboardOptions = tecladoOpciones().copy(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().then(campo).tecladoConOk(),
                ) }
                Text("Relación", color = Pal.Muted, fontSize = 12.sp)
                PillRow { Relation.entries.forEach { r -> Pill(r.label, r == relation, onClick = { relation = r }) } }
                if (others.isNotEmpty()) {
                    Text(
                        if (relation == Relation.ORIGINAL) "Relacionada con (opcional)" else "${relation.label} de…",
                        color = Pal.Muted, fontSize = 12.sp,
                    )
                    PillRow {
                        Pill("Ninguna", relatedTo == null, onClick = { relatedTo = null })
                        others.forEach { o -> Pill(o.title, relatedTo == o.id, onClick = { relatedTo = o.id }) }
                    }
                }
                if (existing != null) {
                    if (onMoveUp != null || onMoveDown != null) {
                        Text("Orden dentro de ${existing.kind.tab.lowercase()}", color = Pal.Muted, fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (onMoveUp != null) BotonTexto(onClick = onMoveUp) { Text("Mover antes") }
                            if (onMoveDown != null) BotonTexto(onClick = onMoveDown) { Text("Mover después") }
                        }
                    }
                    if (onPickCover != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BotonTexto(onClick = onPickCover) { Text(if (existing.coverPath == null) "Portada propia" else "Cambiar portada") }
                            if (onRemoveCover != null) BotonTexto(onClick = onRemoveCover) { Text("Usar la de la franquicia") }
                        }
                    }
                }
                if (onDelete != null) {
                    BotonTexto(onClick = { confirmDelete = true }) { Text("Borrar producción", color = Color(0xFFFFB4B4)) }
                }
            }
        },
        confirmButton = {
            BotonTexto(
                enabled = title.isNotBlank() && totalValid,
                onClick = { onSave(kind, title.trim(), totalNumber, relation, relatedTo) },
            ) { Text("Guardar") }
        },
        dismissButton = { BotonTexto(onClick = onDismiss) { Text("Cancelar") } },
    )
}
