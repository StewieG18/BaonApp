package ph.baon.tracker

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.map

@Dao
abstract class Books {
    @Upsert abstract suspend fun put(value: Allowance)
    @Delete abstract suspend fun delete(value: Allowance)
    @Insert abstract suspend fun expense(value: Expense): Long
    @Insert abstract suspend fun goal(value: Goal): Long
    @Insert protected abstract suspend fun insertTransfer(value: Transfer)
    @Query("SELECT * FROM Allowance ORDER BY id DESC") abstract suspend fun allowances(): List<Allowance>
    @Query("SELECT * FROM Expense ORDER BY day DESC, id DESC") abstract suspend fun expenses(): List<Expense>
    @Query("SELECT * FROM Goal ORDER BY deadline") abstract suspend fun goals(): List<Goal>
    @Query("SELECT * FROM Transfer ORDER BY id DESC") abstract suspend fun transfers(): List<Transfer>

    @Upsert abstract suspend fun preset(value: Preset)
    @Upsert abstract suspend fun budget(value: Budget)
    @Insert abstract suspend fun bill(value: Bill): Long
    @Insert abstract suspend fun debt(value: Debt): Long
    @Insert protected abstract suspend fun insertPayment(value: Repayment)
    @Insert abstract suspend fun reviewed(value: MonthReview)
    @Query("SELECT * FROM Preset") abstract suspend fun presets(): List<Preset>
    @Query("SELECT * FROM Budget ORDER BY category") abstract suspend fun budgets(): List<Budget>
    @Query("SELECT * FROM Bill ORDER BY expenseId IS NOT NULL, due") abstract suspend fun bills(): List<Bill>
    @Query("SELECT * FROM Debt ORDER BY id DESC") abstract suspend fun debts(): List<Debt>
    @Query("SELECT * FROM Repayment ORDER BY id DESC") abstract suspend fun repayments(): List<Repayment>
    @Query("SELECT * FROM MonthReview") abstract suspend fun reviews(): List<MonthReview>
    @Query("UPDATE Bill SET expenseId = :expense WHERE id = :id AND expenseId IS NULL")
    protected abstract suspend fun attach(id: Long, expense: Long): Int

    @Transaction
    open suspend fun payBill(id: Long, day: Long): Long {
        val bill = bills().first { it.id == id }
        require(bill.expenseId == null) { "Already paid." }
        val expenseId = expense(Expense(bill.amount, "School", day, bill.name))
        check(attach(id, expenseId) == 1)
        return expenseId
    }

    @Query("SELECT * FROM Expense WHERE id = :id")
    protected abstract suspend fun expenseById(id: Long): Expense?
    @Query("UPDATE Bill SET expenseId = NULL WHERE expenseId = :id")
    protected abstract suspend fun reopenBill(id: Long)
    @Delete protected abstract suspend fun deleteExpense(item: Expense): Int

    // Remove just the selected row. Reopen its bill in the same transaction so
    // no observer sees the cash restored without the corresponding reservation.
    @Transaction
    open suspend fun undoExpense(id: Long): Expense? {
        val item = expenseById(id) ?: return null
        reopenBill(id)
        check(deleteExpense(item) == 1)
        return item
    }

    @Transaction
    open suspend fun repay(value: Repayment) {
        val book = snapshot(value.day)
        val debt = book.debts.first { it.id == value.debtId }
        require(value.day >= debt.day && value.amount <= book.outstanding(debt)) {
            "Payment exceeds the remaining debt."
        }
        insertPayment(value)
    }

    @Transaction
    open suspend fun sweep(day: Long, goalId: Long, expected: Long) {
        val book = snapshot(day)
        require(book.surplus == expected && expected > 0) { "Balance changed. Review the new amount." }
        reviewed(MonthReview(book.monthStart - 1))
        transfer(Transfer(goalId, expected, day, true))
    }

    @Transaction
    open suspend fun snapshot(day: Long) = Ledger(allowances(), expenses(), goals(), transfers(), day,
        presets(), budgets(), bills(), debts(), repayments(), reviews())

    @Transaction
    open suspend fun transfer(value: Transfer) {
        val ledger = snapshot(value.day)
        if (!value.deposit) require(value.amount <= ledger.inGoal(value.goalId)) {
            "That exceeds the amount saved in this goal."
        }
        insertTransfer(value)
    }
}

@Database(entities = [Allowance::class, Expense::class, Goal::class, Transfer::class,
    Preset::class, Budget::class, Bill::class, Debt::class, Repayment::class, MonthReview::class],
    version = 2, autoMigrations = [AutoMigration(from = 1, to = 2)])
abstract class BaonDb : RoomDatabase() {
    abstract fun books(): Books
    fun watch(day: Long) = invalidationTracker.createFlow("Allowance", "Expense", "Goal", "Transfer",
        "Preset", "Budget", "Bill", "Debt", "Repayment", "MonthReview")
        .map { books().snapshot(day) }

    companion object {
        @Volatile private var instance: BaonDb? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, BaonDb::class.java, "baon.db")
                .build().also { instance = it }
        }
    }
}
