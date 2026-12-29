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
