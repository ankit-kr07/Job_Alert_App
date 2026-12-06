package com.personal.jobalert

import android.content.Context
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

object Sync {
    @Synchronized
    fun run(ctx: Context): String {
        val store = Store.get(ctx)
        val home = Scraper.fetchHome()
        if (home.closing.isEmpty() && home.updates.isEmpty())
            throw IllegalStateException("Could not find Closing Soon / Today Updates (site layout may have changed)")

        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val first = !store.seeded
        var extra: List<Pair<String, String>>? = null
        var budget = 12

        val existing = store.all().associateBy { it.id }
        val results = LinkedHashMap<String, Job>()
        val closingIds = HashSet<String>()
        val reasons = LinkedHashMap<String, String>()
        val entries = home.closing.map { it to true } + home.updates.map { it to false }

        for ((item, isClosing) in entries) {
            var url = Scraper.resolve(item, home.links)
            if (url == null) {
                if (extra == null) extra = Scraper.extraLinks()
                url = Scraper.resolve(item, home.links + extra)
            }
            val finalUrl = url
            val id = finalUrl ?: ("t:" + Scraper.norm(item.title))
            val prev = results[id] ?: existing[id]

            val needDetail = finalUrl != null && budget > 0 &&
                (prev == null || (prev.applyUrl == null && prev.detailTries < 3))
            var d: Scraper.Detail? = null
            if (needDetail && finalUrl != null) {
                d = runCatching { Scraper.fetchDetail(finalUrl) }.getOrNull()
                budget--
                Thread.sleep(700)
            }

            val computed = item.daysLeft?.let { today.plusDays(it.toLong()) }
            val detDate = d?.lastDate
            val lastDate: LocalDate? = when {
                computed != null && detDate != null ->
                    if (abs(ChronoUnit.DAYS.between(computed, detDate)) <= 1) detDate else computed
                computed != null -> computed
                else -> detDate ?: prev?.lastDate?.let { LocalDate.parse(it) }
            }

            val base = prev ?: Job(
                id, item.title, finalUrl, null, "Unknown", null, null, null, null,
                false, false, now, "NONE", emptySet(), 0
            )
            val gotFee = d != null && d.fee != "Unknown"
            var j = base.copy(
                articleUrl = finalUrl ?: base.articleUrl,
                lastDate = lastDate?.toString() ?: base.lastDate,
                fee = if (gotFee) d!!.fee else base.fee,
                feeNote = if (gotFee) d!!.feeNote else base.feeNote,
                applyUrl = d?.apply ?: base.applyUrl,
                notificationUrl = d?.notif ?: base.notificationUrl,
                officialUrl = d?.official ?: base.officialUrl,
                fromUpdates = base.fromUpdates || !isClosing,
                detailTries = base.detailTries + (if (needDetail) 1 else 0)
            )

            val keys = j.notified.toMutableSet()
            var reason: String? = null
            if (isClosing) {
                val dl = item.daysLeft ?: 7
                val key = when (dl) { 0 -> "T0"; 1 -> "T1"; else -> "C" }
                if (key !in keys) {
                    keys.add(key)
                    reason = when (key) {
                        "T0" -> "Last day TODAY"
                        "T1" -> "Closes tomorrow"
                        else -> "Closing in $dl days"
                    }
                }
                closingIds.add(id)
            } else if ("N" !in keys) {
                keys.add("N")
                reason = "New job"
            }
            if (reason != null && j.status != "APPLIED" && !first && id !in reasons) reasons[id] = reason
            j = j.copy(notified = keys)
            results[id] = j
        }

        store.mutate { cur ->
            val curMap = cur.associateBy { it.id }
            val out = LinkedHashMap<String, Job>()
            for (c in cur) out[c.id] = c.copy(inClosing = false)
            for ((id, r) in results) {
                out[id] = r.copy(status = curMap[id]?.status ?: r.status, inClosing = id in closingIds)
            }
            out.values.filter {
                val old = it.status == "NONE" && (
                    (it.lastDate != null && LocalDate.parse(it.lastDate).isBefore(today.minusDays(30))) ||
                        it.firstSeen < now - 120L * 86_400_000L)
                !old
            }
        }

        var sent = 0
        if (first) {
            Notifier.simple(ctx, 1, "Job Alert is ready", "Loaded ${results.size} current jobs. You'll be alerted about new ones.")
        } else {
            for ((id, reason) in reasons) {
                if (sent < 8) results[id]?.let { Notifier.show(ctx, it, reason) }
                sent++
            }
            if (sent > 8) Notifier.simple(ctx, 2, "More job alerts", "+${sent - 8} more updates. Open the app.")
        }
        store.seeded = true
        val msg = "Last sync ${LocalTime.now().withSecond(0).withNano(0)}: ${results.size} jobs, ${reasons.size} alerts"
        store.lastMsg = msg
        store.lastSync = now
        return msg
    }
}
