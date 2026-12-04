package dev.homedroid

import android.content.Context

/** Private SQLite storage, shared only by the authenticated owner of this phone's dashboard. */
class AgentMemory(context: Context) {
    private val ctx = context.applicationContext
    private fun <T> transaction(block: (android.database.sqlite.SQLiteDatabase) -> T): T {
        val db = ctx.openOrCreateDatabase("agent-memory.db", Context.MODE_PRIVATE, null)
        try {
            db.beginTransaction()
            try {
                db.execSQL("CREATE TABLE IF NOT EXISTS memory (id INTEGER PRIMARY KEY CHECK(id=1), text TEXT NOT NULL)")
                val result = block(db)
                db.setTransactionSuccessful()
                return result
            } finally { db.endTransaction() }
        } finally { db.close() }
    }
    @Synchronized fun read(): String = transaction { db ->
        db.rawQuery("SELECT text FROM memory WHERE id=1", null).use { c ->
            if (c.moveToFirst()) c.getString(0) else ""
        }
    }
    @Synchronized fun save(value: Any?): String {
        val text = AgentMemoryCore.validate(value)
        return transaction { db ->
            if (text.isEmpty()) db.execSQL("DELETE FROM memory WHERE id=1")
            else db.execSQL("INSERT OR REPLACE INTO memory(id,text) VALUES(1,?)", arrayOf(text))
            text
        }
    }
}
