package com.example.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.example.data.local.ActivityLogEntity
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.PreferencesStore
import com.example.data.local.ProjectChecklist
import com.example.data.local.ProjectDocument
import com.example.data.local.ProjectEntity
import com.example.data.local.SequenceCounterEntity
import com.example.data.local.SettingsEntity
import com.example.data.model.DashboardPreferences
import com.example.data.model.DashboardProjectFilter
import com.example.data.model.DashboardSectionId
import com.example.data.model.DashboardTimeFilter
import com.example.data.model.DefaultStages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class BackupSummary(
    val customerCount: Int = 0,
    val projectCount: Int = 0,
    val checklistCount: Int = 0,
    val documentCount: Int = 0,
    val activityCount: Int = 0
)

class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val preferencesStore: PreferencesStore
) {
    private val customerDao = db.customerDao()
    private val projectDao = db.projectDao()
    private val checklistDao = db.projectChecklistDao()
    private val documentDao = db.projectDocumentDao()
    private val photoDao = db.projectPhotoDao()
    private val activityDao = db.activityLogDao()
    private val counterDao = db.sequenceCounterDao()
    private val settingsDao = db.settingsDao()

    companion object {
        private const val BACKUP_FORMAT_VERSION = 1
        private const val MANIFEST_ENTRY_NAME = "backup.json"
        private const val DOCS_PREFIX = "documents/"
    }

    suspend fun exportBackupToUri(targetUri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = collectBackupPayload()
            context.contentResolver.openOutputStream(targetUri)?.use { stream ->
                writeZipArchive(stream, payload)
            } ?: throw IllegalStateException("Unable to open destination file for writing.")
            payload.summary
        }
    }

    suspend fun createShareableBackupZip(): Result<Pair<Uri, BackupSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = collectBackupPayload()
            val backupsDir = File(context.filesDir, "backups").apply { mkdirs() }
            // Keep only the latest generated shareable backup to avoid cluttering storage
            backupsDir.listFiles()?.forEach { old -> runCatching { old.delete() } }
            val zipFile = File(backupsDir, "SolarDesk_Backup_${System.currentTimeMillis()}.zip")
            zipFile.outputStream().use { stream ->
                writeZipArchive(stream, payload)
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                zipFile
            )
            uri to payload.summary
        }
    }

    suspend fun importBackupFromUri(sourceUri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        val stagingDir = File(context.cacheDir, "restore_staging_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            runCatching {
                var manifestJsonText: String? = null
                val stagedDocsDir = File(stagingDir, "documents").apply { mkdirs() }
                val stagedDocsCanonical = stagedDocsDir.canonicalPath + File.separator

                context.contentResolver.openInputStream(sourceUri)?.use { rawInput ->
                    ZipInputStream(BufferedInputStream(rawInput)).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            if (!entry.isDirectory) {
                                when {
                                    entry.name == MANIFEST_ENTRY_NAME -> {
                                        manifestJsonText = zis.readBytes().toString(Charsets.UTF_8)
                                    }
                                    entry.name.startsWith(DOCS_PREFIX) -> {
                                        val relPath = entry.name.removePrefix(DOCS_PREFIX)
                                        val destFile = File(stagedDocsDir, relPath)
                                        if (!destFile.canonicalPath.startsWith(stagedDocsCanonical)) {
                                            throw SecurityException("Invalid backup archive entry path.")
                                        }
                                        destFile.parentFile?.mkdirs()
                                        destFile.outputStream().use { out ->
                                            zis.copyTo(out)
                                        }
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                } ?: throw IllegalStateException("Unable to read selected backup file.")

                val rawJson = manifestJsonText
                    ?: throw IllegalArgumentException("Invalid backup file: missing backup.json.")
                val parsed = parseBackupJson(JSONObject(rawJson))

                // Move/copy staged document files into internal app storage and refresh FileProvider URIs
                val liveDocsRoot = File(context.filesDir, "project_documents")
                val backupOldDocs = File(stagingDir, "old_docs_backup")
                if (liveDocsRoot.exists()) {
                    liveDocsRoot.copyRecursively(backupOldDocs, overwrite = true)
                }

                try {
                    liveDocsRoot.deleteRecursively()
                    liveDocsRoot.mkdirs()

                    val restoredDocuments = parsed.documents.map { doc ->
                        val stagedFile = File(stagedDocsDir, "${doc.projectId}/${doc.storedFileName}")
                        val destFile = File(liveDocsRoot, "${doc.projectId}/${doc.storedFileName}")
                        destFile.parentFile?.mkdirs()
                        if (stagedFile.exists() && stagedFile.isFile) {
                            stagedFile.copyTo(destFile, overwrite = true)
                        }
                        val refreshedUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            destFile
                        )
                        ProjectDocument(
                            id = doc.id,
                            projectId = doc.projectId,
                            fileName = doc.fileName,
                            mimeType = doc.mimeType,
                            sizeBytes = if (destFile.exists()) destFile.length() else doc.sizeBytes,
                            localUri = refreshedUri.toString(),
                            addedAt = doc.addedAt
                        )
                    }

                    db.withTransaction {
                        documentDao.deleteAllDocuments()
                        photoDao.deleteAllPhotos()
                        checklistDao.deleteAllChecklistItems()
                        projectDao.deleteAllProjects()
                        customerDao.deleteAllCustomers()
                        activityDao.deleteAllActivities()
                        counterDao.deleteAllCounters()

                        if (parsed.customers.isNotEmpty()) {
                            customerDao.insertCustomers(parsed.customers)
                        }
                        if (parsed.projects.isNotEmpty()) {
                            projectDao.insertProjects(parsed.projects)
                        }
                        if (parsed.checklists.isNotEmpty()) {
                            checklistDao.insertChecklistItems(parsed.checklists)
                        }
                        if (restoredDocuments.isNotEmpty()) {
                            documentDao.insertDocuments(restoredDocuments)
                        }
                        if (parsed.activities.isNotEmpty()) {
                            activityDao.insertActivities(parsed.activities)
                        }
                        if (parsed.counters.isNotEmpty()) {
                            counterDao.insertCounters(parsed.counters)
                        }
                        settingsDao.upsertSettings(parsed.settings)
                    }

                    preferencesStore.restoreDashboardPreferences(parsed.dashboardPreferences)

                    BackupSummary(
                        customerCount = parsed.customers.size,
                        projectCount = parsed.projects.size,
                        checklistCount = parsed.checklists.size,
                        documentCount = restoredDocuments.size,
                        activityCount = parsed.activities.size
                    )
                } catch (e: Exception) {
                    // Roll back physical documents if DB restore failed
                    liveDocsRoot.deleteRecursively()
                    if (backupOldDocs.exists()) {
                        backupOldDocs.copyRecursively(liveDocsRoot, overwrite = true)
                    }
                    throw e
                }
            }
        } finally {
            stagingDir.deleteRecursively()
        }
    }

    private data class ExportPayload(
        val jsonText: String,
        val documentFiles: List<Pair<String, File>>,
        val summary: BackupSummary
    )

    private data class RestoredDocMeta(
        val id: String,
        val projectId: String,
        val fileName: String,
        val mimeType: String,
        val sizeBytes: Long,
        val storedFileName: String,
        val addedAt: Long
    )

    private data class ParsedBackupData(
        val customers: List<CustomerEntity>,
        val projects: List<ProjectEntity>,
        val checklists: List<ProjectChecklist>,
        val documents: List<RestoredDocMeta>,
        val activities: List<ActivityLogEntity>,
        val counters: List<SequenceCounterEntity>,
        val settings: SettingsEntity,
        val dashboardPreferences: DashboardPreferences
    )

    private suspend fun collectBackupPayload(): ExportPayload {
        val customers = customerDao.getAllCustomers()
        val projects = projectDao.getAllProjects()
        val checklists = checklistDao.getAllChecklistItems()
        val documents = documentDao.getAllDocuments()
        val activities = activityDao.getAllActivities()
        val counters = counterDao.getAllCounters()
        val settings = settingsDao.getSettings() ?: SettingsEntity()
        val dashboardPrefs = preferencesStore.getDashboardPreferencesSnapshot()

        val docFiles = mutableListOf<Pair<String, File>>()
        val docsJsonArray = JSONArray()
        documents.forEach { doc ->
            val storedFileName = Uri.parse(doc.localUri).lastPathSegment
                ?.takeIf { it.isNotBlank() }
                ?: "${doc.id}_${doc.fileName.replace(" ", "_")}"
            val diskFile = File(context.filesDir, "project_documents/${doc.projectId}/$storedFileName")
            if (diskFile.exists() && diskFile.isFile) {
                docFiles.add("$DOCS_PREFIX${doc.projectId}/$storedFileName" to diskFile)
            }
            docsJsonArray.put(
                JSONObject().apply {
                    put("id", doc.id)
                    put("projectId", doc.projectId)
                    put("fileName", doc.fileName)
                    put("mimeType", doc.mimeType)
                    put("sizeBytes", doc.sizeBytes)
                    put("storedFileName", storedFileName)
                    put("addedAt", doc.addedAt)
                }
            )
        }

        val root = JSONObject().apply {
            put("formatVersion", BACKUP_FORMAT_VERSION)
            put("exportedAt", System.currentTimeMillis())
            put("customers", JSONArray().apply {
                customers.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("fullName", c.fullName)
                        put("primaryPhone", c.primaryPhone)
                        put("secondaryPhone", c.secondaryPhone)
                        put("email", c.email)
                        put("address", c.address)
                        put("city", c.city)
                        put("postalCode", c.postalCode)
                        put("notes", c.notes)
                        put("isArchived", c.isArchived)
                        put("createdAt", c.createdAt)
                        put("updatedAt", c.updatedAt)
                    })
                }
            })
            put("projects", JSONArray().apply {
                projects.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("customerId", p.customerId)
                        put("name", p.name)
                        put("capacityKw", p.capacityKw)
                        put("projectType", p.projectType)
                        put("installationLocation", p.installationLocation)
                        put("consumerNumber", p.consumerNumber)
                        put("assignedPerson", p.assignedPerson)
                        put("currentStage", p.currentStage)
                        put("status", p.status)
                        if (p.expectedCompletionDate != null) {
                            put("expectedCompletionDate", p.expectedCompletionDate)
                        } else {
                            put("expectedCompletionDate", JSONObject.NULL)
                        }
                        put("quotationAmount", p.quotationAmount)
                        put("notes", p.notes)
                        put("createdAt", p.createdAt)
                        put("updatedAt", p.updatedAt)
                    })
                }
            })
            put("checklists", JSONArray().apply {
                checklists.forEach { chk ->
                    put(JSONObject().apply {
                        put("id", chk.id)
                        put("projectId", chk.projectId)
                        put("stepOrder", chk.stepOrder)
                        put("title", chk.title)
                        put("isCompleted", chk.isCompleted)
                        if (chk.completedAt != null) {
                            put("completedAt", chk.completedAt)
                        } else {
                            put("completedAt", JSONObject.NULL)
                        }
                        put("notes", chk.notes)
                        put("updatedAt", chk.updatedAt)
                    })
                }
            })
            put("documents", docsJsonArray)
            put("activities", JSONArray().apply {
                activities.forEach { act ->
                    put(JSONObject().apply {
                        put("id", act.id)
                        put("entityType", act.entityType)
                        put("entityId", act.entityId)
                        if (act.customerId != null) {
                            put("customerId", act.customerId)
                        } else {
                            put("customerId", JSONObject.NULL)
                        }
                        put("description", act.description)
                        put("timestamp", act.timestamp)
                    })
                }
            })
            put("counters", JSONArray().apply {
                counters.forEach { ctr ->
                    put(JSONObject().apply {
                        put("prefix", ctr.prefix)
                        put("nextValue", ctr.nextValue)
                    })
                }
            })
            put("settings", JSONObject().apply {
                put("businessName", settings.businessName)
                put("businessPhone", settings.businessPhone)
                put("businessEmail", settings.businessEmail)
                put("businessAddress", settings.businessAddress)
                put("taxOrGstId", settings.taxOrGstId)
                put("currencySymbol", settings.currencySymbol)
                put("currencyCode", settings.currencyCode)
                put("stagesEncoded", settings.stagesEncoded)
                put("updatedAt", settings.updatedAt)
            })
            put("dashboardPreferences", JSONObject().apply {
                put("sectionOrder", JSONArray(dashboardPrefs.sectionOrder.map { it.name }))
                put("hiddenSections", JSONArray(dashboardPrefs.hiddenSections.map { it.name }))
                put("projectFilter", dashboardPrefs.projectFilter.name)
                put("timeFilter", dashboardPrefs.timeFilter.name)
            })
        }

        return ExportPayload(
            jsonText = root.toString(2),
            documentFiles = docFiles,
            summary = BackupSummary(
                customerCount = customers.size,
                projectCount = projects.size,
                checklistCount = checklists.size,
                documentCount = documents.size,
                activityCount = activities.size
            )
        )
    }

    private fun writeZipArchive(outputStream: OutputStream, payload: ExportPayload) {
        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            zos.putNextEntry(ZipEntry(MANIFEST_ENTRY_NAME))
            zos.write(payload.jsonText.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            val seenEntries = mutableSetOf<String>()
            payload.documentFiles.forEach { (entryPath, file) ->
                if (seenEntries.add(entryPath)) {
                    zos.putNextEntry(ZipEntry(entryPath))
                    file.inputStream().use { input ->
                        input.copyTo(zos)
                    }
                    zos.closeEntry()
                }
            }
        }
    }

    private fun parseBackupJson(root: JSONObject): ParsedBackupData {
        val version = root.optInt("formatVersion", -1)
        if (version != BACKUP_FORMAT_VERSION) {
            throw IllegalArgumentException("Unsupported backup version ($version).")
        }

        val customers = mutableListOf<CustomerEntity>()
        val customersJson = root.optJSONArray("customers") ?: JSONArray()
        for (i in 0 until customersJson.length()) {
            val obj = customersJson.getJSONObject(i)
            customers.add(
                CustomerEntity(
                    id = obj.getString("id"),
                    fullName = obj.getString("fullName"),
                    primaryPhone = obj.getString("primaryPhone"),
                    secondaryPhone = obj.optString("secondaryPhone", ""),
                    email = obj.optString("email", ""),
                    address = obj.optString("address", ""),
                    city = obj.optString("city", ""),
                    postalCode = obj.optString("postalCode", ""),
                    notes = obj.optString("notes", ""),
                    isArchived = obj.optBoolean("isArchived", false),
                    createdAt = obj.getLong("createdAt"),
                    updatedAt = obj.getLong("updatedAt")
                )
            )
        }

        val projects = mutableListOf<ProjectEntity>()
        val projectsJson = root.optJSONArray("projects") ?: JSONArray()
        for (i in 0 until projectsJson.length()) {
            val obj = projectsJson.getJSONObject(i)
            projects.add(
                ProjectEntity(
                    id = obj.getString("id"),
                    customerId = obj.getString("customerId"),
                    name = obj.getString("name"),
                    capacityKw = obj.getDouble("capacityKw"),
                    projectType = obj.getString("projectType"),
                    installationLocation = obj.getString("installationLocation"),
                    consumerNumber = obj.optString("consumerNumber", ""),
                    assignedPerson = obj.optString("assignedPerson", ""),
                    currentStage = obj.getString("currentStage"),
                    status = obj.getString("status"),
                    expectedCompletionDate = if (obj.isNull("expectedCompletionDate")) null else obj.optLong("expectedCompletionDate"),
                    quotationAmount = obj.optDouble("quotationAmount", 0.0),
                    notes = obj.optString("notes", ""),
                    createdAt = obj.getLong("createdAt"),
                    updatedAt = obj.getLong("updatedAt")
                )
            )
        }

        val checklists = mutableListOf<ProjectChecklist>()
        val checklistsJson = root.optJSONArray("checklists") ?: JSONArray()
        for (i in 0 until checklistsJson.length()) {
            val obj = checklistsJson.getJSONObject(i)
            checklists.add(
                ProjectChecklist(
                    id = obj.getString("id"),
                    projectId = obj.getString("projectId"),
                    stepOrder = obj.getInt("stepOrder"),
                    title = obj.getString("title"),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    completedAt = if (obj.isNull("completedAt")) null else obj.optLong("completedAt"),
                    notes = obj.optString("notes", ""),
                    updatedAt = obj.getLong("updatedAt")
                )
            )
        }

        val documents = mutableListOf<RestoredDocMeta>()
        val docsJson = root.optJSONArray("documents") ?: JSONArray()
        for (i in 0 until docsJson.length()) {
            val obj = docsJson.getJSONObject(i)
            documents.add(
                RestoredDocMeta(
                    id = obj.getString("id"),
                    projectId = obj.getString("projectId"),
                    fileName = obj.getString("fileName"),
                    mimeType = obj.optString("mimeType", "application/pdf"),
                    sizeBytes = obj.optLong("sizeBytes", 0L),
                    storedFileName = obj.getString("storedFileName"),
                    addedAt = obj.getLong("addedAt")
                )
            )
        }

        val activities = mutableListOf<ActivityLogEntity>()
        val actJson = root.optJSONArray("activities") ?: JSONArray()
        for (i in 0 until actJson.length()) {
            val obj = actJson.getJSONObject(i)
            activities.add(
                ActivityLogEntity(
                    id = obj.getString("id"),
                    entityType = obj.getString("entityType"),
                    entityId = obj.getString("entityId"),
                    customerId = if (obj.isNull("customerId")) null else obj.optString("customerId"),
                    description = obj.getString("description"),
                    timestamp = obj.getLong("timestamp")
                )
            )
        }

        val counters = mutableListOf<SequenceCounterEntity>()
        val ctrJson = root.optJSONArray("counters") ?: JSONArray()
        for (i in 0 until ctrJson.length()) {
            val obj = ctrJson.getJSONObject(i)
            counters.add(
                SequenceCounterEntity(
                    prefix = obj.getString("prefix"),
                    nextValue = obj.getInt("nextValue")
                )
            )
        }

        val settingsObj = root.optJSONObject("settings")
        val settings = if (settingsObj != null) {
            val rawBusiness = settingsObj.optString("businessName", "Solar Consultations")
            val businessName = if (rawBusiness.equals("Solar Consultancy", ignoreCase = true)) {
                "Solar Consultations"
            } else {
                rawBusiness
            }
            SettingsEntity(
                id = 1,
                businessName = businessName,
                businessPhone = settingsObj.optString("businessPhone", ""),
                businessEmail = settingsObj.optString("businessEmail", ""),
                businessAddress = settingsObj.optString("businessAddress", ""),
                taxOrGstId = settingsObj.optString("taxOrGstId", ""),
                currencySymbol = settingsObj.optString("currencySymbol", "₹"),
                currencyCode = settingsObj.optString("currencyCode", "INR"),
                stagesEncoded = settingsObj.optString(
                    "stagesEncoded",
                    DefaultStages.encodeStages(DefaultStages.STAGES)
                ),
                updatedAt = settingsObj.optLong("updatedAt", System.currentTimeMillis())
            )
        } else {
            SettingsEntity()
        }

        val prefsObj = root.optJSONObject("dashboardPreferences")
        val dashboardPrefs = if (prefsObj != null) {
            val orderArr = prefsObj.optJSONArray("sectionOrder") ?: JSONArray()
            val parsedOrder = (0 until orderArr.length())
                .mapNotNull { idx -> DashboardSectionId.entries.find { it.name == orderArr.optString(idx) } }
            val hiddenArr = prefsObj.optJSONArray("hiddenSections") ?: JSONArray()
            val parsedHidden = (0 until hiddenArr.length())
                .mapNotNull { idx -> DashboardSectionId.entries.find { it.name == hiddenArr.optString(idx) } }
                .toSet()
            val projFilter = DashboardProjectFilter.entries.find {
                it.name == prefsObj.optString("projectFilter")
            } ?: DashboardProjectFilter.ACTIVE
            val timeFilter = DashboardTimeFilter.entries.find {
                it.name == prefsObj.optString("timeFilter")
            } ?: DashboardTimeFilter.ALL_TIME

            DashboardPreferences(
                sectionOrder = (parsedOrder + DashboardSectionId.entries).distinct(),
                hiddenSections = parsedHidden,
                projectFilter = projFilter,
                timeFilter = timeFilter
            )
        } else {
            DashboardPreferences()
        }

        return ParsedBackupData(
            customers = customers,
            projects = projects,
            checklists = checklists,
            documents = documents,
            activities = activities,
            counters = counters,
            settings = settings,
            dashboardPreferences = dashboardPrefs
        )
    }
}
