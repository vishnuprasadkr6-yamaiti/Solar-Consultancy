package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        CustomerEntity::class,
        ProjectEntity::class,
        ProjectChecklist::class,
        ProjectPhoto::class,
        ProjectDocument::class,
        ActivityLogEntity::class,
        SequenceCounterEntity::class,
        SettingsEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun customerDao(): CustomerDao
    abstract fun projectDao(): ProjectDao
    abstract fun projectChecklistDao(): ProjectChecklistDao
    abstract fun projectPhotoDao(): ProjectPhotoDao
    abstract fun projectDocumentDao(): ProjectDocumentDao
    abstract fun activityLogDao(): ActivityLogDao
    abstract fun sequenceCounterDao(): SequenceCounterDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        const val DATABASE_NAME = "solardesk_local.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_checklist` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `stepOrder` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `isCompleted` INTEGER NOT NULL,
                        `completedAt` INTEGER,
                        `notes` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_checklist_projectId` ON `project_checklist` (`projectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_checklist_isCompleted` ON `project_checklist` (`isCompleted`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_photos` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `localUri` TEXT NOT NULL,
                        `caption` TEXT NOT NULL,
                        `capturedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_photos_projectId` ON `project_photos` (`projectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_photos_capturedAt` ON `project_photos` (`capturedAt`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `project_documents` (
                        `id` TEXT NOT NULL,
                        `projectId` TEXT NOT NULL,
                        `fileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `sizeBytes` INTEGER NOT NULL,
                        `localUri` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_documents_projectId` ON `project_documents` (`projectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_documents_addedAt` ON `project_documents` (`addedAt`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `projects` ADD COLUMN `consumerNumber` TEXT NOT NULL DEFAULT ''")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
