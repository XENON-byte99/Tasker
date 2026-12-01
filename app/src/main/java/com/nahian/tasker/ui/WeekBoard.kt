@file:OptIn(ExperimentalMaterial3Api::class)

package com.nahian.tasker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.nahian.tasker.core.fmtTime
import com.nahian.tasker.core.today
import java.time.LocalDate

/**
 * The whole week of tuitions on the Home screen, Saturday to Friday, every day together.
 * Today's row is highlighted, swapped-in days are marked with a ⇄, and a day a class was
 * moved away from shows the student struck through.
 */
@Composable
fun TuitionWeekBoard(nav: NavController) {
    val app = taskerApp()
    val tuitions by rememberFlow { app.dao.flowTuitions() }
    val tSessions by rememberFlow { app.dao.flowTuitionSessions() }
    if (tuitions.isEmpty()) return

    val skin = Skins.current
    val todayStr = today()
    val todayD = LocalDate.now()
    // Week starts on Saturday (weekday 6). Offset of a date from that Saturday is (value + 1) % 7.
    val weekStart = todayD.minusDays(((todayD.dayOfWeek.value + 1) % 7).toLong())
    val labels = listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri")

    SectionCard("This week") {
        for (i in 0..6) {
            val d = weekStart.plusDays(i.toLong())
            val ds = d.toString()
            val isToday = ds == todayStr
            val daySessions = tSessions
                .filter { it.date == ds && tuitions.any { t -> t.id == it.tuitionId } }
                .sortedBy { it.startMin }
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isToday) AccentBg else Color.Transparent)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    labels[i] + if (isToday) " · today" else "",
                    Modifier.width(76.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                    color = if (isToday) Teal else Muted,
                )
                if (daySessions.isEmpty()) {
                    Text("—", style = MaterialTheme.typography.bodySmall, color = Muted)
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        daySessions.forEach { s ->
                            val t = tuitions.first { it.id == s.tuitionId }
                            val moved = s.status == "MOVED"
                            val swappedIn = s.note.startsWith("Rescheduled from")
                            val bg = when { s.status == "DONE" -> skin.goodBg; s.status == "MISSED" -> skin.warnBg; else -> skin.chipBg }
                            val fg = when { s.status == "DONE" -> Teal; s.status == "MISSED" -> Warn; moved -> Muted; else -> skin.text }
                            Box(
                                Modifier.clip(RoundedCornerShape(12.dp)).background(bg)
                                    .clickable { nav.navigate("tuition/${s.tuitionId}") }
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    (if (swappedIn || moved) "⇄ " else "") + t.name + " · " + fmtTime(s.startMin),
                                    style = MaterialTheme.typography.labelSmall, color = fg,
                                    textDecoration = if (moved) TextDecoration.LineThrough else null,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
        Text(
            "Saturday to Friday. Tap a class to open it. ⇄ marks a swapped day; struck-through means moved away.",
            style = MaterialTheme.typography.bodySmall, color = Muted,
        )
    }
}
