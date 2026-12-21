package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds `cf_line_thin`: the per-manga line thinning filter, the opposite of line darkening. */
class Migration45To46 : Migration(45, 46) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE preferences ADD COLUMN `cf_line_thin` INTEGER NOT NULL DEFAULT 0")
    }
}
