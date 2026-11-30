package app.kompaktfit.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RunEntity::class,
        TrackPointEntity::class,
        ManualLapEntity::class,
        OfflineMapRegionEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun runDao(): RunDao
    abstract fun offlineMapDao(): OfflineMapDao

    companion object {
        fun create(context: Context): AppDatabase = Room.databaseBuilder(
            context.applicationContext,
            AppDatabase::class.java,
            "kompakt-fit.db",
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE runs ADD COLUMN activityType TEXT NOT NULL DEFAULT 'ROAD_RUN'",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS manual_laps (
                        runId INTEGER NOT NULL,
                        lapIndex INTEGER NOT NULL,
                        timestampMillis INTEGER NOT NULL,
                        elapsedMillis INTEGER NOT NULL,
                        movingMillis INTEGER NOT NULL,
                        distanceMeters REAL NOT NULL,
                        PRIMARY KEY(runId, lapIndex),
                        FOREIGN KEY(runId) REFERENCES runs(id) ON DELETE CASCADE
                    )
                    """.trimIndent(),
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_manual_laps_runId ON manual_laps(runId)")
            }

        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE runs ADD COLUMN name TEXT")
                db.execSQL("ALTER TABLE runs ADD COLUMN notes TEXT")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS offline_map_regions (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        name TEXT NOT NULL,
                        tileSource TEXT NOT NULL,
                        north REAL NOT NULL,
                        south REAL NOT NULL,
                        west REAL NOT NULL,
                        east REAL NOT NULL,
                        zoomMin INTEGER NOT NULL,
                        zoomMax INTEGER NOT NULL,
                        tileCount INTEGER NOT NULL,
                        createdAtMillis INTEGER NOT NULL,
                        refreshedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
