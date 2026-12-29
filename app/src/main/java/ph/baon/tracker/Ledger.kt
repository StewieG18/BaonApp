package ph.baon.tracker

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

fun parseMoney(text: String): Long? {
    val clean = text.trim()
    if (!Regex("""(?:[0-9]+(?:\.[0-9]{1,2})?|\.[0-9]{1,2})""").matches(clean)) return null
    return runCatching { BigDecimal(clean).movePointRight(2).longValueExact() }
        .getOrNull()?.takeIf { it in 1..MAX_ENTRY }
}

// Leave ample headroom for thousands of recurring payments.
const val MAX_ENTRY = 99_999_999_999L
fun Long.decimal() = BigDecimal.valueOf(this, 2).toPlainString()
fun Long.php(): String = (if (this < 0) "−" else "") + "₱" +
    String.format(Locale.US, "%,.2f", BigDecimal.valueOf(this, 2).abs())
fun Long.date(): LocalDate = LocalDate.ofEpochDay(this)
fun Long.pretty(): String = date().format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
fun today() = LocalDate.now().toEpochDay()

enum class Frequency(val title: String) {
    Once("One-time"), Daily("Daily"), Weekly("Weekly"), Monthly("Monthly")
}

@Entity
data class Allowance(
    val amount: Long, val start: Long, val frequency: Frequency,
    @PrimaryKey(autoGenerate = true) val id: Long = 0
) {
    init { require(amount in 1..MAX_ENTRY) }

    // Compute from the original anchor so Jan 31 -> Feb 28 -> Mar 31.
    private fun occurrence(index: Long) = when (frequency) {
        Frequency.Once -> start
        Frequency.Daily -> start + index
        Frequency.Weekly -> start + index * 7
        Frequency.Monthly -> start.date().plusMonths(index).toEpochDay()
    }

    fun count(day: Long): Long {
        if (day < start) return 0
        return when (frequency) {
            Frequency.Once -> 1
            Frequency.Daily -> day - start + 1
            Frequency.Weekly -> (day - start) / 7 + 1
            Frequency.Monthly -> {
                val months = ChronoUnit.MONTHS.between(
                    start.date().withDayOfMonth(1), day.date().withDayOfMonth(1)
                )
                if (occurrence(months) <= day) months + 1 else months
            }
        }
    }

    fun next(day: Long): Long? =
        if (frequency == Frequency.Once && start <= day) null else occurrence(count(day))

    fun dates(day: Long) = (count(day) - 1 downTo 0L).asSequence().map(::occurrence)
}

@Entity
data class Expense(
    val amount: Long, val category: String, val day: Long, val note: String = "",
    val receipt: String? = null, @PrimaryKey(autoGenerate = true) val id: Long = 0
) {
    init { require(amount in 1..MAX_ENTRY && category.isNotBlank()) }
}

@Entity
data class Goal(
    val name: String, val target: Long, val deadline: Long,
    @PrimaryKey(autoGenerate = true) val id: Long = 0
) {
    init { require(name.isNotBlank() && target in 1..MAX_ENTRY) }
}

@Entity(
    foreignKeys = [ForeignKey(entity = Goal::class, parentColumns = ["id"], childColumns = ["goalId"])],
    indices = [Index("goalId")]
)
data class Transfer(
    val goalId: Long, val amount: Long, val day: Long, val deposit: Boolean,
    @PrimaryKey(autoGenerate = true) val id: Long = 0
) {
    init { require(amount in 1..MAX_ENTRY) }
    val saved get() = if (deposit) amount else -amount
}

data class Entry(
    val title: String, val detail: String, val change: Long, val day: Long,
    val expense: Expense? = null, val allowance: Allowance? = null
)

fun <T> Iterable<T>.total(value: (T) -> Long) = fold(0L) { sum, item -> Math.addExact(sum, value(item)) }

data class Ledger(
    val allowances: List<Allowance> = emptyList(),
    val expenses: List<Expense> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
    val day: Long = today(),
    val presets: List<Preset> = emptyList(),
    val budgets: List<Budget> = emptyList(),
    val bills: List<Bill> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val repayments: List<Repayment> = emptyList(),
    val reviews: List<MonthReview> = emptyList()
) {
    val income = allowances.total { Math.multiplyExact(it.count(day), it.amount) }
    val posted = expenses.filter { it.day <= day }
    val spent = posted.total { it.amount }
    val saved = transfers.filter { it.day <= day }.total { it.saved }
    val debtChange = debts.filter { it.day <= day }.total { it.effect(outstanding(it)) }
    val balance = Math.addExact(Math.subtractExact(Math.subtractExact(income, spent), saved), debtChange)
    val buttons = defaults.map { default -> presets.find { it.slot == default.slot } ?: default }
    val top = posted.groupBy { it.category.lowercase() }.mapValues { (_, items) -> items.total { it.amount } }
        .maxByOrNull { it.value }?.key?.let { key -> posted.first { it.category.lowercase() == key }.category }
    fun inGoal(id: Long) = transfers.filter { it.goalId == id && it.day <= day }.total { it.saved }
    fun progress(goal: Goal) = (inGoal(goal.id).toFloat() / goal.target).coerceIn(0f, 1f)
    fun percent(goal: Goal) = inGoal(goal.id).coerceIn(0,goal.target) * 100 / goal.target

    fun history(limit: Int = Int.MAX_VALUE): List<Entry> = buildList {
        posted.forEach {
            add(Entry(it.category, it.note, -it.amount, it.day, expense = it))
        }
        val names = goals.associate { it.id to it.name }
        transfers.filter { it.day <= day }.forEach {
            add(Entry(names[it.goalId].orEmpty(), if (it.deposit) "Deposit" else "Withdrawal", -it.saved, it.day))
        }
        debts.filter { it.day <= day }.forEach { debt ->
            add(Entry(debt.person, if (debt.lent) "Lent" else "Borrowed", debt.effect(debt.amount), debt.day))
            repayments.filter { it.debtId == debt.id && it.day <= day }.forEach {
                add(Entry(debt.person, if (debt.lent) "Repayment received" else "Repayment made",
                    -debt.effect(it.amount), it.day))
            }
        }
        allowances.forEach { a ->
            a.dates(day).take(limit).forEach {
                add(Entry("Allowance", a.frequency.title, a.amount, it, allowance = a))
            }
        }
    }.sortedByDescending { it.day }.take(limit)
}
