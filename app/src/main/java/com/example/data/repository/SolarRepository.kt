package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Patterns
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.example.data.backup.BackupManager
import com.example.data.backup.BackupSummary
import com.example.data.local.ActivityLogEntity
import com.example.data.local.AppDatabase
import com.example.data.local.ChecklistProjectStatusRow
import com.example.data.local.CustomerEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.ProjectChecklist
import com.example.data.local.ProjectDocument
import com.example.data.local.ProjectEntity
import com.example.data.local.ProjectPhoto
import com.example.data.local.SequenceCounterEntity
import com.example.data.local.SettingsEntity
import com.example.data.model.DashboardPreferences
import com.example.data.model.DashboardProjectFilter
import com.example.data.model.DashboardSectionId
import com.example.data.model.DashboardTimeFilter
import com.example.data.model.DatabaseStats
import com.example.data.model.DefaultChecklist
import com.example.data.model.DefaultStages
import com.example.data.model.ProjectStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class CustomerInput(
    val fullName: String,
    val primaryPhone: String,
    val secondaryPhone: String = "",
    val email: String = "",
    val address: String = "",
    val city: String = "",
    val postalCode: String = "",
    val notes: String = ""
)

data class ProjectInput(
    val customerId: String,
    val name: String,
    val capacityKw: Double,
    val projectType: String,
    val installationLocation: String,
    val consumerNumber: String = "",
    val assignedPerson: String = "",
    val currentStage: String,
    val status: ProjectStatus = ProjectStatus.ACTIVE,
    val expectedCompletionDate: Long? = null,
    val quotationAmount: Double = 0.0,
    val notes: String = ""
)

class SolarRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val preferencesStore: PreferencesStore
) {
    private val customerDao = db.customerDao()
    private val projectDao = db.projectDao()
    private val checklistDao = db.projectChecklistDao()
    private val photoDao = db.projectPhotoDao()
    private val documentDao = db.projectDocumentDao()
    private val activityDao = db.activityLogDao()
    private val counterDao = db.sequenceCounterDao()
    private val settingsDao = db.settingsDao()
    private val backupManager = BackupManager(context, db, preferencesStore)

    val allCustomers: Flow<List<CustomerEntity>> = customerDao.observeAllCustomers()
    val allProjects: Flow<List<ProjectEntity>> = projectDao.observeAllProjects()
    val checklistCompletionSummary: Flow<List<ChecklistProjectStatusRow>> =
        checklistDao.observeChecklistCompletionSummary()
    val recentActivity: Flow<List<ActivityLogEntity>> = activityDao.observeRecentActivity(60)
    val dashboardPreferences: Flow<DashboardPreferences> = preferencesStore.dashboardPreferences

    val settings: Flow<SettingsEntity> = settingsDao.observeSettings().map {
        it ?: SettingsEntity()
    }

    fun observeCustomer(customerId: String): Flow<CustomerEntity?> =
        customerDao.observeCustomerById(customerId)

    fun observeCustomerProjects(customerId: String): Flow<List<ProjectEntity>> =
        projectDao.observeProjectsForCustomer(customerId)

    fun observeCustomerChecklists(customerId: String): Flow<List<ProjectChecklist>> =
        checklistDao.observeChecklistsForCustomer(customerId)

    fun observeCustomerPhotos(customerId: String): Flow<List<ProjectPhoto>> =
        photoDao.observePhotosForCustomer(customerId)

    fun observeProjectPhotos(projectId: String): Flow<List<ProjectPhoto>> =
        photoDao.observePhotosForProject(projectId)

    fun observeCustomerDocuments(customerId: String): Flow<List<ProjectDocument>> =
        documentDao.observeDocumentsForCustomer(customerId)

    fun observeProjectDocuments(projectId: String): Flow<List<ProjectDocument>> =
        documentDao.observeDocumentsForProject(projectId)

    fun observeCustomerActivity(customerId: String): Flow<List<ActivityLogEntity>> =
        activityDao.observeActivityForCustomer(customerId)

    suspend fun getProjectById(projectId: String): ProjectEntity? = withContext(Dispatchers.IO) {
        projectDao.getProjectById(projectId)
    }

    suspend fun getCustomerById(customerId: String): CustomerEntity? = withContext(Dispatchers.IO) {
        customerDao.getCustomerById(customerId)
    }

    suspend fun getSettingsSnapshot(): SettingsEntity = withContext(Dispatchers.IO) {
        settingsDao.getSettings() ?: SettingsEntity()
    }

    suspend fun ensureDefaultSettings() {
        withContext(Dispatchers.IO) {
            val current = settingsDao.getSettings()
            if (current == null) {
                settingsDao.upsertSettings(SettingsEntity())
            } else {
                // Migrate legacy 11-stage default list if still untouched
                val legacyStages = listOf(
                    "Enquiry",
                    "Initial Assessment",
                    "Documents Collection",
                    "Technical Survey",
                    "Quotation",
                    "Customer Confirmation",
                    "Approvals",
                    "Installation",
                    "Inspection and Commissioning",
                    "Final Payment and Handover",
                    "Completed"
                )
                val existingStages = DefaultStages.decodeStages(current.stagesEncoded)
                val updatedStagesEncoded = if (existingStages == legacyStages) {
                    DefaultStages.encodeStages(DefaultStages.STAGES)
                } else {
                    current.stagesEncoded
                }
                val updatedBusinessName = if (current.businessName.equals("Solar Consultancy", ignoreCase = true)) {
                    "Solar Consultations"
                } else {
                    current.businessName
                }
                if (updatedStagesEncoded != current.stagesEncoded || updatedBusinessName != current.businessName) {
                    settingsDao.upsertSettings(
                        current.copy(
                            businessName = updatedBusinessName,
                            stagesEncoded = updatedStagesEncoded,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    private suspend fun nextFormattedId(prefix: String): String {
        val current = counterDao.getCounter(prefix)?.nextValue ?: 1
        counterDao.upsertCounter(SequenceCounterEntity(prefix = prefix, nextValue = current + 1))
        return String.format(Locale.ENGLISH, "%s-%05d", prefix, current)
    }

    private suspend fun logActivityInternal(
        entityType: String,
        entityId: String,
        customerId: String?,
        description: String,
        timestamp: Long = System.currentTimeMillis()
    ) {
        val actId = nextFormattedId("ACT")
        activityDao.insertActivity(
            ActivityLogEntity(
                id = actId,
                entityType = entityType,
                entityId = entityId,
                customerId = customerId,
                description = description,
                timestamp = timestamp
            )
        )
    }

    private fun validateCustomer(input: CustomerInput): String? {
        if (input.fullName.trim().length < 2) {
            return "Full name must be at least 2 characters."
        }
        val digits = input.primaryPhone.filter { it.isDigit() }
        if (digits.length < 7 || digits.length > 15) {
            return "Enter a valid primary phone number (7–15 digits)."
        }
        val secondaryDigits = input.secondaryPhone.filter { it.isDigit() }
        if (input.secondaryPhone.isNotBlank() && (secondaryDigits.length < 7 || secondaryDigits.length > 15)) {
            return "Secondary phone number must contain 7–15 digits."
        }
        val emailTrimmed = input.email.trim()
        if (emailTrimmed.isNotEmpty() && !Patterns.EMAIL_ADDRESS.matcher(emailTrimmed).matches()) {
            return "Enter a valid email address."
        }
        return null
    }

    private fun validateProject(input: ProjectInput): String? {
        if (input.name.trim().length < 2) {
            return "Project name or reference is required."
        }
        if (input.capacityKw <= 0.0 || input.capacityKw.isNaN() || input.capacityKw.isInfinite()) {
            return "Solar capacity (kW) must be greater than 0."
        }
        if (input.installationLocation.trim().isEmpty()) {
            return "Installation location is required."
        }
        if (input.quotationAmount < 0.0 || input.quotationAmount.isNaN() || input.quotationAmount.isInfinite()) {
            return "Quotation amount cannot be negative."
        }
        if (input.currentStage.trim().isEmpty()) {
            return "Project stage is required."
        }
        return null
    }

    suspend fun createCustomer(input: CustomerInput): Result<CustomerEntity> = withContext(Dispatchers.IO) {
        val error = validateCustomer(input)
        if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

        runCatching {
            db.withTransaction {
                val now = System.currentTimeMillis()
                val id = nextFormattedId("CUS")
                val entity = CustomerEntity(
                    id = id,
                    fullName = input.fullName.trim(),
                    primaryPhone = input.primaryPhone.trim(),
                    secondaryPhone = input.secondaryPhone.trim(),
                    email = input.email.trim(),
                    address = input.address.trim(),
                    city = input.city.trim(),
                    postalCode = input.postalCode.trim(),
                    notes = input.notes.trim(),
                    isArchived = false,
                    createdAt = now,
                    updatedAt = now
                )
                customerDao.insertCustomer(entity)
                logActivityInternal(
                    entityType = "CUSTOMER",
                    entityId = id,
                    customerId = id,
                    description = "Customer $id (${entity.fullName}) created.",
                    timestamp = now
                )
                entity
            }
        }
    }

    suspend fun updateCustomer(customerId: String, input: CustomerInput): Result<CustomerEntity> =
        withContext(Dispatchers.IO) {
            val error = validateCustomer(input)
            if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

            runCatching {
                db.withTransaction {
                    val existing = customerDao.getCustomerById(customerId)
                        ?: throw IllegalStateException("Customer $customerId not found.")
                    val now = System.currentTimeMillis()
                    val updated = existing.copy(
                        fullName = input.fullName.trim(),
                        primaryPhone = input.primaryPhone.trim(),
                        secondaryPhone = input.secondaryPhone.trim(),
                        email = input.email.trim(),
                        address = input.address.trim(),
                        city = input.city.trim(),
                        postalCode = input.postalCode.trim(),
                        notes = input.notes.trim(),
                        updatedAt = now
                    )
                    customerDao.updateCustomer(updated)
                    logActivityInternal(
                        entityType = "CUSTOMER",
                        entityId = customerId,
                        customerId = customerId,
                        description = "Customer $customerId (${updated.fullName}) profile updated.",
                        timestamp = now
                    )
                    updated
                }
            }
        }

    suspend fun setCustomerArchived(customerId: String, archived: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                db.withTransaction {
                    val existing = customerDao.getCustomerById(customerId)
                        ?: throw IllegalStateException("Customer $customerId not found.")
                    val now = System.currentTimeMillis()
                    customerDao.updateCustomer(existing.copy(isArchived = archived, updatedAt = now))
                    val action = if (archived) "archived" else "restored from archive"
                    logActivityInternal(
                        entityType = "CUSTOMER",
                        entityId = customerId,
                        customerId = customerId,
                        description = "Customer $customerId (${existing.fullName}) $action.",
                        timestamp = now
                    )
                }
            }
        }

    suspend fun createProject(input: ProjectInput): Result<ProjectEntity> = withContext(Dispatchers.IO) {
        val error = validateProject(input)
        if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

        runCatching {
            db.withTransaction {
                val customer = customerDao.getCustomerById(input.customerId)
                    ?: throw IllegalStateException("Customer ${input.customerId} does not exist.")
                val now = System.currentTimeMillis()
                val id = nextFormattedId("PRJ")
                val effectiveStatus = if (input.currentStage.equals("Subsidy Processing", ignoreCase = true) ||
                    input.currentStage.equals("Completed", ignoreCase = true)
                ) {
                    input.status
                } else {
                    input.status
                }
                val project = ProjectEntity(
                    id = id,
                    customerId = input.customerId,
                    name = input.name.trim(),
                    capacityKw = input.capacityKw,
                    projectType = input.projectType.trim(),
                    installationLocation = input.installationLocation.trim(),
                    consumerNumber = input.consumerNumber.trim(),
                    assignedPerson = input.assignedPerson.trim(),
                    currentStage = input.currentStage.trim(),
                    status = effectiveStatus.name,
                    expectedCompletionDate = input.expectedCompletionDate,
                    quotationAmount = input.quotationAmount,
                    notes = input.notes.trim(),
                    createdAt = now,
                    updatedAt = now
                )
                projectDao.insertProject(project)
                seedChecklistForProjectInternal(id, now)
                customerDao.updateCustomer(customer.copy(updatedAt = now))
                logActivityInternal(
                    entityType = "PROJECT",
                    entityId = id,
                    customerId = customer.id,
                    description = "Project $id (${project.name}, ${project.capacityKw} kW) created for ${customer.fullName} at stage '${project.currentStage}'.",
                    timestamp = now
                )
                project
            }
        }
    }

    private suspend fun seedChecklistForProjectInternal(projectId: String, now: Long) {
        val existing = checklistDao.getChecklistForProject(projectId)
        if (existing.isNotEmpty()) return

        val items = DefaultChecklist.STEPS.mapIndexed { index, stepTitle ->
            ProjectChecklist(
                id = nextFormattedId("CHK"),
                projectId = projectId,
                stepOrder = index + 1,
                title = stepTitle,
                isCompleted = false,
                completedAt = null,
                notes = "",
                updatedAt = now
            )
        }
        checklistDao.insertChecklistItems(items)
    }

    suspend fun ensureProjectChecklistsSeeded(customerId: String) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val now = System.currentTimeMillis()
            val cursor = db.query("SELECT id FROM projects WHERE customerId = ?", arrayOf(customerId))
            val projectIds = mutableListOf<String>()
            cursor.use { c ->
                while (c.moveToNext()) {
                    projectIds.add(c.getString(0))
                }
            }
            for (pid in projectIds) {
                val existing = checklistDao.getChecklistForProject(pid)
                val existingTitles = existing.map { it.title }
                val isLegacyStageChecklist = existingTitles == DefaultStages.STAGES
                if (existing.isEmpty() || isLegacyStageChecklist) {
                    val preservedByTitle = existing.associateBy { it.title.lowercase(Locale.ENGLISH) }
                    if (isLegacyStageChecklist) {
                        checklistDao.deleteChecklistForProject(pid)
                    }
                    val items = DefaultChecklist.STEPS.mapIndexed { idx, stepTitle ->
                        val prev = preservedByTitle[stepTitle.lowercase(Locale.ENGLISH)]
                        ProjectChecklist(
                            id = nextFormattedId("CHK"),
                            projectId = pid,
                            stepOrder = idx + 1,
                            title = stepTitle,
                            isCompleted = prev?.isCompleted ?: false,
                            completedAt = prev?.completedAt,
                            notes = prev?.notes ?: "",
                            updatedAt = now
                        )
                    }
                    checklistDao.insertChecklistItems(items)
                }
            }
        }
    }

    suspend fun toggleChecklistItem(itemId: String, completed: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                db.withTransaction {
                    val item = checklistDao.getChecklistItemById(itemId)
                        ?: throw IllegalStateException("Checklist item $itemId not found.")
                    val project = projectDao.getProjectById(item.projectId)
                    val now = System.currentTimeMillis()
                    checklistDao.updateChecklistItem(
                        item.copy(
                            isCompleted = completed,
                            completedAt = if (completed) now else null,
                            updatedAt = now
                        )
                    )
                    if (project != null) {
                        projectDao.updateProject(project.copy(updatedAt = now))
                        val statusText = if (completed) "completed" else "reopened"
                        logActivityInternal(
                            entityType = "CHECKLIST",
                            entityId = item.id,
                            customerId = project.customerId,
                            description = "Project ${project.id} checklist step '${item.title}' $statusText.",
                            timestamp = now
                        )
                    }
                }
            }
        }

    suspend fun updateChecklistItemNote(itemId: String, note: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                db.withTransaction {
                    val item = checklistDao.getChecklistItemById(itemId)
                        ?: throw IllegalStateException("Checklist item $itemId not found.")
                    val now = System.currentTimeMillis()
                    checklistDao.updateChecklistItem(
                        item.copy(notes = note.trim(), updatedAt = now)
                    )
                }
            }
        }

    suspend fun addCustomChecklistItem(projectId: String, title: String): Result<ProjectChecklist> =
        withContext(Dispatchers.IO) {
            val clean = title.trim()
            if (clean.length < 2) {
                return@withContext Result.failure(IllegalArgumentException("Checklist step title is required."))
            }
            runCatching {
                db.withTransaction {
                    val project = projectDao.getProjectById(projectId)
                        ?: throw IllegalStateException("Project $projectId not found.")
                    val existing = checklistDao.getChecklistForProject(projectId)
                    val nextOrder = (existing.maxOfOrNull { it.stepOrder } ?: 0) + 1
                    val now = System.currentTimeMillis()
                    val item = ProjectChecklist(
                        id = nextFormattedId("CHK"),
                        projectId = projectId,
                        stepOrder = nextOrder,
                        title = clean,
                        isCompleted = false,
                        completedAt = null,
                        notes = "",
                        updatedAt = now
                    )
                    checklistDao.insertChecklistItem(item)
                    logActivityInternal(
                        entityType = "CHECKLIST",
                        entityId = item.id,
                        customerId = project.customerId,
                        description = "Added checklist step '$clean' to ${project.id}.",
                        timestamp = now
                    )
                    item
                }
            }
        }

    fun createPhotoOutputUri(projectId: String): Pair<File, Uri> {
        val photosDir = File(context.filesDir, "project_photos/$projectId").apply { mkdirs() }
        val file = File(photosDir, "IMG_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return file to uri
    }

    suspend fun saveProjectPhoto(
        projectId: String,
        localFile: File,
        localUri: Uri,
        caption: String = ""
    ): Result<ProjectPhoto> = withContext(Dispatchers.IO) {
        if (!localFile.exists() || localFile.length() == 0L) {
            localFile.delete()
            return@withContext Result.failure(IllegalStateException("Captured image file is empty."))
        }
        runCatching {
            db.withTransaction {
                val project = projectDao.getProjectById(projectId)
                    ?: throw IllegalStateException("Project $projectId not found.")
                val customer = customerDao.getCustomerById(project.customerId)
                val now = System.currentTimeMillis()
                val photoId = nextFormattedId("PHO")
                val entity = ProjectPhoto(
                    id = photoId,
                    projectId = projectId,
                    localUri = localUri.toString(),
                    caption = caption.trim(),
                    capturedAt = now
                )
                photoDao.insertPhoto(entity)
                projectDao.updateProject(project.copy(updatedAt = now))
                if (customer != null) {
                    customerDao.updateCustomer(customer.copy(updatedAt = now))
                }
                logActivityInternal(
                    entityType = "PHOTO",
                    entityId = photoId,
                    customerId = project.customerId,
                    description = "Site photo $photoId attached to project ${project.id}.",
                    timestamp = now
                )
                entity
            }
        }
    }

    suspend fun savePickedGalleryPhoto(
        projectId: String,
        sourceUri: Uri
    ): Result<ProjectPhoto> = withContext(Dispatchers.IO) {
        val (destFile, destUri) = createPhotoOutputUri(projectId)
        val copied = runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: throw IllegalStateException("Unable to read selected photo.")
        }
        if (copied.isFailure) {
            destFile.delete()
            return@withContext Result.failure(copied.exceptionOrNull()!!)
        }
        saveProjectPhoto(projectId, destFile, destUri)
    }

    suspend fun deleteProjectPhoto(photoId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val photo = photoDao.getPhotoById(photoId) ?: return@runCatching
            val project = projectDao.getProjectById(photo.projectId)
            db.withTransaction {
                photoDao.deletePhotoById(photoId)
                if (project != null) {
                    logActivityInternal(
                        entityType = "PHOTO",
                        entityId = photoId,
                        customerId = project.customerId,
                        description = "Site photo $photoId removed from project ${project.id}.",
                        timestamp = System.currentTimeMillis()
                    )
                }
            }
            // Delete physical file from internal app storage
            runCatching {
                val uri = Uri.parse(photo.localUri)
                val filename = uri.lastPathSegment
                if (!filename.isNullOrBlank()) {
                    val file = File(context.filesDir, "project_photos/${photo.projectId}/$filename")
                    if (file.exists()) file.delete()
                }
            }
            Unit
        }
    }

    private fun resolvePickedDocumentMeta(uri: Uri): Pair<String, Long> {
        var displayName: String? = null
        var sizeBytes = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        val fallbackName = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "document_${System.currentTimeMillis()}.pdf"
        val cleanName = (displayName ?: fallbackName)
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
            .ifEmpty { fallbackName }
        return cleanName to sizeBytes
    }

    private fun inferDocumentMimeType(uri: Uri, fileName: String): String {
        val resolverType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        if (!resolverType.isNullOrBlank() && resolverType != "application/octet-stream") {
            return resolverType
        }
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.ENGLISH)) {
            "pdf" -> "application/pdf"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            else -> "application/pdf"
        }
    }

    suspend fun savePickedDocuments(
        projectId: String,
        sourceUris: List<Uri>
    ): Result<List<ProjectDocument>> = withContext(Dispatchers.IO) {
        if (sourceUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select at least one document."))
        }
        val docsDir = File(context.filesDir, "project_documents/$projectId").apply { mkdirs() }
        val copiedFiles = mutableListOf<File>()

        val result = runCatching {
            val prepared = sourceUris.mapIndexed { idx, sourceUri ->
                val (displayName, _) = resolvePickedDocumentMeta(sourceUri)
                val mimeType = inferDocumentMimeType(sourceUri, displayName)
                val storedFileName = "${System.currentTimeMillis()}_${idx}_${displayName.replace(" ", "_")}"
                val destFile = File(docsDir, storedFileName)
                context.contentResolver.openInputStream(sourceUri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("Unable to read '$displayName'.")
                if (!destFile.exists() || destFile.length() == 0L) {
                    destFile.delete()
                    throw IllegalStateException("Selected document '$displayName' is empty.")
                }
                copiedFiles.add(destFile)
                val localUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    destFile
                )
                Triple(displayName, mimeType, destFile.length() to localUri.toString())
            }

            db.withTransaction {
                val project = projectDao.getProjectById(projectId)
                    ?: throw IllegalStateException("Project $projectId not found.")
                val customer = customerDao.getCustomerById(project.customerId)
                val now = System.currentTimeMillis()
                val entities = prepared.map { (displayName, mimeType, sizeAndUri) ->
                    val (sizeBytes, localUri) = sizeAndUri
                    ProjectDocument(
                        id = nextFormattedId("DOC"),
                        projectId = projectId,
                        fileName = displayName,
                        mimeType = mimeType,
                        sizeBytes = sizeBytes,
                        localUri = localUri,
                        addedAt = now
                    )
                }
                documentDao.insertDocuments(entities)
                projectDao.updateProject(project.copy(updatedAt = now))
                if (customer != null) {
                    customerDao.updateCustomer(customer.copy(updatedAt = now))
                }
                logActivityInternal(
                    entityType = "DOCUMENT",
                    entityId = entities.first().id,
                    customerId = project.customerId,
                    description = "${entities.size} document(s) attached to project ${project.id}: ${entities.joinToString(", ") { it.fileName }}.",
                    timestamp = now
                )
                entities
            }
        }
        if (result.isFailure) {
            copiedFiles.forEach { file -> runCatching { file.delete() } }
        }
        result
    }

    suspend fun deleteProjectDocument(documentId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val doc = documentDao.getDocumentById(documentId) ?: return@runCatching
            val project = projectDao.getProjectById(doc.projectId)
            db.withTransaction {
                documentDao.deleteDocumentById(documentId)
                if (project != null) {
                    logActivityInternal(
                        entityType = "DOCUMENT",
                        entityId = documentId,
                        customerId = project.customerId,
                        description = "Document '${doc.fileName}' ($documentId) removed from project ${project.id}.",
                        timestamp = System.currentTimeMillis()
                    )
                }
            }
            runCatching {
                val uri = Uri.parse(doc.localUri)
                val filename = uri.lastPathSegment
                if (!filename.isNullOrBlank()) {
                    val file = File(context.filesDir, "project_documents/${doc.projectId}/$filename")
                    if (file.exists()) file.delete()
                }
            }
            Unit
        }
    }

    suspend fun recordQuoteGenerated(
        projectId: String,
        totalQuoteAmount: Double,
        updateProjectQuotation: Boolean,
        consumerNumber: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            db.withTransaction {
                val project = projectDao.getProjectById(projectId)
                    ?: throw IllegalStateException("Project $projectId not found.")
                val customer = customerDao.getCustomerById(project.customerId)
                val now = System.currentTimeMillis()
                val resolvedConsumerNumber = consumerNumber?.trim() ?: project.consumerNumber
                val resolvedQuotation = if (updateProjectQuotation) totalQuoteAmount else project.quotationAmount
                projectDao.updateProject(
                    project.copy(
                        quotationAmount = resolvedQuotation,
                        consumerNumber = resolvedConsumerNumber,
                        updatedAt = now
                    )
                )
                if (customer != null) {
                    customerDao.updateCustomer(customer.copy(updatedAt = now))
                }
                logActivityInternal(
                    entityType = "QUOTE",
                    entityId = projectId,
                    customerId = project.customerId,
                    description = "Offline Quote PDF generated for ${project.name} (Total: ₹${totalQuoteAmount.toLong()}).",
                    timestamp = now
                )
            }
        }
    }

    suspend fun updateProject(projectId: String, input: ProjectInput): Result<ProjectEntity> =
        withContext(Dispatchers.IO) {
            val error = validateProject(input)
            if (error != null) return@withContext Result.failure(IllegalArgumentException(error))

            runCatching {
                db.withTransaction {
                    val existing = projectDao.getProjectById(projectId)
                        ?: throw IllegalStateException("Project $projectId not found.")
                    val customer = customerDao.getCustomerById(existing.customerId)
                        ?: throw IllegalStateException("Parent customer ${existing.customerId} not found.")
                    val now = System.currentTimeMillis()
                    val updated = existing.copy(
                        name = input.name.trim(),
                        capacityKw = input.capacityKw,
                        projectType = input.projectType.trim(),
                        installationLocation = input.installationLocation.trim(),
                        consumerNumber = input.consumerNumber.trim(),
                        assignedPerson = input.assignedPerson.trim(),
                        currentStage = input.currentStage.trim(),
                        status = input.status.name,
                        expectedCompletionDate = input.expectedCompletionDate,
                        quotationAmount = input.quotationAmount,
                        notes = input.notes.trim(),
                        updatedAt = now
                    )
                    projectDao.updateProject(updated)
                    customerDao.updateCustomer(customer.copy(updatedAt = now))
                    if (existing.currentStage != updated.currentStage) {
                        logActivityInternal(
                            entityType = "PROJECT",
                            entityId = projectId,
                            customerId = customer.id,
                            description = "Project $projectId (${updated.name}) stage changed from '${existing.currentStage}' to '${updated.currentStage}'.",
                            timestamp = now
                        )
                    } else {
                        logActivityInternal(
                            entityType = "PROJECT",
                            entityId = projectId,
                            customerId = customer.id,
                            description = "Project $projectId (${updated.name}) details updated.",
                            timestamp = now
                        )
                    }
                    updated
                }
            }
        }

    suspend fun updateProjectStage(
        projectId: String,
        newStage: String,
        newStatus: ProjectStatus? = null,
        stageNote: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val trimmedStage = newStage.trim()
        if (trimmedStage.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Stage cannot be empty."))
        }
        runCatching {
            db.withTransaction {
                val existing = projectDao.getProjectById(projectId)
                    ?: throw IllegalStateException("Project $projectId not found.")
                val customer = customerDao.getCustomerById(existing.customerId)
                val now = System.currentTimeMillis()
                val resolvedStatus = when {
                    newStatus != null -> newStatus.name
                    trimmedStage.equals("Completed", ignoreCase = true) -> ProjectStatus.COMPLETED.name
                    else -> existing.status
                }
                projectDao.updateProject(
                    existing.copy(
                        currentStage = trimmedStage,
                        status = resolvedStatus,
                        updatedAt = now
                    )
                )
                if (customer != null) {
                    customerDao.updateCustomer(customer.copy(updatedAt = now))
                }
                val noteSuffix = if (stageNote.isNotBlank()) " Note: ${stageNote.trim()}" else ""
                val msg = if (existing.currentStage != trimmedStage) {
                    "Project $projectId (${existing.name}) moved from '${existing.currentStage}' to '$trimmedStage'.$noteSuffix"
                } else {
                    "Project $projectId (${existing.name}) status updated to '${ProjectStatus.valueOf(resolvedStatus).label}'.$noteSuffix"
                }
                logActivityInternal(
                    entityType = "PROJECT",
                    entityId = projectId,
                    customerId = existing.customerId,
                    description = msg,
                    timestamp = now
                )
            }
        }
    }

    suspend fun saveSettings(
        businessName: String,
        businessPhone: String,
        businessEmail: String,
        businessAddress: String,
        taxOrGstId: String,
        currencySymbol: String,
        currencyCode: String,
        stages: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (businessName.trim().isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Business name cannot be empty."))
        }
        val cleanStages = stages.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanStages.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("At least 2 project stages are required."))
        }
        val cleanSymbol = currencySymbol.trim().ifEmpty { "₹" }
        val cleanCode = currencyCode.trim().uppercase(Locale.ENGLISH).ifEmpty { "INR" }

        runCatching {
            db.withTransaction {
                val now = System.currentTimeMillis()
                settingsDao.upsertSettings(
                    SettingsEntity(
                        id = 1,
                        businessName = businessName.trim(),
                        businessPhone = businessPhone.trim(),
                        businessEmail = businessEmail.trim(),
                        businessAddress = businessAddress.trim(),
                        taxOrGstId = taxOrGstId.trim(),
                        currencySymbol = cleanSymbol,
                        currencyCode = cleanCode,
                        stagesEncoded = DefaultStages.encodeStages(cleanStages),
                        updatedAt = now
                    )
                )
                logActivityInternal(
                    entityType = "SETTINGS",
                    entityId = "SETTINGS",
                    customerId = null,
                    description = "Business and project stage configuration updated.",
                    timestamp = now
                )
            }
        }
    }

    suspend fun getDatabaseStats(): DatabaseStats = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        val walFile = context.getDatabasePath("${AppDatabase.DATABASE_NAME}-wal")
        val shmFile = context.getDatabasePath("${AppDatabase.DATABASE_NAME}-shm")
        val sizeBytes = listOf(dbFile, walFile, shmFile)
            .filter { it.exists() }
            .sumOf { it.length() }

        DatabaseStats(
            customerCount = customerDao.countCustomers(),
            projectCount = projectDao.countProjects(),
            checklistCount = checklistDao.countChecklistItems(),
            documentCount = documentDao.countDocuments(),
            photoCount = photoDao.countPhotos(),
            activityCount = activityDao.countActivities(),
            databaseSizeBytes = sizeBytes
        )
    }

    suspend fun resetAllApplicationData(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            db.withTransaction {
                documentDao.deleteAllDocuments()
                photoDao.deleteAllPhotos()
                checklistDao.deleteAllChecklistItems()
                projectDao.deleteAllProjects()
                customerDao.deleteAllCustomers()
                activityDao.deleteAllActivities()
                counterDao.deleteAllCounters()
                settingsDao.upsertSettings(SettingsEntity())
            }
            File(context.filesDir, "project_documents").deleteRecursively()
            File(context.filesDir, "project_photos").deleteRecursively()
            File(context.filesDir, "quotes").deleteRecursively()
            File(context.filesDir, "backups").deleteRecursively()
            preferencesStore.resetDashboardPreferences()
        }
    }

    suspend fun exportBackupToUri(targetUri: Uri): Result<BackupSummary> =
        backupManager.exportBackupToUri(targetUri)

    suspend fun createShareableBackupZip(): Result<Pair<Uri, BackupSummary>> =
        backupManager.createShareableBackupZip()

    suspend fun importBackupFromUri(sourceUri: Uri): Result<BackupSummary> =
        backupManager.importBackupFromUri(sourceUri)

    suspend fun setDashboardProjectFilter(filter: DashboardProjectFilter) {
        preferencesStore.saveProjectFilter(filter)
    }

    suspend fun setDashboardTimeFilter(filter: DashboardTimeFilter) {
        preferencesStore.saveTimeFilter(filter)
    }

    suspend fun toggleDashboardSection(sectionId: DashboardSectionId) {
        preferencesStore.toggleSectionVisibility(sectionId)
    }

    suspend fun moveDashboardSection(sectionId: DashboardSectionId, moveUp: Boolean, currentOrder: List<DashboardSectionId>) {
        val mutable = currentOrder.toMutableList()
        val index = mutable.indexOf(sectionId)
        if (index == -1) return
        val targetIndex = if (moveUp) index - 1 else index + 1
        if (targetIndex !in mutable.indices) return
        mutable[index] = mutable[targetIndex]
        mutable[targetIndex] = sectionId
        preferencesStore.saveSectionOrder(mutable)
    }
}
