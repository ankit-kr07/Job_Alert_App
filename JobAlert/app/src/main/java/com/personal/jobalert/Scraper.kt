package com.personal.jobalert

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI
import java.time.LocalDate

object Scraper {
    const val BASE = "https://www.freejobalert.com/"
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    data class Item(val title: String, val url: String?, val daysLeft: Int?)
    data class Home(val closing: List<Item>, val updates: List<Item>, val links: List<Pair<String, String>>)
    data class Detail(
        val lastDate: LocalDate?, val fee: String, val feeNote: String?,
        val apply: String?, val notif: String?, val official: String?
    )

    private fun get(url: String): Document = Jsoup.connect(url).userAgent(UA).timeout(25000).get()

    // ---------- Home page ----------
    fun fetchHome(): Home {
        val doc = get(BASE)
        return Home(parseClosing(doc), parseUpdates(doc), articleLinks(doc))
    }

    fun extraLinks(): List<Pair<String, String>> =
        listOf("${BASE}latest-notifications/", "${BASE}state-government-jobs/")
            .flatMap { u -> runCatching { articleLinks(get(u)) }.getOrDefault(emptyList()) }

    private fun articleLinks(doc: Document): List<Pair<String, String>> =
        doc.select("a[href*=/articles/]").mapNotNull { a ->
            val t = a.text().trim(); val u = a.absUrl("href")
            if (t.isEmpty() || u.isEmpty()) null else t to u
        }.distinct()

    private val closingRe = Regex(
        """(?i)(today|\d+\s+days?\s+left)\s+(.+?)(?=\s+(?:today|\d+\s+days?\s+left)\s|$)"""
    )

    private fun parseClosing(doc: Document): List<Item> {
        val heads = doc.select("*").filter { it.ownText().trim().equals("Closing Soon", true) }
        for (h in heads) {
            var node: Element? = h
            while (node != null) {
                var after = node.text().substringAfter("Closing Soon", "")
                after = after.substringBefore("Today Updates").substringBefore("New Updates")
                val ms = closingRe.findAll(after).toList()
                if (ms.isNotEmpty()) {
                    return ms.map { m ->
                        val badge = m.groupValues[1].lowercase()
                        val days = if (badge.startsWith("today")) 0 else badge.filter { it.isDigit() }.toInt()
                        Item(m.groupValues[2].trim(), null, days)
                    }
                }
                node = node.parent()
            }
        }
        return emptyList()
    }

    private fun parseUpdates(doc: Document): List<Item> {
        val heads = doc.select("*").filter { it.ownText().trim().startsWith("Today Updates", true) }
        for (h in heads) {
            var node: Element? = h
            while (node != null) {
                var rows = node.select("li")
                if (rows.size < 2) rows = node.select("a")
                if (rows.size >= 2) {
                    return rows.mapNotNull { r ->
                        val t = r.text().replace(Regex("(?i)\\bLIVE\\b"), "").trim()
                        if (t.isEmpty() || t.equals("Today Updates", true)) null
                        else Item(t, (r.selectFirst("a") ?: r).absUrl("href").ifBlank { null }, null)
                    }
                }
                node = node.parent()
            }
        }
        return emptyList()
    }

    // ---------- Title -> article URL matching ----------
    private val stop = setOf("online", "form", "recruitment", "apply", "posts", "post", "vacancy",
        "notification", "2026", "2027", "out", "the", "for", "of", "and")

