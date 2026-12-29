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

    @Transaction
    open suspend fun snapshot(day: Long) = Ledger(allowances(), expenses(), goals(), transfers(), day)

    @Transaction
    open suspend fun transfer(value: Transfer) {
        val ledger = snapshot(value.day)
        if (!value.deposit) require(value.amount <= ledger.inGoal(value.goalId)) {
            "That exceeds the amount saved in this goal."
        }
        insertTransfer(value)
    }
}

@Database(entities = [Allowance::class, Expense::class, Goal::class, Transfer::class], version = 1)
abstract class BaonDb : RoomDatabase() {
    abstract fun books(): Books
    fun watch(day: Long) = invalidationTracker.createFlow("Allowance", "Expense", "Goal", "Transfer")
        .map { books().snapshot(day) }

    companion object {
        @Volatile private var instance: BaonDb? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, BaonDb::class.java, "baon.db")
                .build().also { instance = it }
        }
    }
}
