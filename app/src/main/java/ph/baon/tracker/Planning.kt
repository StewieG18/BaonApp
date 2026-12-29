package ph.baon.tracker

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity
data class Preset(@PrimaryKey val slot: Int, val name: String, val amount: Long, val category: String) {
    init { require(amount in 1..MAX_ENTRY && name.isNotBlank() && category.isNotBlank()) }
}

val defaults = listOf(Preset(1,"Fare",1500,"Fare"),Preset(2,"Lunch",8000,"Food"),Preset(3,"Printing",500,"Printing"))

@Entity
data class Budget(@PrimaryKey val category: String, val cap: Long) {
    init { require(cap in 1..MAX_ENTRY && category.isNotBlank()) }
    fun threshold(used: Long) = when {
        used >= cap -> 100
        used * 5 >= cap * 4 -> 80
        else -> 0
    }
}

@Entity(
    foreignKeys = [ForeignKey(entity = Expense::class, parentColumns = ["id"], childColumns = ["expenseId"])],
    indices = [Index(value = ["expenseId"], unique = true)]
)
data class Bill(val name: String, val amount: Long, val due: Long, val expenseId: Long? = null,
                @PrimaryKey(autoGenerate = true) val id: Long = 0) {
    init { require(amount in 1..MAX_ENTRY && name.isNotBlank()) }
    fun weekly(day: Long): Long {
        if (expenseId != null) return 0
        val weeks = ((due - day + 6) / 7).coerceAtLeast(1)
        return (amount + weeks - 1) / weeks
    }
}

@Entity
data class Debt(val person: String, val amount: Long, val lent: Boolean, val day: Long,
                @PrimaryKey(autoGenerate = true) val id: Long = 0) {
    init { require(amount in 1..MAX_ENTRY && person.isNotBlank()) }
    fun effect(cents: Long) = if (lent) -cents else cents
}

@Entity(
    foreignKeys = [ForeignKey(entity = Debt::class, parentColumns = ["id"], childColumns = ["debtId"])],
    indices = [Index("debtId")]
)
data class Repayment(val debtId: Long, val amount: Long, val day: Long, @PrimaryKey(autoGenerate = true) val id: Long = 0) {
    init { require(amount in 1..MAX_ENTRY) }
}

@Entity
data class MonthReview(@PrimaryKey val endDay: Long)

fun dailyLimit(balance: Long, reserved: Long, days: Long): Long =
    if (days <= 0 || balance <= reserved) 0 else (balance - reserved) / days

fun Ledger.used(limit: Budget): Long = posted.filter {
    it.day >= monthStart && it.category.equals(limit.category, ignoreCase = true)
}.total { it.amount }

fun Ledger.outstanding(debt: Debt) = debt.amount -
    repayments.filter { it.debtId == debt.id && it.day <= day }.total { it.amount }

val Ledger.monthStart get() = day.date().withDayOfMonth(1).toEpochDay()
val Ledger.nextPayment get() = allowances.mapNotNull { it.next(day) }.minOrNull()
val Ledger.reserved get() = bills.filter { it.expenseId == null && it.due < (nextPayment ?: Long.MAX_VALUE) }.total { it.amount }
val Ledger.safe get() = nextPayment?.let { dailyLimit(balance, reserved, it-day) }

// Only offer last month's net surplus, once, limited to today's unreserved cash.
val Ledger.surplus: Long get() {
    val end = monthStart - 1
    if (reviews.any { it.endDay == end } || balance <= reserved) return 0
    val closing = copy(day = end).balance
    val opening = copy(day = monthStart.date().minusMonths(1).toEpochDay() - 1).balance
    return minOf(closing - opening.coerceAtLeast(0), balance - reserved, MAX_ENTRY).coerceAtLeast(0)
}
