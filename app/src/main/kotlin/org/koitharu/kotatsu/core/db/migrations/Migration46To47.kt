package org.koitharu.kotatsu.core.db.migrations

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds `cf_overlay_mode`: the per-manga blend mode of the colour overlay. */
class Migration46To47 : Migration(46, 47) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE preferences ADD COLUMN `cf_overlay_mode` INTEGER NOT NULL DEFAULT 0")
    }
}
