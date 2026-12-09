package dev.habitsync.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import dev.habitsync.data.AppState
import dev.habitsync.data.Checks
import dev.habitsync.data.Habit
import dev.habitsync.data.Stats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")

@Composable
fun StatsScreen(state: AppState, modifier: Modifier) {
    val today = LocalDate.now()
    if (state.habits.isEmpty()) {
        Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
            Text("Add some habits and your stats will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val ordered = state.habits.filter { it.active } + state.habits.filter { !it.active }
    LazyColumn(
        modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { DailyCard(state, today) }
        items(ordered, key = { it.id }) { HabitCard(it, state.checks, today) }
    }
}

// ---------------------------------------------------------------- last 14 days

@Composable
private fun DailyCard(state: AppState, today: LocalDate) {
    val days = remember(state.habits, state.checks, today) { Stats.daily(state, today, 14) }
    var selected by remember { mutableStateOf(days.lastIndex) }
    val thisWeek = days.takeLast(7).let { w -> rate(w.sumOf { it.second }, w.sumOf { it.third }) }
    val lastWeek = days.take(7).let { w -> rate(w.sumOf { it.second }, w.sumOf { it.third }) }

    StatsCard {
        Text("Last 14 days", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(thisWeek?.let { "${(it * 100).roundToInt()}%" } ?: "–", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.width(8.dp))
            Text(
                "of habits done this week" + (lastWeek?.let { " · ${(it * 100).roundToInt()}% the week before" } ?: ""),
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(12.dp))

        val barColor = MaterialTheme.colorScheme.primary
        val highlight = MaterialTheme.colorScheme.surfaceVariant
        val axis = MaterialTheme.colorScheme.outlineVariant
        val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
        val textMeasurer = rememberTextMeasurer()
        val labelStyle = MaterialTheme.typography.labelSmall
        val description = days.joinToString("; ") { (d, done, total) -> "${d.format(dayFmt)}: $done of $total" }

        Canvas(
            Modifier.fillMaxWidth().height(140.dp)
                .semantics { contentDescription = "Habits done per day. $description" }
                .pointerInput(days) {
                    detectTapGestures { p -> selected = (p.x / (size.width / days.size)).toInt().coerceIn(0, days.lastIndex) }
                }
        ) {
            val labelH = 18.dp.toPx()
            val chartH = size.height - labelH
            val slot = size.width / days.size
            val gap = maxOf(2.dp.toPx(), slot * 0.3f)
            val barW = slot - gap
            val r = minOf(4.dp.toPx(), barW / 2)

            // selected column highlight (sits behind the bar)
            drawRoundRect(highlight, Offset(selected * slot + 1, 0f), Size(slot - 2, chartH), CornerRadius(6.dp.toPx()))

            days.forEachIndexed { i, (d, done, total) ->
                val x = i * slot + gap / 2
                if (total > 0 && done > 0) {
                    val h = (chartH - 4.dp.toPx()) * done / total
                    drawPath(topRoundedBar(x, chartH - h, barW, h, r), barColor)
                }
                val label = d.dayOfWeek.name.first().toString()
                val m = textMeasurer.measure(
                    label,
                    labelStyle.copy(color = labelColor, fontWeight = if (i == selected) FontWeight.Bold else null),
                )
                drawText(m, topLeft = Offset(i * slot + (slot - m.size.width) / 2, chartH + (labelH - m.size.height) / 2))
            }
            drawLine(axis, Offset(0f, chartH), Offset(size.width, chartH), strokeWidth = 1.dp.toPx())
        }
        val (d, done, total) = days[selected]
        Text(
            "${dayLabel(d, today)}: $done of $total done",
            Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A bar with 4dp rounded top corners and a square base anchored to the baseline. */
private fun topRoundedBar(x: Float, y: Float, w: Float, h: Float, r: Float): Path {
    val rr = minOf(r, h)
    return Path().apply {
        moveTo(x, y + h)
        lineTo(x, y + rr)
        quadraticTo(x, y, x + rr, y)
        lineTo(x + w - rr, y)
        quadraticTo(x + w, y, x + w, y + rr)
        lineTo(x + w, y + h)
        close()
    }
}

// ---------------------------------------------------------------- per habit

@Composable
private fun HabitCard(habit: Habit, checks: Checks, today: LocalDate) {
    val s = remember(habit, checks, today) { Stats.forHabit(habit, checks, today) }
    StatsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(habit.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (!habit.active) {
                Text("Archived", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            val unit = if (habit.daily) "days" else "weeks"
            Tile("Streak", "${s.currentStreak}", unit, Modifier.weight(1f))
            Tile("Best", "${s.bestStreak}", unit, Modifier.weight(1f))
            Tile("30 days", pct(s.rate30), null, Modifier.weight(1f))
            Tile("All time", pct(s.rateAll), null, Modifier.weight(1f))
        }
        Spacer(Modifier.height(16.dp))
        Heatmap(habit, checks, today)
    }
}

@Composable
private fun Tile(label: String, value: String, unit: String?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineSmall)
            if (unit != null) {
                Text(
                    " $unit",
                    Modifier.padding(bottom = 3.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** GitHub-style grid: one column per week (Mon at top), as many weeks as fit, ending this week. */
@Composable
private fun Heatmap(habit: Habit, checks: Checks, today: LocalDate) {
    val done = MaterialTheme.colorScheme.primary
    // "Not done" must stay visible against the card in both themes.
    val empty = if (androidx.compose.foundation.isSystemInDarkTheme())
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    else MaterialTheme.colorScheme.surfaceContainerHighest
    val ring = MaterialTheme.colorScheme.onSurface
    val beforeStart = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall
    val textMeasurer = rememberTextMeasurer()
    val start = LocalDate.parse(habit.created)
    var selected by remember { mutableStateOf<LocalDate?>(null) }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = 12.dp
        val gap = 3.dp
        val weeks = ((maxWidth + gap) / (cell + gap)).toInt().coerceIn(1, 53)
        val firstMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(weeks - 1L)
        val shown = (0 until weeks * 7).map { firstMonday.plusDays(it.toLong()) }.filter { !it.isAfter(today) }
        val doneCount = shown.count { Stats.isDone(checks, habit.id, it) }
        val showsBeforeStart = shown.any { it.isBefore(start) }

        Column {
            Canvas(
                Modifier.fillMaxWidth().height(cell * 7 + gap * 6 + 16.dp)
                    .semantics {
                        contentDescription = "${habit.name}: done on $doneCount of the last ${shown.size} days"
                    }
                    .pointerInput(firstMonday, weeks) {
                        detectTapGestures { p ->
                            val step = (cell + gap).toPx()
                            val col = (p.x / step).toInt()
                            val row = ((p.y - 16.dp.toPx()) / step).toInt()
                            if (col in 0 until weeks && row in 0..6) {
                                val d = firstMonday.plusDays(col * 7L + row)
                                selected = if (d.isAfter(today) || d == selected) null else d
                            }
                        }
                    }
            ) {
                val c = cell.toPx()
                val step = (cell + gap).toPx()
                val top = 16.dp.toPx()
                var lastMonth = -1
                for (w in 0 until weeks) {
                    val weekStart = firstMonday.plusWeeks(w.toLong())
                    // month label above the first week that starts in a new month
                    if (weekStart.monthValue != lastMonth && w < weeks - 1) {
                        if (lastMonth != -1 || weekStart.dayOfMonth <= 7) {
                            val m = textMeasurer.measure(
                                weekStart.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                                labelStyle.copy(color = labelColor),
                            )
                            drawText(m, topLeft = Offset(w * step, 0f))
                        }
                        lastMonth = weekStart.monthValue
                    }
                    for (d in 0..6) {
                        val date = weekStart.plusDays(d.toLong())
                        if (date.isAfter(today)) continue
                        val o = Offset(w * step, top + d * step)
                        when {
                            Stats.isDone(checks, habit.id, date) ->
                                drawRoundRect(done, o, Size(c, c), CornerRadius(2.dp.toPx()))
                            // Before the habit existed: hollow, so it can't be mistaken for a miss.
                            date.isBefore(start) -> {
                                val s = 1.dp.toPx()
                                drawRoundRect(
                                    beforeStart, o + Offset(s / 2, s / 2), Size(c - s, c - s),
                                    CornerRadius(2.dp.toPx()), style = Stroke(s),
                                )
                            }
                            else -> drawRoundRect(empty, o, Size(c, c), CornerRadius(2.dp.toPx()))
                        }
                        if (date == today || date == selected) {
                            drawRoundRect(
                                ring, o - Offset(1.dp.toPx(), 1.dp.toPx()),
                                Size(c + 2.dp.toPx(), c + 2.dp.toPx()), CornerRadius(3.dp.toPx()),
                                style = Stroke(1.5.dp.toPx()),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val sel = selected
                if (sel != null) {
                    val isDone = Stats.isDone(checks, habit.id, sel)
                    Text(
                        "${sel.format(dayFmt)}: " + when {
                            isDone -> "done"
                            sel.isBefore(start) -> "before you started"
                            else -> "not done"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = labelColor,
                    )
                } else {
                    LegendSwatch(done); Text(" Done   ", style = MaterialTheme.typography.bodySmall, color = labelColor)
                    LegendSwatch(empty); Text(" Not done", style = MaterialTheme.typography.bodySmall, color = labelColor)
                    if (showsBeforeStart) {
                        Text("   ", style = MaterialTheme.typography.bodySmall)
                        LegendSwatch(beforeStart, hollow = true)
                        Text(" Before start", style = MaterialTheme.typography.bodySmall, color = labelColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun LegendSwatch(color: Color, hollow: Boolean = false) {
    val shape = RoundedCornerShape(2.dp)
    Box(
        Modifier.size(10.dp).clip(shape)
            .then(if (hollow) Modifier.border(1.dp, color, shape) else Modifier.background(color))
    )
}

@Composable
private fun StatsCard(content: @Composable () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}

private fun rate(done: Int, total: Int): Float? = if (total == 0) null else done.toFloat() / total

private fun pct(f: Float?) = f?.let { "${(it * 100).roundToInt()}%" } ?: "–"
