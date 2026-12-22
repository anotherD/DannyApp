package com.walkon.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object DatabaseMigrations {
    val MIGRATION_10_11 = object : Migration(10, 11) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE tournament_matches ADD COLUMN duration_millis INTEGER NOT NULL DEFAULT 0")
        }
    }

    val MIGRATION_11_12 = object : Migration(11, 12) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE match_player_stats ADD COLUMN points_first_9 INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE match_player_stats ADD COLUMN darts_first_9 INTEGER NOT NULL DEFAULT 0")
        }
    }

    val ALL_MIGRATIONS = arrayOf(
        MIGRATION_10_11,
        MIGRATION_11_12,
    )
}
