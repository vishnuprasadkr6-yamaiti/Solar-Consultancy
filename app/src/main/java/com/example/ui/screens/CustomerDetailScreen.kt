package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.SolarPower
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CustomerEntity
import com.example.data.local.ProjectChecklist
import com.example.data.local.ProjectDocument
import com.example.data.local.ProjectEntity
import com.example.data.model.ProjectStatus
import com.example.ui.components.ConfirmActionDialog
import com.example.ui.components.CustomerFormDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.IdPill
import com.example.ui.components.ProjectFormDialog
import com.example.ui.components.SectionHeader
import com.example.ui.components.SolarCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.StatusActiveBg
import com.example.ui.theme.StatusActiveText
import com.example.ui.theme.StatusArchivedBg
import com.example.ui.theme.StatusArchivedText
import com.example.ui.theme.StatusCompletedBg
import com.example.ui.theme.StatusCompletedText
import com.example.util.Formatters

private val SUPPORTED_DOCUMENT_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/msword",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDetailScreen(
    viewModel: CustomerDetailViewModel,
    onBack: () -> Unit,
    onCreateQuote: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Projects, 1 = Checklist, 2 = Activity
    var showEditCustomer by remember { mutableStateOf(false) }
    var showArchiveConfirm by remember { mutableStateOf(false) }
    var showAddProject by remember { mutableStateOf(false) }
    var editingProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var stageChangeProject by remember { mutableStateOf<ProjectEntity?>(null) }
    var editingChecklistNote by remember { mutableStateOf<ProjectChecklist?>(null) }
    var addingStepProjectId by remember { mutableStateOf<String?>(null) }

    var pendingDocumentProjectId by remember { mutableStateOf<String?>(null) }
    var deleteDocumentTarget by remember { mutableStateOf<ProjectDocument?>(null) }

    val multiDocumentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { pickedUris ->
        val projectId = pendingDocumentProjectId
        pendingDocumentProjectId = null
        if (projectId != null && pickedUris.isNotEmpty()) {
            viewModel.onDocumentsPicked(projectId, pickedUris)
        }
    }

    fun launchDocumentPickerForProject(projectId: String) {
        pendingDocumentProjectId = projectId
        multiDocumentPickerLauncher.launch(SUPPORTED_DOCUMENT_MIME_TYPES)
    }

    fun openAttachedDocument(doc: ProjectDocument) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(doc.localUri), doc.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Open ${doc.fileName}"))
        }.onFailure {
            viewModel.showTransientMessage("No app found on this device to open ${doc.fileName}.")
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSnackbar()
        }
    }

    val customer = state.customer

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("detail_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back to Customers"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = customer?.fullName ?: "Customer Details",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (customer != null) {
                            Text(
                                text = customer.id,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    if (customer != null) {
                        IconButton(
                            onClick = {
                                viewModel.clearError()
                                showEditCustomer = true
                            },
                            modifier = Modifier.testTag("detail_edit_customer_button")
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit Customer")
                        }
                        IconButton(
                            onClick = { showArchiveConfirm = true },
                            modifier = Modifier.testTag("detail_archive_customer_button")
                        ) {
                            Icon(
                                imageVector = if (customer.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                contentDescription = if (customer.isArchived) "Restore Customer" else "Archive Customer"
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (customer == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateCard(
                    icon = Icons.Outlined.Person,
                    title = "Customer not found",
                    description = "This customer record does not exist in the local database.",
                    action = { Button(onClick = onBack) { Text("Back to Customers") } }
                )
            }
            return@Scaffold
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val maxContentWidth = if (maxWidth >= 840.dp) 1040.dp else 720.dp

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("customer_detail_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Customer Profile Card
                item {
                    Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                        CustomerProfileCard(
                            customer = customer,
                            projectCount = state.projects.size,
                            activeCapacityKw = state.activeCapacityKw,
                            totalQuotedAmount = state.totalQuotedAmount,
                            currencySymbol = state.currencySymbol,
                            currencyCode = state.currencyCode
                        )
                    }
                }

                // Segmented Workspace Tabs
                item {
                    Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                        val totalChecklistSteps = state.checklistsByProject.values.flatten().size
                        val doneChecklistSteps = state.checklistsByProject.values.flatten().count { it.isCompleted }
                        TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.testTag("customer_detail_tabs")
                        ) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                text = { Text("Projects (${state.projects.size})") },
                                modifier = Modifier.testTag("tab_projects")
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                text = { Text("Checklist ($doneChecklistSteps/$totalChecklistSteps)") },
                                modifier = Modifier.testTag("tab_checklist")
                            )
                            Tab(
                                selected = selectedTab == 2,
                                onClick = { selectedTab = 2 },
                                text = { Text("Activity") },
                                modifier = Modifier.testTag("tab_activity")
                            )
                        }
                    }
                }

                when (selectedTab) {
                    0 -> {
                        item {
                            Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                                SectionHeader(
                                    title = "Solar Projects (${state.projects.size})",
                                    subtitle = "Track stages, attach PDF/DOC documents, and create offline PDF quotes",
                                    action = {
                                        Button(
                                            onClick = {
                                                viewModel.clearError()
                                                showAddProject = true
                                            },
                                            modifier = Modifier.testTag("add_project_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Add,
                                                contentDescription = "Add Project",
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Add Project")
                                        }
                                    }
                                )
                            }
                        }

                        if (state.projects.isEmpty()) {
                            item {
                                Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                                    EmptyStateCard(
                                        icon = Icons.Outlined.SolarPower,
                                        title = "No solar projects yet",
                                        description = "Add the first solar project for ${customer.fullName} to track capacity, checklist steps, documents, and quotes.",
                                        action = {
                                            Button(
                                                onClick = {
                                                    viewModel.clearError()
                                                    showAddProject = true
                                                }
                                            ) {
                                                Text("Add Solar Project")
                                            }
                                        }
                                    )
                                }
                            }
                        } else {
                            items(
                                count = state.projects.size,
                                key = { idx -> state.projects[idx].id }
                            ) { idx ->
                                val project = state.projects[idx]
                                Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                                    ProjectCard(
                                        project = project,
                                        documents = state.documentsByProject[project.id].orEmpty(),
                                        availableStages = state.availableStages,
                                        currencySymbol = state.currencySymbol,
                                        currencyCode = state.currencyCode,
                                        onMoveStage = {
                                            viewModel.clearError()
                                            stageChangeProject = project
                                        },
                                        onEditProject = {
                                            viewModel.clearError()
                                            editingProject = project
                                        },
                                        onAttachDocuments = { launchDocumentPickerForProject(project.id) },
                                        onOpenDocument = { doc -> openAttachedDocument(doc) },
                                        onDeleteDocument = { doc -> deleteDocumentTarget = doc },
                                        onCreateQuote = { onCreateQuote(project.id) }
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                                ChecklistsTabContent(
                                    customerName = customer.fullName,
                                    projects = state.projects,
                                    checklistsByProject = state.checklistsByProject,
                                    onToggleItem = viewModel::toggleChecklistItem,
                                    onEditNote = { item -> editingChecklistNote = item },
                                    onAddCustomStep = { projectId -> addingStepProjectId = projectId }
                                )
                            }
                        }
                    }

                    2 -> {
                        item {
                            Box(modifier = Modifier.widthIn(max = maxContentWidth).fillMaxWidth()) {
                                ActivityTabContent(activities = state.activities)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditCustomer && customer != null) {
        CustomerFormDialog(
            initialCustomer = customer,
            isSaving = state.isSaving,
            errorMessage = state.errorMessage,
            onDismissError = viewModel::clearError,
            onSave = { input ->
                viewModel.updateCustomer(input) {
                    showEditCustomer = false
                }
            },
            onDismiss = {
                viewModel.clearError()
                showEditCustomer = false
            }
        )
    }

    if (showArchiveConfirm && customer != null) {
        val archiving = !customer.isArchived
        ConfirmActionDialog(
            title = if (archiving) "Archive ${customer.id}?" else "Restore ${customer.id}?",
            message = if (archiving) {
                "${customer.fullName} will be moved to Archived."
            } else {
                "${customer.fullName} will be restored to Active customers."
            },
            confirmLabel = if (archiving) "Archive" else "Restore",
            isDestructive = archiving,
            onConfirm = {
                viewModel.toggleArchiveCustomer()
                showArchiveConfirm = false
            },
            onDismiss = { showArchiveConfirm = false }
        )
    }

    if (showAddProject && customer != null) {
        val defaultLoc = listOf(customer.address, customer.city)
            .filter { it.isNotBlank() }
            .joinToString(", ")
        ProjectFormDialog(
            customerId = customer.id,
            defaultLocation = defaultLoc,
            availableStages = state.availableStages,
            currencySymbol = state.currencySymbol,
            initialProject = null,
            isSaving = state.isSaving,
            errorMessage = state.errorMessage,
            onDismissError = viewModel::clearError,
            onSave = { input ->
                viewModel.createProject(input) {
                    showAddProject = false
                }
            },
            onDismiss = {
                viewModel.clearError()
                showAddProject = false
            }
        )
    }

    editingProject?.let { target ->
        ProjectFormDialog(
            customerId = target.customerId,
            defaultLocation = target.installationLocation,
            availableStages = state.availableStages,
            currencySymbol = state.currencySymbol,
            initialProject = target,
            isSaving = state.isSaving,
            errorMessage = state.errorMessage,
            onDismissError = viewModel::clearError,
            onSave = { input ->
                viewModel.updateProject(target.id, input) {
                    editingProject = null
                }
            },
            onDismiss = {
                viewModel.clearError()
                editingProject = null
            }
        )
    }

    stageChangeProject?.let { target ->
        StageProgressionDialog(
            project = target,
            availableStages = state.availableStages,
            isSaving = state.isSaving,
            errorMessage = state.errorMessage,
            onDismissError = viewModel::clearError,
            onConfirm = { newStage, newStatus, note ->
                viewModel.updateProjectStage(target.id, newStage, newStatus, note) {
                    stageChangeProject = null
                }
            },
            onDismiss = {
                viewModel.clearError()
                stageChangeProject = null
            }
        )
    }

    editingChecklistNote?.let { item ->
        ChecklistNoteDialog(
            item = item,
            onSave = { note ->
                viewModel.updateChecklistItemNote(item.id, note)
                editingChecklistNote = null
            },
            onDismiss = { editingChecklistNote = null }
        )
    }

    addingStepProjectId?.let { projectId ->
        AddChecklistStepDialog(
            onAdd = { title ->
                viewModel.addCustomChecklistItem(projectId, title) {
                    addingStepProjectId = null
                }
            },
            onDismiss = { addingStepProjectId = null }
        )
    }

    deleteDocumentTarget?.let { doc ->
        ConfirmActionDialog(
            title = "Remove ${doc.fileName}?",
            message = "This removes the attached document (${doc.id}) from this project.",
            confirmLabel = "Delete",
            isDestructive = true,
            onConfirm = {
                viewModel.deleteDocument(doc.id)
                deleteDocumentTarget = null
            },
            onDismiss = { deleteDocumentTarget = null }
        )
    }
}

@Composable
private fun CustomerProfileCard(
    customer: CustomerEntity,
    projectCount: Int,
    activeCapacityKw: Double,
    totalQuotedAmount: Double,
    currencySymbol: String,
    currencyCode: String
) {
    SolarCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IdPill(customer.id)
                    if (customer.isArchived) {
                        StatusPill("Archived", StatusArchivedBg, StatusArchivedText)
                    }
                }
                Text(
                    text = "Added ${Formatters.formatDate(customer.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = customer.fullName,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Phone,
                        contentDescription = "Phone",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = customer.primaryPhone,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                val fullAddress = listOf(customer.address, customer.city, customer.postalCode)
                    .filter { it.isNotBlank() }
                    .joinToString(", ")
                if (fullAddress.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.LocationOn,
                            contentDescription = "Location address",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = fullAddress,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (customer.notes.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = customer.notes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                ProfileMetric(
                    label = "Projects",
                    value = projectCount.toString(),
                    modifier = Modifier.weight(1f)
                )
                ProfileMetric(
                    label = "Total Capacity",
                    value = Formatters.formatCapacityKw(activeCapacityKw),
                    modifier = Modifier.weight(1f)
                )
                ProfileMetric(
                    label = "Quoted Value",
                    value = Formatters.formatCurrency(totalQuotedAmount, currencySymbol, currencyCode),
                    modifier = Modifier.weight(1.2f)
                )
            }
        }
    }
}

@Composable
private fun ProfileMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProjectCard(
    project: ProjectEntity,
    documents: List<ProjectDocument>,
    availableStages: List<String>,
    currencySymbol: String,
    currencyCode: String,
    onMoveStage: () -> Unit,
    onEditProject: () -> Unit,
    onAttachDocuments: () -> Unit,
    onOpenDocument: (ProjectDocument) -> Unit,
    onDeleteDocument: (ProjectDocument) -> Unit,
    onCreateQuote: () -> Unit
) {
    val status = runCatching { ProjectStatus.valueOf(project.status) }.getOrDefault(ProjectStatus.ACTIVE)
    val stageIndex = availableStages.indexOfFirst { it.equals(project.currentStage, ignoreCase = true) }
    val progress = when {
        status == ProjectStatus.COMPLETED -> 1f
        availableStages.isEmpty() -> 0f
        stageIndex >= 0 -> (stageIndex + 1).toFloat() / availableStages.size.toFloat()
        else -> 0.15f
    }

    SolarCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("project_card_${project.id}")
    ) {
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
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IdPill(project.id)
                    Text(
                        text = project.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                StatusPill(
                    label = status.label,
                    containerColor = when (status) {
                        ProjectStatus.ACTIVE -> StatusActiveBg
                        ProjectStatus.COMPLETED -> StatusCompletedBg
                        ProjectStatus.ARCHIVED -> StatusArchivedBg
                    },
                    contentColor = when (status) {
                        ProjectStatus.ACTIVE -> StatusActiveText
                        ProjectStatus.COMPLETED -> StatusCompletedText
                        ProjectStatus.ARCHIVED -> StatusArchivedText
                    }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = Formatters.formatCapacityKw(project.capacityKw),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = project.projectType,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Stage: ${project.currentStage}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (stageIndex >= 0) {
                        Text(
                            text = "Step ${stageIndex + 1} of ${availableStages.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (project.consumerNumber.isNotBlank()) {
                    Text(
                        text = "Consumer No: ${project.consumerNumber}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "Location: ${project.installationLocation}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (project.assignedPerson.isNotBlank()) {
                    Text(
                        text = "Authorized Person: ${project.assignedPerson}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (project.quotationAmount > 0.0) {
                    Text(
                        text = "Quotation: ${Formatters.formatCurrency(project.quotationAmount, currencySymbol, currencyCode)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            if (project.notes.isNotBlank()) {
                Text(
                    text = project.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onMoveStage,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("move_stage_button_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapHoriz,
                        contentDescription = "Move Stage",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Move Stage")
                }
                OutlinedButton(
                    onClick = onEditProject,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("edit_project_button_${project.id}")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = "Edit Project",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Edit")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ProjectDocumentsSection(
                project = project,
                documents = documents,
                onAttachDocuments = onAttachDocuments,
                onOpenDocument = onOpenDocument,
                onDeleteDocument = onDeleteDocument,
                onCreateQuote = onCreateQuote
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StageProgressionDialog(
    project: ProjectEntity,
    availableStages: List<String>,
    isSaving: Boolean,
    errorMessage: String?,
    onDismissError: () -> Unit,
    onConfirm: (String, ProjectStatus, String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedStage by remember(project) { mutableStateOf(project.currentStage) }
    var selectedStatus by remember(project) {
        mutableStateOf(
            runCatching { ProjectStatus.valueOf(project.status) }.getOrDefault(ProjectStatus.ACTIVE)
        )
    }
    var stageNote by remember { mutableStateOf("") }
    var stageExpanded by remember { mutableStateOf(false) }
    var statusExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("Update Stage (${project.id})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!errorMessage.isNullOrBlank()) {
                    ErrorBanner(message = errorMessage, onDismiss = onDismissError)
                }

                ExposedDropdownMenuBox(
                    expanded = stageExpanded,
                    onExpandedChange = { stageExpanded = !stageExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedStage,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("New Stage") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = stageExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("stage_dialog_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = stageExpanded,
                        onDismissRequest = { stageExpanded = false }
                    ) {
                        availableStages.forEach { stage ->
                            DropdownMenuItem(
                                text = { Text(stage) },
                                onClick = {
                                    selectedStage = stage
                                    if (stage.equals("Completed", ignoreCase = true)) {
                                        selectedStatus = ProjectStatus.COMPLETED
                                    }
                                    stageExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = statusExpanded,
                    onExpandedChange = { statusExpanded = !statusExpanded }
                ) {
                    OutlinedTextField(
                        value = selectedStatus.label,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Project Status") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .testTag("stage_dialog_status_dropdown")
                    )
                    ExposedDropdownMenu(
                        expanded = statusExpanded,
                        onDismissRequest = { statusExpanded = false }
                    ) {
                        ProjectStatus.entries.forEach { status ->
                            DropdownMenuItem(
                                text = { Text(status.label) },
                                onClick = {
                                    selectedStatus = status
                                    statusExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = stageNote,
                    onValueChange = { stageNote = it },
                    label = { Text("Transition Note (Optional)") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("stage_dialog_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedStage, selectedStatus, stageNote) },
                enabled = !isSaving,
                modifier = Modifier.testTag("stage_dialog_confirm_button")
            ) {
                Text(if (isSaving) "Saving..." else "Update Stage")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) { Text("Cancel") }
        }
    )
}
