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

    @Test fun undoTargetsOneOfTwoIdenticalPurchasesAndIsIdempotent() = runBlocking {
        val fare = Expense(1500,"Fare",1,"Fare")
        val first = dao.expense(fare)
        val second = dao.expense(fare)
        val limit = Budget("Fare",3000)
        assertEquals(100,limit.threshold(dao.snapshot(1).used(limit)))
        assertEquals(fare.copy(id=first),dao.undoExpense(first))
        assertNull(dao.undoExpense(first))
        val remaining = dao.snapshot(1)
        assertEquals(second,remaining.expenses.single().id)
        assertEquals(-1500L,remaining.balance)
        assertEquals(0,limit.threshold(remaining.used(limit)))
        dao.undoExpense(second)
        val empty = dao.snapshot(1)
        assertEquals(0L,empty.balance)
        assertEquals(0L,empty.spent)
        assertNull(empty.top)
        assertTrue(empty.history().isEmpty())
    }

    @Test fun undoReopensOnlyTheLinkedSchoolBill() = runBlocking {
        dao.put(Allowance(10000,1,Frequency.Weekly))
        val bill = dao.bill(Bill("Fee",1000,2))
        val other = dao.bill(Bill("Fee",1000,2))
        val payment = dao.payBill(bill,1)
        val otherPayment = dao.payBill(other,1)
        val safe = dao.snapshot(1).safe
        dao.undoExpense(payment)
        val result = dao.snapshot(1)
        assertEquals(9000L,result.balance)
        assertEquals(1000L,result.reserved)
        assertEquals(safe,result.safe)
        assertNull(result.bills.first { it.id == bill }.expenseId)
        assertEquals(otherPayment,result.bills.first { it.id == other }.expenseId)
        dao.payBill(bill,1)
        assertNull(dao.undoExpense(payment))
        assertEquals(8000L,dao.snapshot(1).balance)
        assertEquals(2,dao.expenses().size)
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
