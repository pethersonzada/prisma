package br.com.xwatch.xs1

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Private on-device database. No export of addresses or health records by default. */
class CompanionStore(context: Context) : SQLiteOpenHelper(context.applicationContext, "companion.db", null, 4) {
    data class Snapshot(val capturedAt: Long, val steps: Long, val meters: Long, val heartRate: Int?)
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE paired (address TEXT PRIMARY KEY, confirmed_at INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE settings (address TEXT NOT NULL, kind TEXT NOT NULL, enabled INTEGER NOT NULL, interval_sec INTEGER NOT NULL, result TEXT NOT NULL, updated_at INTEGER NOT NULL, PRIMARY KEY(address,kind))")
        db.execSQL("CREATE TABLE snapshots (address TEXT NOT NULL, captured_at INTEGER NOT NULL, steps INTEGER NOT NULL, meters INTEGER NOT NULL, hr INTEGER, PRIMARY KEY(address,captured_at))")
        db.execSQL("CREATE TABLE sync_offsets (address TEXT NOT NULL, type INTEGER NOT NULL, offset_bytes INTEGER NOT NULL CHECK(offset_bytes >= 0), PRIMARY KEY(address,type))")
        addProductTables(db)
        addSportTable(db)
        addValidationTable(db)
    }
    private fun addProductTables(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS alarms (slot INTEGER PRIMARY KEY, label TEXT NOT NULL, hour INTEGER NOT NULL, minute INTEGER NOT NULL, days INTEGER NOT NULL, enabled INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS faces (id TEXT PRIMARY KEY, name TEXT NOT NULL, favorite INTEGER NOT NULL, ratio INTEGER NOT NULL, position INTEGER NOT NULL, heavy INTEGER NOT NULL, color INTEGER NOT NULL, scrim INTEGER NOT NULL, complications INTEGER NOT NULL, zoom REAL NOT NULL, pan_x REAL NOT NULL, pan_y REAL NOT NULL, image INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS notification_apps (package TEXT PRIMARY KEY)")
        db.execSQL("CREATE TABLE IF NOT EXISTS metrics (address TEXT NOT NULL, type INTEGER NOT NULL, date TEXT NOT NULL, second INTEGER NOT NULL, value INTEGER NOT NULL, PRIMARY KEY(address,type,date,second,value))")
    }
    private fun addSportTable(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE IF NOT EXISTS sport_days (address TEXT NOT NULL,date TEXT NOT NULL,covered INTEGER NOT NULL,steps INTEGER NOT NULL,meters INTEGER NOT NULL,PRIMARY KEY(address,date))")
    }
    private fun addValidationTable(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS physical_validation (address TEXT NOT NULL, item TEXT NOT NULL, status TEXT NOT NULL, observation TEXT NOT NULL, local_note TEXT NOT NULL CHECK(length(local_note)<=120), PRIMARY KEY(address,item))")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        require(oldVersion in 1..3 && newVersion==4)
        if(oldVersion<2)addProductTables(db)
        if(oldVersion<3)addSportTable(db)
        addValidationTable(db)
    }
    fun validation(address: String): List<PhysicalValidation.Entry> = readableDatabase.rawQuery(
        "SELECT item,status,observation,local_note FROM physical_validation WHERE address=?",
        arrayOf(address)
    ).use { cursor ->
        val entries = buildList {
            while(cursor.moveToNext()) add(PhysicalValidation.Entry(
                PhysicalValidation.Item.valueOf(cursor.getString(0)),
                PhysicalValidation.Status.valueOf(cursor.getString(1)),
                PhysicalValidation.Observation.valueOf(cursor.getString(2)), cursor.getString(3)
            ))
        }
        PhysicalValidation.complete(entries)
    }
    fun saveValidation(address: String, entry: PhysicalValidation.Entry) {
        check(writableDatabase.insertWithOnConflict("physical_validation",null,ContentValues().apply {
            put("address",address);put("item",entry.item.name);put("status",entry.status.name)
            put("observation",entry.observation.name);put("local_note",entry.localNote)
        },SQLiteDatabase.CONFLICT_REPLACE)>=0)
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
    data class RequestedSetting(val enabled: Boolean, val interval: Int, val result: String)
    fun requestedSettings(address:String): Map<IdoSettingsProtocol.Kind,RequestedSetting> =
        readableDatabase.rawQuery("SELECT kind,enabled,interval_sec,result FROM settings WHERE address=?", arrayOf(address)).use { c ->
            buildMap {
                while(c.moveToNext()) put(IdoSettingsProtocol.Kind.valueOf(c.getString(0)), RequestedSetting(c.getInt(1)!=0,c.getInt(2),c.getString(3)))
            }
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
    fun snapshots(address: String, since: Long = 0): List<Snapshot> =
        readableDatabase.rawQuery("SELECT captured_at,steps,meters,hr FROM snapshots WHERE address=? AND captured_at>=? ORDER BY captured_at DESC LIMIT 1000", arrayOf(address,since.toString())).use { c ->
            buildList { while (c.moveToNext()) add(Snapshot(c.getLong(0), c.getLong(1), c.getLong(2), if (c.isNull(3)) null else c.getInt(3))) }
        }
    fun offsets(address: String): Map<Int, Long> =
        readableDatabase.rawQuery("SELECT type,offset_bytes FROM sync_offsets WHERE address=?", arrayOf(address)).use { c ->
            buildMap { while (c.moveToNext()) put(c.getInt(0), c.getLong(1)) }
        }
    /** Reset cursors only; leave all collected observations intact. */
    fun resetOffsets(address: String) {
        writableDatabase.delete("sync_offsets", "address=?", arrayOf(address))
    }
    fun clearHistory(address: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("snapshots", "address=?", arrayOf(address))
            db.delete("sync_offsets", "address=?", arrayOf(address))
            db.delete("metrics", "address=?", arrayOf(address))
            db.delete("sport_days","address=?",arrayOf(address))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun alarms(): List<LocalAlarm> = readableDatabase.rawQuery("SELECT slot,label,hour,minute,days,enabled FROM alarms ORDER BY slot",null).use { c ->
        buildList { while(c.moveToNext()) add(LocalAlarm(c.getInt(0),c.getString(1),c.getInt(2),c.getInt(3),c.getInt(4),c.getInt(5)!=0)) }
    }
    fun saveAlarm(alarm:LocalAlarm) {
        check(writableDatabase.insertWithOnConflict("alarms",null,ContentValues().apply{
            put("slot",alarm.slot);put("label",alarm.label);put("hour",alarm.hour);put("minute",alarm.minute);put("days",alarm.days);put("enabled",if(alarm.enabled)1 else 0)
        },SQLiteDatabase.CONFLICT_REPLACE)>=0)
    }
    fun deleteAlarm(slot:Int) { writableDatabase.delete("alarms","slot=?",arrayOf(slot.toString())) }
    fun faces():List<LocalFace> = readableDatabase.rawQuery("SELECT id,name,favorite,ratio,position,heavy,color,scrim,complications,zoom,pan_x,pan_y,image FROM faces ORDER BY favorite DESC,name",null).use { c ->
        buildList { while(c.moveToNext())add(LocalFace(c.getString(0),c.getString(1),c.getInt(2)!=0,FaceDesign(c.getInt(3),c.getInt(4),c.getInt(5)!=0,c.getInt(6),c.getInt(7),c.getInt(8),c.getFloat(9),c.getFloat(10),c.getFloat(11)),c.getInt(12)!=0)) }
    }
    fun saveFace(face:LocalFace) {
        check(writableDatabase.insertWithOnConflict("faces",null,ContentValues().apply{
            put("id",face.id);put("name",face.name);put("favorite",if(face.favorite)1 else 0);put("ratio",face.design.ratio);put("position",face.design.position)
            put("heavy",if(face.design.heavy)1 else 0);put("color",face.design.color);put("scrim",face.design.scrim);put("complications",face.design.complications)
            put("zoom",face.design.zoom);put("pan_x",face.design.panX);put("pan_y",face.design.panY);put("image",if(face.image)1 else 0)
        },SQLiteDatabase.CONFLICT_REPLACE)>=0)
    }
    fun deleteFace(id:String) { writableDatabase.delete("faces","id=?",arrayOf(id)) }
    fun allowedApps():Set<String> = readableDatabase.rawQuery("SELECT package FROM notification_apps",null).use { c ->
        buildSet { while(c.moveToNext())add(c.getString(0)) }
    }
    fun allowApp(app:String,allowed:Boolean) {
        if(allowed) writableDatabase.insertWithOnConflict("notification_apps",null,ContentValues().apply{put("package",app)},SQLiteDatabase.CONFLICT_IGNORE)
        else writableDatabase.delete("notification_apps","package=?",arrayOf(app))
    }
    data class StoredMetric(val type:Int,val date:String,val second:Int,val value:Int)
    fun metrics(address:String,since:String):List<StoredMetric> = readableDatabase.rawQuery(
        "SELECT type,date,second,value FROM metrics WHERE address=? AND date>=? ORDER BY date,second LIMIT 20000",arrayOf(address,since)
    ).use { c -> buildList { while(c.moveToNext())add(StoredMetric(c.getInt(0),c.getString(1),c.getInt(2),c.getInt(3))) } }
    /** Atomic storage, with offset advancement gated by a separately proven byte-unit contract. */
    fun commitBlock(address:String,type:IdoHealthV3.Type,samples:List<IdoHealthV3.Metric>,expectedOffset:Long,nextOffset:Long?) {
        require(samples.isNotEmpty() && expectedOffset>=0 && (nextOffset==null || nextOffset>expectedOffset && nextOffset<=0xFFFFFFFFL))
        val db=writableDatabase
        db.beginTransaction()
        try{
            val actual=db.rawQuery("SELECT offset_bytes FROM sync_offsets WHERE address=? AND type=?",arrayOf(address,type.id.toString())).use{if(it.moveToFirst())it.getLong(0) else 0L}
            check(actual==expectedOffset)
            samples.forEach{item->
                val inserted=db.insertWithOnConflict("metrics",null,ContentValues().apply{
                    put("address",address);put("type",type.id);put("date",item.date.toString());put("second",item.secondOfDay);put("value",item.value)
                },SQLiteDatabase.CONFLICT_IGNORE)
                if(inserted<0)check(db.rawQuery("SELECT 1 FROM metrics WHERE address=? AND type=? AND date=? AND second=? AND value=?",arrayOf(address,type.id.toString(),item.date.toString(),item.secondOfDay.toString(),item.value.toString())).use{it.moveToFirst()})
            }
            if(nextOffset!=null) check(db.insertWithOnConflict("sync_offsets",null,ContentValues().apply{
                put("address",address);put("type",type.id);put("offset_bytes",nextOffset)
            },SQLiteDatabase.CONFLICT_REPLACE)>=0)
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
    data class StoredSport(val date:String,val covered:Int,val steps:Long,val meters:Long)
    fun sports(address:String,since:String):List<StoredSport> = readableDatabase.rawQuery(
        "SELECT date,covered,steps,meters FROM sport_days WHERE address=? AND date>=? ORDER BY date",arrayOf(address,since)
    ).use{c->buildList{while(c.moveToNext())add(StoredSport(c.getString(0),c.getInt(1),c.getLong(2),c.getLong(3)))}}
    fun commitSport(address:String,day:IdoHealthV3.SportDay) {
        val db=writableDatabase
        db.beginTransaction()
        try{
            val old=db.rawQuery("SELECT covered FROM sport_days WHERE address=? AND date=?",arrayOf(address,day.date.toString())).use{if(it.moveToFirst())it.getInt(0) else -1}
            // Do not replace a later daily observation with an earlier one.
            if(day.coveredMinutes>=old)check(db.insertWithOnConflict("sport_days",null,ContentValues().apply{
                put("address",address);put("date",day.date.toString());put("covered",day.coveredMinutes);put("steps",day.steps);put("meters",day.meters)
            },SQLiteDatabase.CONFLICT_REPLACE)>=0)
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
}
