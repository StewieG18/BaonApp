package ph.baon.tracker

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

fun date(value: String) = LocalDate.parse(value).toEpochDay()

class LedgerTest {
    private val d = date("2024-01-31")
    @Test fun exactCentavos() {
        assertEquals(1L, parseMoney(".01"))
        assertEquals(120L, parseMoney(" 1.2 "))
        assertEquals(MAX_ENTRY, parseMoney("999999999.99"))
        assertEquals("−₱1,234.56", (-123456L).php())
        assertEquals("0.01", 1L.decimal())
        listOf("", "0", "0.00", "-1", "1.005", "1e2", "1,3", "1000000000", "9223372036854775808").forEach {
            assertNull(it, parseMoney(it))
        }
        for (n in listOf(-1L,0L)) {
            assertThrows(IllegalArgumentException::class.java) { Allowance(n,d,Frequency.Once) }
            assertThrows(IllegalArgumentException::class.java) { Expense(n,"Fare",d) }
            assertThrows(IllegalArgumentException::class.java) { Goal("Laptop",n,d) }
            assertThrows(IllegalArgumentException::class.java) { Transfer(1,n,d,true) }
        }
    }

    @Test fun oneCentShortOfGoalIsNotComplete() {
        val goal = Goal("Tuition",MAX_ENTRY,d,1)
        val book = Ledger(goals=listOf(goal), transfers=listOf(Transfer(1,MAX_ENTRY-1,d,true)),day=d)
        assertEquals(99L, book.percent(goal))
        assertEquals(100L, book.percent(goal.copy(target=1)))
        assertEquals(0L, Ledger().percent(goal))
    }

    @Test fun zeroAndOverspending() {
        val empty = Ledger(day = d)
        assertEquals(0L, empty.balance)
        assertNull(empty.top)
        val over = empty.copy(expenses = listOf(Expense(2,"Food",d), Expense(3,"Fare",d),
            Expense(2,"Food",d), Expense(100,"Other",d+1)))
        assertEquals(-7L, over.balance)
        assertEquals("Food", over.top)
    }

    @Test fun anchoredMonthEndsAndNewYear() {
        val a = Allowance(500,d,Frequency.Monthly)
        assertEquals(0L,a.count(d-1))
        assertEquals(date("2024-02-29"),a.next(d))
        assertEquals(date("2024-03-31"),a.next(date("2024-02-29")))
        assertEquals(2L,a.count(date("2024-03-30")))
        assertEquals(13L,a.count(date("2025-01-31")))
        assertEquals(date("2025-02-28"),a.next(date("2025-01-31")))
        assertEquals(14,a.dates(date("2025-02-28")).count())
        assertEquals(d,a.next(d-1))
        assertTrue(a.dates(d-1).none())
    }

    @Test fun schedulesAcrossYear() {
        val dec = date("2025-12-31")
        val a = Allowance(11,dec,Frequency.Once)
        assertEquals(1L,a.count(dec+50))
        assertNull(a.next(dec))
        assertEquals(2L,a.copy(frequency=Frequency.Daily).count(dec+1))
        val w = a.copy(frequency=Frequency.Weekly)
        assertEquals(1L,w.count(dec+6))
        assertEquals(2L,w.count(dec+7))
        assertEquals(dec+14,w.next(dec+7))
    }

    @Test fun savingsAreNetAndHistoryReconciles() {
        val goal = Goal("Book",100,d,1)
        val ledger = Ledger(listOf(Allowance(100,d-1,Frequency.Daily)),
            listOf(Expense(80,"School",d)), listOf(goal),
            listOf(Transfer(1,90,d,true),Transfer(1,20,d,false),Transfer(2,50,d,true)),d)
        assertEquals(0L,ledger.balance)
        assertEquals(120L,ledger.saved)
        assertEquals(70L,ledger.inGoal(1))
        assertEquals(.7f,ledger.progress(goal),.001f)
        assertEquals(1f,ledger.progress(goal.copy(target=50)),0f)
        assertEquals(ledger.balance,ledger.history().sumOf { it.change })
        assertEquals(2,ledger.history(2).size)
    }
}
