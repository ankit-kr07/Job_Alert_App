package com.personal.jobalert

import android.content.Context
import org.json.JSONArray

class Store private constructor(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("jobs", Context.MODE_PRIVATE)

    @Synchronized
    fun all(): List<Job> {
        val arr = JSONArray(sp.getString("jobs", "[]"))
        return (0 until arr.length()).mapNotNull { runCatching { Job.fromJson(arr.getJSONObject(it)) }.getOrNull() }
    }

    /** Read-modify-write under a lock so the background worker and the UI never overwrite each other. */
    @Synchronized
    fun mutate(f: (List<Job>) -> List<Job>) {
        val out = f(all())
        val arr = JSONArray()
        out.forEach { arr.put(it.toJson()) }
        sp.edit().putString("jobs", arr.toString()).apply()
    }

    var seeded: Boolean
        get() = sp.getBoolean("seeded", false)
        set(v) { sp.edit().putBoolean("seeded", v).apply() }
    var lastMsg: String
        get() = sp.getString("lastMsg", "Not synced yet") ?: ""
        set(v) { sp.edit().putString("lastMsg", v).apply() }
    var lastSync: Long
        get() = sp.getLong("lastSync", 0L)
        set(v) { sp.edit().putLong("lastSync", v).apply() }

    companion object {
        @Volatile private var inst: Store? = null
        fun get(ctx: Context): Store = inst ?: synchronized(this) { inst ?: Store(ctx).also { inst = it } }
    }
}
