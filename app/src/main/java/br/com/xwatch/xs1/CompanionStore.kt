package br.com.xwatch.xs1

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Private on-device database. No export of addresses or health records by default. */
class CompanionStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "companion.db", null, 1) {
    data class Snapshot(val capturedAt: Long, val steps: Long, val meters: Long, val heartRate: Int?)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE paired (address TEXT PRIMARY KEY, confirmed_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE settings (address TEXT NOT NULL, kind TEXT NOT NULL, enabled INTEGER NOT NULL, interval_sec INTEGER NOT NULL, result TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(address,kind))")
        db.execSQL("CREATE TABLE snapshots (address TEXT NOT NULL, captured_at INTEGER NOT NULL, steps INTEGER NOT NULL, meters INTEGER NOT NULL, hr INTEGER, PRIMARY KEY(address,captured_at))")
        db.execSQL("CREATE TABLE sync_offsets (address TEXT NOT NULL, type INTEGER NOT NULL, offset_bytes INTEGER NOT NULL CHECK(offset_bytes >= 0), PRIMARY KEY(address,type))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        error("Migration not defined: $oldVersion to $newVersion")
    }
    fun confirmPair(address: String) {
        writableDatabase.insertWithOnConflict("paired", null, ContentValues().apply {
            put("address", address); put("confirmed_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun lastPair(): String? = readableDatabase.rawQuery("SELECT address FROM paired ORDER BY confirmed_at DESC LIMIT 1", null).use {
        if (it.moveToFirst()) it.getString(0) else null
    }
    fun forgetPair(address: String) {
        writableDatabase.delete("paired", "address=?", arrayOf(address))
    }
    fun recordSetting(address: String, request: IdoSettingsProtocol.Request, result: String) {
        writableDatabase.insertWithOnConflict("settings", null, ContentValues().apply {
            put("address", address); put("kind", request.kind.name); put("enabled", if (request.enabled) 1 else 0)
            put("interval_sec", request.interval); put("result", result); put("updated_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun saveSnapshot(address: String, time: Long, data: IdoQueries.LiveData) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insertWithOnConflict("snapshots", null, ContentValues().apply {
                put("address", address); put("captured_at", time); put("steps", data.steps); put("meters", data.meters)
                if (data.lastHeartRate == null) putNull("hr") else put("hr", data.lastHeartRate)
            }, SQLiteDatabase.CONFLICT_IGNORE)
            // Retain at most 1000 observations per device.
            db.execSQL("DELETE FROM snapshots WHERE address=? AND captured_at NOT IN (SELECT captured_at FROM snapshots WHERE address=? ORDER BY captured_at DESC LIMIT 1000)", arrayOf(address,address))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
    fun snapshots(address: String): List<Snapshot> =
        readableDatabase.rawQuery("SELECT captured_at,steps,meters,hr FROM snapshots WHERE address=? ORDER BY captured_at DESC LIMIT 14", arrayOf(address)).use { c ->
            buildList { while (c.moveToNext()) add(Snapshot(c.getLong(0), c.getLong(1), c.getLong(2), if (c.isNull(3)) null else c.getInt(3))) }
        }
    fun offsets(address: String): Map<Int, Long> =
        readableDatabase.rawQuery("SELECT type,offset_bytes FROM sync_offsets WHERE address=?", arrayOf(address)).use { c ->
            buildMap { while (c.moveToNext()) put(c.getInt(0), c.getLong(1)) }
        }
    fun clearHistory(address: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("snapshots", "address=?", arrayOf(address))
            db.delete("sync_offsets", "address=?", arrayOf(address))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }
}