    fun tokens(s: String): Set<String> =
        s.lowercase().replace(",", "").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() && it !in stop }.toSet()

    fun norm(s: String): String = tokens(s).sorted().joinToString("-")

    fun resolve(item: Item, links: List<Pair<String, String>>): String? {
        if (item.url != null && item.url.contains("/articles/")) return item.url
        val nt = tokens(item.title)
        if (nt.isEmpty()) return null
        var best: String? = null; var bs = 0.0
        for ((t, u) in links) {
            val lt = tokens(t)
            val inter = nt.intersect(lt).size.toDouble()
            val s = if (lt.isEmpty()) 0.0 else inter / (nt.size + lt.size - inter)
            if (s > bs) { bs = s; best = u }
        }
        return if (bs >= 0.6) best else null
    }

    // ---------- Article page ----------
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parseDate(s: String): LocalDate? {
        Regex("""(\d{1,2})[/.-](\d{1,2})[/.-](\d{4})""").find(s)?.let { m ->
            return runCatching {
                LocalDate.of(m.groupValues[3].toInt(), m.groupValues[2].toInt(), m.groupValues[1].toInt())
            }.getOrNull()
        }
        Regex("""(\d{1,2})(?:st|nd|rd|th)?\s+([A-Za-z]{3,9}),?\s+(\d{4})""").find(s)?.let { m ->
            val mon = months.indexOf(m.groupValues[2].take(3).lowercase()) + 1
            if (mon == 0) return null
            return runCatching { LocalDate.of(m.groupValues[3].toInt(), mon, m.groupValues[1].toInt()) }.getOrNull()
        }
        return null
    }

    private val lastDateRe = Regex(
        """(?i)last\s+date[^\d]{0,60}?(\d{1,2}[/.-]\d{1,2}[/.-]\d{4}|\d{1,2}(?:st|nd|rd|th)?\s+[A-Za-z]{3,9},?\s+\d{4})"""
    )

    private fun findLastDate(text: String): LocalDate? {
        var fallback: LocalDate? = null
        for (m in lastDateRe.findAll(text)) {
            val ctx = text.substring(maxOf(0, m.range.first - 30), m.range.last + 1).lowercase()
            val d = parseDate(m.groupValues[1]) ?: continue
            if (ctx.contains("fee") || ctx.contains("payment") || ctx.contains("correction")) {
                if (fallback == null) fallback = d
                continue
            }
            return d
        }
        return fallback
    }

    private val amountRe = Regex("""(?i)(?:rs\.?|₹|inr)\s*\d[\d,]*|\d[\d,]*\s*/-""")
    private val genAmtRe = Regex("""(?i)(?:general|gen|obc|ews|ur|unreserved)[^\d]{0,40}(\d{2,4})""")
    private val freeRe = Regex("""(?i)\b(nil|free|no (?:application )?fee|zero)\b""")

    private fun findFee(doc: Document, text: String): Pair<String, String?> {
        val h = doc.select("h1,h2,h3,h4,h5,strong,b,p,th").firstOrNull {
            val t = it.text(); t.contains("fee", true) && t.length < 80 && !t.contains("payment", true)
        }
        var block = if (h != null) (h.text() + " " + h.nextElementSiblings().take(3).joinToString(" ") { it.text() }) else ""
        if (block.isBlank()) block = Regex("""(?i)(application|exam)\s+fee.{0,300}""").find(text)?.value ?: ""
        block = block.take(600)
        val amt = amountRe.find(block)?.value ?: genAmtRe.find(block)?.value
        return when {
            amt != null -> "Paid" to amt.trim().take(60)
            freeRe.containsMatchIn(block) -> "Free" to null
            else -> "Unknown" to null
        }
    }

    private val skipHosts = listOf("whatsapp", "telegram", "facebook", "twitter", "instagram", "youtube",
        "play.google", "google.com", "t.me", "linkedin")

    fun fetchDetail(url: String): Detail {
        val doc = get(url)
        val text = doc.body().text()
        var apply: String? = null; var notif: String? = null; var official: String? = null
        for (a in doc.select("a[href]")) {
            val href = a.absUrl("href")
            if (href.isBlank() || !href.startsWith("http")) continue
            val host = runCatching { URI(href).host }.getOrNull() ?: continue
            if (host.endsWith("freejobalert.com") || skipHosts.any { host.contains(it) }) continue
            val ctxText = (a.closest("tr") ?: a.closest("li") ?: a.parent())?.text().orEmpty()
            val label = (a.text() + " " + (if (ctxText.length <= 220) ctxText else "")).lowercase()
            when {
                official == null && (label.contains("official website") || label.contains("official site")) -> official = href
                notif == null && (Regex("notification|advertisement|advt|notice|brochure").containsMatchIn(label) ||
                        href.lowercase().endsWith(".pdf")) -> notif = href
                apply == null && Regex("apply|registration|online application|ojas|login").containsMatchIn(label) -> apply = href
            }
        }
        val (fee, note) = findFee(doc, text)
        return Detail(findLastDate(text), fee, note, apply, notif, official)
    }
}
