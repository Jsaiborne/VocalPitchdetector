@file:Suppress("MagicNumber")

package com.jsaiborne.vocalpitchdetector

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The user's own exercises ([mine], null while they load), then the built-in warm-ups. A
 * built-in can't be changed, but its menu copies it into the editor.
 */
@Composable
internal fun ExerciseLibrary(
    mine: List<Exercise>?,
    builtIn: List<Exercise>,
    bestScore: (Exercise) -> Int?,
    actions: LibraryActions
) {
    val pro = LocalProAccess.current
    // Shown as soon as the user's own exercises are known to fill the free slot
    val slotFull = mine != null && !canCreateExercise(pro.isPro, mine.size)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("My exercises", modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = actions.onNew) {
                Icon(
                    if (slotFull) Icons.Filled.Lock else Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("New")
            }
        }
        when {
            mine == null -> Unit
            mine.isEmpty() -> Text(
                "Draw your own on the piano roll with New, or copy a warm-up below from its ⋮ menu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> {
                if (slotFull) FreeSlotNote(onUpgrade = pro.openUpgrade)
                for (exercise in mine) {
                    ExerciseCard(
                        exercise = exercise,
                        best = bestScore(exercise),
                        onClick = { actions.onSelect(exercise) },
                        menu = listOf(
                            "Edit" to { actions.onEdit(exercise) },
                            "Rename" to { actions.onRename(exercise) },
                            "Duplicate" to { actions.onDuplicate(exercise) },
                            "Delete" to { actions.onDelete(exercise) }
                        )
                    )
                }
            }
        }

        SectionTitle("Warm-ups", modifier = Modifier.padding(top = 8.dp))
        for (exercise in builtIn) {
            ExerciseCard(
                exercise = exercise,
                best = bestScore(exercise),
                locked = isExerciseLocked(exercise.id, exercise.builtIn, pro.isPro),
                onClick = { actions.onSelect(exercise) },
                menu = listOf("Copy & edit" to { actions.onDuplicate(exercise) })
            )
        }
    }
}

/** What can be done from the exercise list. */
internal data class LibraryActions(
    val onSelect: (Exercise) -> Unit,
    val onNew: () -> Unit,
    val onEdit: (Exercise) -> Unit,
    val onRename: (Exercise) -> Unit,
    val onDuplicate: (Exercise) -> Unit,
    val onDelete: (Exercise) -> Unit
)

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.padding(start = 4.dp),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
}

/** The free version keeps one exercise of your own; this says so, with a way to get more. */
@Composable
private fun FreeSlotNote(onUpgrade: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "The free version keeps $FREE_SAVED_EXERCISES exercise of your own.",
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = onUpgrade) { Text("Get Pro") }
    }
}

@Composable
private fun ExerciseCard(
    exercise: Exercise,
    best: Int?,
    onClick: () -> Unit,
    menu: List<Pair<String, () -> Unit>>,
    // A Pro warm-up: still listed, with a lock in place of the best score; tapping it offers Pro
    locked: Boolean = false
) {
    var menuOpen by remember { mutableStateOf(false) }
    // The card itself is the button, so the press ripple keeps to its rounded shape
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = EXERCISE_CARD_SHAPE,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    exercise.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (exercise.description.isNotEmpty()) {
                    Text(
                        exercise.description,
                        modifier = Modifier.padding(top = 2.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                PatternPreview(exercise = exercise, modifier = Modifier.widthIn(max = 220.dp).height(34.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (locked) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = "Pro",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Pill(
                        best?.let { "$it%" } ?: "–",
                        modifier = Modifier.widthIn(min = 52.dp),
                        emphasized = best != null,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Text(
                    if (locked) "Pro" else "best",
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More for ${exercise.name}")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    for ((label, action) in menu) {
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                menuOpen = false
                                action()
                            }
                        )
                    }
                }
            }
        }
    }
}

/** Edits an exercise's name and description; OK stays greyed out until there's a name. */
@Composable
internal fun ExerciseDetailsDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    onConfirm: (name: String, description: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var description by remember { mutableStateOf(initialDescription) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(MAX_NAME_LENGTH) },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it.take(MAX_DESCRIPTION_LENGTH) },
                    label = { Text("Description (optional)") },
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim(), description.trim()) }, enabled = name.isNotBlank()) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/** "Name (copy)", kept within the name length limit. */
internal fun copyName(name: String): String = name.take(MAX_NAME_LENGTH - 7) + " (copy)"
