package com.example.sudosleep.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.sudosleep.data.local.dao.AcademicEventDao
import com.example.sudosleep.data.local.dao.GradeDao
import com.example.sudosleep.data.local.dao.RequirementDao
import com.example.sudosleep.data.local.dao.SubjectDao
import com.example.sudosleep.data.local.dao.TimetableDao
import com.example.sudosleep.data.local.entity.AcademicEventEntity
import com.example.sudosleep.data.local.entity.ActivityRequirementEntity
import com.example.sudosleep.data.local.entity.GradeEntity
import com.example.sudosleep.data.local.entity.SubjectEntity
import com.example.sudosleep.data.local.entity.TimetableEntryEntity

@Database(
    entities = [
        SubjectEntity::class,
        ActivityRequirementEntity::class,
        TimetableEntryEntity::class,
        GradeEntity::class,
        AcademicEventEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun subjectDao(): SubjectDao
    abstract fun requirementDao(): RequirementDao
    abstract fun timetableDao(): TimetableDao
    abstract fun gradeDao(): GradeDao
    abstract fun academicEventDao(): AcademicEventDao

    companion object {
        const val LOCAL_DB_NAME = "sudosleep_database"
        const val ACCOUNT_CACHE_DB_NAME = "sudosleep_account_cache"

        /**
         * Preserves existing local-only data from schema v2 while adding week range,
         * parity, and multi-week cancellation columns to timetable_entries.
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE timetable_entries ADD COLUMN weekFrom INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE timetable_entries ADD COLUMN weekTo INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE timetable_entries ADD COLUMN weekParity TEXT NOT NULL DEFAULT 'ALL'")
                db.execSQL("ALTER TABLE timetable_entries ADD COLUMN canceledIsoWeeksCsv TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    "UPDATE timetable_entries " +
                        "SET canceledIsoWeeksCsv = CAST(canceledWeekEpochId AS TEXT) " +
                        "WHERE canceledWeekEpochId IS NOT NULL"
                )
            }
        }

        @Volatile
        private var LOCAL_INSTANCE: AppDatabase? = null

        @Volatile
        private var ACCOUNT_CACHE_INSTANCE: AppDatabase? = null

        /**
         * Local-only database ("sudosleep_database").
         * Never cleared on sign-out or account switch, and migrated non-destructively so
         * existing local user data is preserved across upgrades.
         */
        fun getLocalInstance(context: Context): AppDatabase {
            return LOCAL_INSTANCE ?: synchronized(this) {
                LOCAL_INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    LOCAL_DB_NAME
                )
                    .addMigrations(MIGRATION_2_3)
                    .build()
                    .also { LOCAL_INSTANCE = it }
            }
        }

        /**
         * Signed-in account cache database ("sudosleep_account_cache").
         * Completely isolated from local-only data and wiped on logout / account switch / session expiry.
         */
        fun getAccountCacheInstance(context: Context): AppDatabase {
            return ACCOUNT_CACHE_INSTANCE ?: synchronized(this) {
                ACCOUNT_CACHE_INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    ACCOUNT_CACHE_DB_NAME
                )
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { ACCOUNT_CACHE_INSTANCE = it }
            }
        }

        fun getInstance(context: Context): AppDatabase = getLocalInstance(context)
    }
}
