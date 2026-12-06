package com.personal.jobalert

import org.json.JSONArray
import org.json.JSONObject

data class Job(
    val id: String,
    val title: String,
    val articleUrl: String?,
    val lastDate: String?,      // ISO yyyy-MM-dd
    val fee: String,            // Free / Paid / Unknown
    val feeNote: String?,
    val applyUrl: String?,
    val notificationUrl: String?,
    val officialUrl: String?,
    val inClosing: Boolean,
    val fromUpdates: Boolean,
    val firstSeen: Long,
    val status: String,         // NONE / TODO / APPLIED
    val notified: Set<String>,
    val detailTries: Int
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("title", title)
        put("articleUrl", articleUrl ?: JSONObject.NULL)
        put("lastDate", lastDate ?: JSONObject.NULL)
        put("fee", fee)
        put("feeNote", feeNote ?: JSONObject.NULL)
        put("applyUrl", applyUrl ?: JSONObject.NULL)
        put("notificationUrl", notificationUrl ?: JSONObject.NULL)
        put("officialUrl", officialUrl ?: JSONObject.NULL)
        put("inClosing", inClosing); put("fromUpdates", fromUpdates)
        put("firstSeen", firstSeen); put("status", status)
        put("notified", JSONArray(notified.toList()))
        put("detailTries", detailTries)
    }

    companion object {
        fun fromJson(o: JSONObject): Job {
            fun s(k: String): String? = if (o.isNull(k)) null else o.getString(k)
            val n = o.optJSONArray("notified")
            val set = if (n == null) emptySet() else (0 until n.length()).map { n.getString(it) }.toSet()
            return Job(
                id = o.getString("id"), title = o.getString("title"),
                articleUrl = s("articleUrl"), lastDate = s("lastDate"),
                fee = s("fee") ?: "Unknown", feeNote = s("feeNote"),
                applyUrl = s("applyUrl"), notificationUrl = s("notificationUrl"),
                officialUrl = s("officialUrl"),
                inClosing = o.optBoolean("inClosing"), fromUpdates = o.optBoolean("fromUpdates"),
                firstSeen = o.optLong("firstSeen"), status = s("status") ?: "NONE",
                notified = set, detailTries = o.optInt("detailTries")
            )
        }
    }
}
