package ph.baon.tracker

import java.io.OutputStream
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Bar(val label: String, val amount: Long)
data class Summary(val days: List<Bar>, val months: List<Bar>, val previous: Long) {
    val current = days.total { it.amount }
    val difference = current - previous
}

fun Ledger.summary(): Summary {
    val monday = day - day.date().dayOfWeek.value + 1
    fun range(start: Long, end: Long) = posted.filter { it.day in start until end }.total { it.amount }
    val days = (0L..6L).map { index ->
        val date = monday + index
        Bar(date.date().format(DateTimeFormatter.ofPattern("EEE",Locale.US)),range(date,date+1))
    }
    val months = (5L downTo 0L).map { index ->
        val start = monthStart.date().minusMonths(index)
        Bar(start.format(DateTimeFormatter.ofPattern("MMM",Locale.US)),
            range(start.toEpochDay(),start.plusMonths(1).toEpochDay()))
    }
    return Summary(days, months, range(monday-7,monday))
}

data class Achievements(val streak: Int, val best: Int, val badges: List<String>)

fun Ledger.achievements(): Achievements {
    val positiveDays = transfers.filter { it.day <= day }.groupBy { it.day }
        .filterValues { group -> group.total { it.saved } > 0 }.keys.sorted()
    var run = 0
    var best = 0
    var last = Long.MIN_VALUE
    positiveDays.forEach {
        run = if (it == last + 1) run + 1 else 1
        last = it
        best = maxOf(best,run)
    }
    val current = if (last >= day-1) run else 0
    val badges = buildList {
        if (best >= 1) add("First saver")
        if (best >= 3) add("Three days")
        if (best >= 7) add("Full week")
        if (goals.any { inGoal(it.id) >= it.target }) add("Goal reached")
    }
    return Achievements(current, best, badges)
}

private fun csvText(text: String): String {
    val safe = if (text.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) "'$text" else text
    return "\"" + safe.replace("\"", "\"\"") + "\""
}

fun Ledger.writeCsv(output: OutputStream) {
    output.bufferedWriter(Charsets.UTF_8).use { writer ->
        writer.write("Date,Type,Name or category,Note,Change (PHP)\r\n")
        history().forEach { row ->
            val type = when {
                row.allowance != null -> "Allowance"
                row.expense != null -> "Expense"
                else -> row.detail
            }
            val detail = if (row.expense != null || row.allowance != null) row.detail else ""
            writer.write("${row.day.date()},${csvText(type)},${csvText(row.title)},${csvText(detail)},${row.change.decimal()}\r\n")
        }
    }
}
