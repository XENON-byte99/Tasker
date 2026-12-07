@file:OptIn(ExperimentalMaterial3Api::class)

package com.nahian.tasker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.nahian.tasker.core.fmtDate
import com.nahian.tasker.core.fmtTime
import com.nahian.tasker.core.today
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class CalItem(val id: Long, val ownerId: Long, val date: String, val startMin: Int, val status: String, val note: String)

private val GoodBg: Color get() = Skins.current.goodBg
private val MissedBg: Color get() = Skins.current.warnBg
private val PlannedBg: Color get() = Skins.current.chipBg
private val OffBg: Color get() = Skins.current.offBg

/** Month calendar for tuitions or classes: all together, or one student / one course. */
@Composable
fun CalendarScreen(nav: NavController, startKind: String) {
    val app = taskerApp()
    val scope = app.ui
    val tuitions by rememberFlow { app.dao.flowTuitions() }
    val tSessions by rememberFlow { app.dao.flowTuitionSessions() }
    val courses by rememberFlow { app.dao.flowCourses() }
    val cSessions by rememberFlow { app.dao.flowClassSessions() }
    var kind by rememberSaveable { mutableStateOf(startKind) }
    var filterId by rememberSaveable { mutableStateOf(0L) }
    var month by rememberSaveable { mutableStateOf(today().take(7)) }
    var selected by rememberSaveable { mutableStateOf(today()) }
    var moveId by rememberSaveable { mutableStateOf(0L) }
    // "LIST" shows every day of the month as a row with every name written out in full;
    // "GRID" is the classic month grid, where small cells can only fit a couple of short names.
    var view by rememberSaveable { mutableStateOf("LIST") }
    var openDay by rememberSaveable { mutableStateOf(today()) }

    val isTuition = kind == "TUITION"
    val items: List<CalItem> = if (isTuition) {
        tSessions.filter { it.status != "MOVED" && (filterId == 0L || it.tuitionId == filterId) && tuitions.any { t -> t.id == it.tuitionId } }
            .map { CalItem(it.id, it.tuitionId, it.date, it.startMin, it.status, it.note) }
    } else {
        cSessions.filter { it.status != "MOVED" && (filterId == 0L || it.courseId == filterId) }
            .map { CalItem(it.id, it.courseId, it.date, it.startMin, it.status, it.note) }
    }
    fun nameOf(ownerId: Long): String =
        if (isTuition) tuitions.firstOrNull { it.id == ownerId }?.let { t -> listOf(t.name, t.subject).filter { it.isNotBlank() }.joinToString(" · ") } ?: "Tuition"
        else courses.firstOrNull { it.id == ownerId }?.let { c -> listOf(c.code, c.title).filter { it.isNotBlank() }.joinToString(" · ") } ?: "Class"
    fun good(s: String) = s == "DONE" || s == "ATTENDED"
    // Moved-away sessions, shown struck through on their original day so a swap never hides a class.
    val movedItems: List<CalItem> = if (isTuition) {
        tSessions.filter { it.status == "MOVED" && (filterId == 0L || it.tuitionId == filterId) && tuitions.any { t -> t.id == it.tuitionId } }
            .map { CalItem(it.id, it.tuitionId, it.date, it.startMin, it.status, it.note) }
    } else {
        cSessions.filter { it.status == "MOVED" && (filterId == 0L || it.courseId == filterId) }
            .map { CalItem(it.id, it.courseId, it.date, it.startMin, it.status, it.note) }
    }
    fun shortName(ownerId: Long): String =
        if (isTuition) tuitions.firstOrNull { it.id == ownerId }?.name ?: "?"
        else courses.firstOrNull { it.id == ownerId }?.code ?: "?"
    fun itemColor(s: String): Color = when { good(s) -> Teal; s == "MISSED" -> Warn; else -> Skins.current.text }
    fun movedIn(note: String) = note.startsWith("Rescheduled from")

    fun statusLabel(st: String) = when (st) { "DONE" -> "Done"; "ATTENDED" -> "Attended"; "MISSED" -> "Missed"; "CANCELLED" -> "Cancelled"; else -> "Planned" }
    @Composable
    fun SessionActions(s: CalItem) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isTuition) {
                OutlinedButton(onClick = { scope.launch { app.repo.markTuitionSession(s.id, "DONE", s.note) } }) { Text("Done") }
                OutlinedButton(onClick = { scope.launch { app.repo.markTuitionSession(s.id, "MISSED", s.note) } }) { Text("Missed") }
            } else {
                OutlinedButton(onClick = { scope.launch { app.repo.markClassSession(s.id, "ATTENDED", s.note) } }) { Text("Attended") }
                OutlinedButton(onClick = { scope.launch { app.repo.markClassSession(s.id, "MISSED", s.note) } }) { Text("Missed") }
                OutlinedButton(onClick = { scope.launch { app.repo.markClassSession(s.id, "CANCELLED", s.note) } }) { Text("Off") }
            }
            TextButton(onClick = { moveId = s.id }) { Text("Reschedule") }
        }
    }

    Screen("Calendar", onBack = { nav.popBackStack() }, backLabel = "Schedule") {
        Segmented(listOf("TUITION" to "Tuitions", "CLASS" to "Classes"), kind) { kind = it; filterId = 0L }
        Dropdown(
            "Show",
            listOf(0L to (if (isTuition) "All tuitions together" else "All classes together")) +
                (if (isTuition) tuitions.map { it.id to it.name } else courses.map { it.id to it.code }),
            filterId,
        ) { filterId = it }
        Segmented(listOf("LIST" to "Day list", "GRID" to "Month grid"), view) { view = it }

        val first = LocalDate.parse("$month-01")
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = { month = first.minusMonths(1).toString().take(7) }) { Text("‹ Earlier") }
            Text(
                first.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.US)),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { month = first.plusMonths(1).toString().take(7) }) { Text("Later ›") }
        }

        if (view == "LIST") {
            val days = (1..first.lengthOfMonth()).map { first.withDayOfMonth(it).toString() }
                .filter { ds -> ds == today() || items.any { it.date == ds } || movedItems.any { it.date == ds } }
            if (days.none { ds -> items.any { it.date == ds } || movedItems.any { it.date == ds } }) {
                SectionCard { Text(if (isTuition) "No tuition this month." else "No classes this month.", color = Muted) }
            }
            days.forEach { ds ->
                val d = LocalDate.parse(ds)
                val dayItems = items.filter { it.date == ds }.sortedBy { it.startMin }
                val dayMoved = movedItems.filter { it.date == ds }.sortedBy { it.startMin }
                val isToday = ds == today()
                val open = ds == openDay
                Box(
                    Modifier.fillMaxWidth()
                        .background(Skins.current.card, RoundedCornerShape(12.dp))
                        .border(if (isToday || open) 2.dp else 1.dp, if (isToday || open) Teal else Skins.current.border, RoundedCornerShape(12.dp))
                        .clickable { openDay = if (open) "" else ds; selected = ds }
                        .padding(12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (isToday) Teal else Color.Unspecified)
                            Text(d.format(DateTimeFormatter.ofPattern("EEE", Locale.US)), style = MaterialTheme.typography.labelSmall, color = Muted)
                            if (isToday) Text("Today", style = MaterialTheme.typography.labelSmall, color = Teal, fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (dayItems.isEmpty() && dayMoved.isEmpty()) Text(if (isTuition) "No tuition today." else "No classes today.", color = Muted)
                            dayItems.forEach { s ->
                                Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                                    Text(fmtTime(s.startMin), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.width(64.dp).padding(top = 2.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text((if (movedIn(s.note)) "⇄ " else "") + nameOf(s.ownerId), fontWeight = FontWeight.SemiBold, color = itemColor(s.status))
                                        if (open && s.note.isNotBlank()) Text(s.note, style = MaterialTheme.typography.bodySmall, color = Muted)
                                    }
                                    Text(statusLabel(s.status), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold,
                                        color = when { good(s.status) -> Teal; s.status == "MISSED" -> Warn; else -> Muted }, modifier = Modifier.padding(start = 6.dp, top = 2.dp))
                                }
                                if (open) SessionActions(s)
                            }
                            dayMoved.forEach { s ->
                                Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
                                    Text(fmtTime(s.startMin), style = MaterialTheme.typography.bodySmall, color = Muted, modifier = Modifier.width(64.dp).padding(top = 2.dp))
                                    Text(nameOf(s.ownerId), color = Muted, textDecoration = TextDecoration.LineThrough, modifier = Modifier.weight(1f))
                                    Text("Moved", style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.padding(start = 6.dp, top = 2.dp))
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "Every " + (if (isTuition) "student" else "course") + " is written out in full. Tap a day to mark it done or missed, or to reschedule. " +
                    "A ⇄ name was swapped in from another day; a struck-through name moved away.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }

        if (view == "GRID") SectionCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri").forEach {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            val offset = (first.dayOfWeek.value + 1) % 7   // week starts on Saturday
            val len = first.lengthOfMonth()
            val rows = (offset + len + 6) / 7
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (c in 0..6) {
                        val dayNum = r * 7 + c - offset + 1
                        if (dayNum !in 1..len) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            val ds = first.withDayOfMonth(dayNum).toString()
                            val dayItems = items.filter { it.date == ds }.sortedBy { it.startMin }
                            val dayMoved = movedItems.filter { it.date == ds }
                            val bg = when {
                                dayItems.isEmpty() -> Color.Transparent
                                dayItems.any { it.status == "MISSED" } -> MissedBg
                                dayItems.any { it.status == "PLANNED" } -> PlannedBg
                                dayItems.any { good(it.status) } -> GoodBg
                                else -> OffBg
                            }
                            Box(
                                Modifier.weight(1f).heightIn(min = 60.dp)
                                    .background(bg, RoundedCornerShape(8.dp))
                                    .border(if (ds == selected) 2.dp else 0.dp, if (ds == selected) Teal else Color.Transparent, RoundedCornerShape(8.dp))
                                    .clickable { selected = ds }
                                    .padding(horizontal = 3.dp, vertical = 2.dp),
                                contentAlignment = Alignment.TopStart,
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text("$dayNum", style = MaterialTheme.typography.labelSmall, fontWeight = if (ds == today()) FontWeight.Bold else FontWeight.Normal, color = if (ds == today()) Teal else Color.Unspecified)
                                    dayItems.take(2).forEach { s ->
                                        Text(
                                            (if (movedIn(s.note)) "⇄" else "") + shortName(s.ownerId),
                                            style = MaterialTheme.typography.labelSmall, color = itemColor(s.status),
                                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    val extra = dayItems.size - 2
                                    if (extra > 0) Text("+$extra", style = MaterialTheme.typography.labelSmall, color = Muted)
                                    dayMoved.take(1).forEach { s ->
                                        Text("⇄${shortName(s.ownerId)}", style = MaterialTheme.typography.labelSmall, color = Muted, textDecoration = TextDecoration.LineThrough, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Text(
                "Each day lists the " + (if (isTuition) "student" else "course") + " names: accent = " + (if (isTuition) "done" else "attended") +
                    ", orange = missed, plain = still planned. A ⇄ name is a swap; a struck-through name moved to another day.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }

        val monthItems = items.filter { it.date.startsWith(month) }
        val nGood = monthItems.count { good(it.status) }
        val nMissed = monthItems.count { it.status == "MISSED" }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Stat(if (isTuition) "Done" else "Attended", "$nGood", Modifier.weight(1f), Teal)
            Stat("Missed", "$nMissed", Modifier.weight(1f), if (nMissed > 0) Warn else Color.Unspecified)
            Stat("Planned", "${monthItems.count { it.status == "PLANNED" }}", Modifier.weight(1f))
        }
        if (!isTuition) {
            val off = monthItems.count { it.status == "CANCELLED" }
            val pct = if (nGood + nMissed == 0) null else nGood * 100 / (nGood + nMissed)
            Text("Attendance this month: " + (if (pct == null) "no data yet" else "$pct%") + " · cancelled classes: $off", color = Muted)
        }

        if (view == "GRID") SectionCard(fmtDate(selected)) {
            val dayItems = items.filter { it.date == selected }.sortedBy { it.startMin }
            val dayMoved = movedItems.filter { it.date == selected }
            if (dayItems.isEmpty() && dayMoved.isEmpty()) Text(if (isTuition) "No tuition on this day." else "No classes on this day.", color = Muted)
            dayItems.forEach { s ->
                Line(
                    nameOf(s.ownerId),
                    fmtTime(s.startMin) + if (s.note.isBlank()) "" else " · " + s.note,
                    statusLabel(s.status),
                    when { good(s.status) -> Teal; s.status == "MISSED" -> Warn; else -> Muted },
                )
                SessionActions(s)
            }
            dayMoved.forEach { s ->
                Line(nameOf(s.ownerId), fmtTime(s.startMin) + " · moved to another day", "Moved", Muted)
            }
        }
    }

    items.firstOrNull { it.id == moveId }?.let { s ->
        RescheduleDialog(if (isTuition) "Reschedule tuition day" else "Reschedule class", s.startMin, { moveId = 0L }) { d, m ->
            scope.launch { if (isTuition) app.repo.moveTuitionSession(s.id, d, m, "") else app.repo.moveClassSession(s.id, d, m) }
        }
    }
}
