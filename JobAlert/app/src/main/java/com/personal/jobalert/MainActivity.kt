package com.personal.jobalert

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class MainActivity : ComponentActivity() {
    private val tick = mutableIntStateOf(0)
    private val askPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { JobApp(this, tick.intValue) } } }
    }

    override fun onResume() {
        super.onResume()
        tick.intValue++
    }
}

private val dateFmt = DateTimeFormatter.ofPattern("dd MMM yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobApp(ctx: Context, tick: Int) {
    val store = remember { Store.get(ctx) }
    var jobs by remember { mutableStateOf(store.all()) }
    var tab by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf(store.lastMsg) }
    val scope = rememberCoroutineScope()
    val today = LocalDate.now()
    val nowMs = System.currentTimeMillis()

    fun reload() { jobs = store.all(); msg = store.lastMsg }
    fun refresh() {
        if (busy) return
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { Sync.run(ctx) }.getOrElse { "Failed: ${it.message}".also { m -> store.lastMsg = m } }
            }
            msg = r; jobs = store.all(); busy = false
        }
    }

    LaunchedEffect(tick) { reload() }
    LaunchedEffect(Unit) { if (store.lastSync == 0L) refresh() }

    fun d(j: Job): LocalDate? = j.lastDate?.let { LocalDate.parse(it) }
    val closing = jobs.filter { j ->
        j.status != "APPLIED" && (j.inClosing || d(j)?.let { !it.isBefore(today) && !it.isAfter(today.plusDays(7)) } == true)
    }.sortedBy { d(j = it) ?: LocalDate.MAX }
    val fresh = jobs.filter { it.fromUpdates && it.status != "APPLIED" && it.firstSeen > nowMs - 3L * 86_400_000L }
        .sortedByDescending { it.firstSeen }
    val todo = jobs.filter { it.status == "TODO" }.sortedBy { d(it) ?: LocalDate.MAX }
    val applied = jobs.filter { it.status == "APPLIED" }.sortedByDescending { it.firstSeen }
    val tabs = listOf("Closing (${closing.size})", "New (${fresh.size})", "My List (${todo.size})", "Applied (${applied.size})")
    val shown = listOf(closing, fresh, todo, applied)[tab]

    fun open(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun setStatus(id: String, s: String) {
        store.mutate { l -> l.map { if (it.id == id) it.copy(status = s) else it } }
        reload()
    }
    fun copyForSheet() {
        val rows = shown.joinToString("\n") { j ->
            listOf(j.title, j.applyUrl ?: j.articleUrl ?: "", d(j)?.format(dateFmt) ?: "", j.fee).joinToString("\t")
        }
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("jobs", rows))
        Toast.makeText(ctx, "Copied ${shown.size} rows. Paste into Google Sheets.", Toast.LENGTH_SHORT).show()
    }

    Scaffold(topBar = {
        TopAppBar(title = { Text("Job Alert") }, actions = {
            TextButton(onClick = { copyForSheet() }) { Text("Copy for Sheet") }
            TextButton(enabled = !busy, onClick = { refresh() }) { Text(if (busy) "Syncing…" else "Refresh") }
        })
    }) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1, fontSize = 12.sp) }) }
            }
            Text(msg, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(shown, key = { it.id }) { j ->
                    JobCard(j, today, ::open, ::setStatus)
                }
            }
        }
    }
}

@Composable
fun JobCard(j: Job, today: LocalDate, open: (String) -> Unit, setStatus: (String, String) -> Unit) {
    val dt = j.lastDate?.let { LocalDate.parse(it) }
    val left = dt?.let { ChronoUnit.DAYS.between(today, it) }
    val dateText = when {
        dt == null -> "Last date: not found"
        left!! < 0 -> "Last date: ${dt.format(dateFmt)} (closed)"
        left == 0L -> "Last date: ${dt.format(dateFmt)} (TODAY)"
        else -> "Last date: ${dt.format(dateFmt)} ($left days left)"
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(j.title, fontWeight = FontWeight.Bold)
            Text(dateText, fontSize = 13.sp)
            Text("Fee: ${j.fee}" + (j.feeNote?.let { " ($it)" } ?: ""), fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                j.applyUrl?.let { TextButton(onClick = { open(it) }) { Text("Apply") } }
                j.notificationUrl?.let { TextButton(onClick = { open(it) }) { Text("Notification") } }
                j.officialUrl?.let { TextButton(onClick = { open(it) }) { Text("Official site") } }
                j.articleUrl?.let { TextButton(onClick = { open(it) }) { Text("Details") } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (j.status == "NONE") TextButton(onClick = { setStatus(j.id, "TODO") }) { Text("+ My list") }
                if (j.status != "APPLIED") TextButton(onClick = { setStatus(j.id, "APPLIED") }) { Text("Mark applied") }
                if (j.status != "NONE") TextButton(onClick = { setStatus(j.id, "NONE") }) { Text("Remove") }
            }
        }
    }
}
