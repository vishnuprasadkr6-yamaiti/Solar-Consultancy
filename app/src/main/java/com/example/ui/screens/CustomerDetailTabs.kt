package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NoteAlt
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ActivityLogEntity
import com.example.data.local.ProjectChecklist
import com.example.data.local.ProjectDocument
import com.example.data.local.ProjectEntity
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.IdPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.SolarCard
import com.example.util.Formatters
import java.util.Locale

@Composable
fun ProjectDocumentsSection(
    project: ProjectEntity,
    documents: List<ProjectDocument>,
    onAttachDocuments: () -> Unit,
    onOpenDocument: (ProjectDocument) -> Unit,
    onDeleteDocument: (ProjectDocument) -> Unit,
    onCreateQuote: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Project Documents (${documents.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            OutlinedButton(
                onClick = onAttachDocuments,
                modifier = Modifier.testTag("attach_documents_button_${project.id}")
            ) {
                Icon(
                    imageVector = Icons.Outlined.AttachFile,
                    contentDescription = "Attach documents",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add Files")
            }
        }

        if (documents.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Attach PDF or Word (.doc / .docx) documents. Multi-file selection is supported.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                documents.forEach { doc ->
                    val ext = doc.fileName.substringAfterLast('.', "").uppercase(Locale.ENGLISH)
                        .ifEmpty { if (doc.mimeType.contains("pdf", true)) "PDF" else "DOC" }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .clickable { onOpenDocument(doc) }
                            .testTag("project_document_${doc.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = ext.take(4),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = doc.fileName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${Formatters.formatBytes(doc.sizeBytes)} • ${Formatters.formatDate(doc.addedAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onOpenDocument(doc) },
                                modifier = Modifier.testTag("open_document_${doc.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.OpenInNew,
                                    contentDescription = "Open ${doc.fileName}",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { onDeleteDocument(doc) },
                                modifier = Modifier.testTag("delete_document_${doc.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete ${doc.fileName}",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = onCreateQuote,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("create_quote_button_${project.id}")
        ) {
            Icon(
                imageVector = Icons.Outlined.PictureAsPdf,
                contentDescription = "Create Quote PDF",
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Create Quote & Share PDF")
        }
    }
}

@Composable
fun ChecklistsTabContent(
    customerName: String,
    projects: List<ProjectEntity>,
    checklistsByProject: Map<String, List<ProjectChecklist>>,
    onToggleItem: (String, Boolean) -> Unit,
    onEditNote: (ProjectChecklist) -> Unit,
    onAddCustomStep: (String) -> Unit
) {
    if (projects.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Outlined.Checklist,
            title = "No project checklists yet",
            description = "Add a solar project under the Projects tab for $customerName to automatically initialize the 32-step Solar Installation Checklist."
        )
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeader(
            title = "Solar Installation Checklist",
            subtitle = "Track verification and completion of all 32 installation steps per project"
        )

        projects.forEach { project ->
            val items = checklistsByProject[project.id].orEmpty()
            val completedCount = items.count { it.isCompleted }
            val totalCount = items.size
            val progress = if (totalCount > 0) completedCount.toFloat() / totalCount.toFloat() else 0f

            SolarCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                IdPill(project.id)
                                Text(
                                    text = project.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$completedCount of $totalCount steps verified",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (totalCount > 0 && completedCount == totalCount) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (totalCount > 0 && completedCount == totalCount) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = "Checklist Complete",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    items.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onToggleItem(item.id, !item.isCompleted) }
                                .padding(vertical = 4.dp)
                                .testTag("checklist_row_${item.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = item.isCompleted,
                                onCheckedChange = { checked -> onToggleItem(item.id, checked) },
                                modifier = Modifier.testTag("checklist_checkbox_${item.id}")
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${item.stepOrder}. ${item.title}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (item.isCompleted) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    textDecoration = if (item.isCompleted) TextDecoration.LineThrough else null
                                )
                                if (item.notes.isNotBlank()) {
                                    Text(
                                        text = item.notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                item.completedAt?.let { doneAt ->
                                    Text(
                                        text = "Verified ${Formatters.formatDate(doneAt)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onEditNote(item) },
                                modifier = Modifier.testTag("checklist_note_button_${item.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NoteAlt,
                                    contentDescription = "Edit checklist note",
                                    tint = if (item.notes.isNotBlank()) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { onAddCustomStep(project.id) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("add_checklist_step_${project.id}")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Verification Step")
                    }
                }
            }
        }
    }
}

@Composable
fun ActivityTabContent(activities: List<ActivityLogEntity>) {
    SectionHeader(
        title = "Activity History (${activities.size})",
        subtitle = "Recorded changes, documents, checklists, and quotes"
    )
    if (activities.isEmpty()) {
        EmptyStateCard(
            icon = Icons.Outlined.History,
            title = "No recorded activity",
            description = "Customer edits, stage transitions, attached documents, and checklist actions will appear here."
        )
    } else {
        SolarCard {
            Column(modifier = Modifier.fillMaxWidth()) {
                activities.forEachIndexed { idx, act ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.History,
                            contentDescription = "Activity",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = act.description,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${act.id} • ${Formatters.formatDateTime(act.timestamp)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (idx < activities.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun ChecklistNoteDialog(
    item: ProjectChecklist,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var noteText by remember(item) { mutableStateOf(item.notes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Step Note: ${item.title}") },
        text = {
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Verification / Remarks") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("checklist_note_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(noteText) },
                modifier = Modifier.testTag("save_checklist_note_button")
            ) {
                Text("Save Note")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AddChecklistStepDialog(
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var titleText by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Verification Step") },
        text = {
            OutlinedTextField(
                value = titleText,
                onValueChange = { titleText = it },
                label = { Text("Step Title *") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("new_checklist_step_input")
            )
        },
        confirmButton = {
            Button(
                onClick = { onAdd(titleText) },
                enabled = titleText.trim().length >= 2,
                modifier = Modifier.testTag("confirm_add_checklist_step_button")
            ) {
                Text("Add Step")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
