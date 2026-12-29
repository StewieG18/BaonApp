package ph.baon.tracker

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class RoomTest {
    private val db = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, BaonDb::class.java
    ).build()
    private val dao = db.books()
    @After fun close() = db.close()

    @Test fun editDeleteAndRecurringSnapshot() = runBlocking {
        dao.put(Allowance(150,100,Frequency.Weekly))
        val old = dao.allowances().single()
        assertEquals(300L,dao.snapshot(107).balance)
        assertEquals(300L,dao.snapshot(107).balance)
        dao.put(old.copy(amount=125))
        assertEquals(250L,dao.snapshot(107).balance)
        dao.delete(old)
        assertEquals(0L,dao.snapshot(107).balance)
    }

    @Test fun billIsPaidOnceAndSafeAmountStable() = runBlocking {
        dao.put(Allowance(10000,1,Frequency.Weekly))
        val id = dao.bill(Bill("Fee",3000,2))
        assertEquals(1000L, dao.snapshot(1).safe)
        dao.payBill(id,1)
        assertTrue(runCatching { dao.payBill(id,1) }.isFailure)
        val paid = dao.snapshot(1)
        assertEquals(1000L,paid.safe)
        assertEquals(paid.expenses.single().id,paid.bills.single().expenseId)
        assertEquals(7000L,paid.balance)
    }

    @Test fun atomicSweepAndPartialPayments() = runBlocking {
        val jan = java.time.LocalDate.of(2025,1,1).toEpochDay()
        dao.put(Allowance(5000,jan-1,Frequency.Once))
        val id = dao.debt(Debt("Kai",1000,true,jan))
        dao.repay(Repayment(id,300,jan))
        assertTrue(runCatching { dao.repay(Repayment(id,701,jan)) }.isFailure)
        assertEquals(4300L,dao.snapshot(jan).surplus)
        val goal = dao.goal(Goal("Tablet",5000,jan+30))
        dao.sweep(jan,goal,4300)
        assertTrue(runCatching { dao.sweep(jan,goal,4300) }.isFailure)
        val result = dao.snapshot(jan)
        assertEquals(0L,result.balance)
        assertEquals(4300L,result.saved)
        assertEquals(1,result.reviews.size)
    }

    @Test fun transfersAndReceiptPersist() = runBlocking {
        val id = dao.goal(Goal("Book",500,10))
        dao.expense(Expense(120,"Food",1,"Canteen","image.jpg"))
        dao.transfer(Transfer(id,200,2,true))
        dao.transfer(Transfer(id,50,3,false))
        assertTrue(runCatching { dao.transfer(Transfer(id,151,4,false)) }.isFailure)
        assertEquals(-270L,dao.snapshot(5).balance)
        assertEquals(150L,dao.snapshot(5).inGoal(id))
        assertEquals("image.jpg",dao.expenses().single().receipt)
    }
}
