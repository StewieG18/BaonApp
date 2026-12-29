package ph.baon.tracker

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.ZonedDateTime

class InsightTest {
    private val d = date("2025-01-01")
    @Test fun monthlyAndWeeklyTotalsCrossYears() {
        val result = Ledger(day=d, expenses=listOf(
            Expense(200,"Food",d),Expense(600,"Bus",d-2),Expense(100,"Fare",d-3),
            Expense(20,"School",d-9),Expense(1,"Other",d-10),Expense(1000,"Food",d+1)
        )).summary()
        assertEquals(800L,result.current)
        assertEquals(120L,result.previous)
        assertEquals(680L,result.difference)
        assertEquals(600L,result.days.first().amount)
        assertEquals(200L,result.months.last().amount)
        assertEquals(Bar("Dec",721),result.months[4])
        assertEquals(0L,Ledger(day=d).summary().current)
    }

    @Test fun dailyStreakNetWithdrawalsAndBreaks() {
        val transfers = (1L..7L).map { Transfer(1,100,d-it,true) }
        val book = Ledger(day=d,goals=listOf(Goal("Shoes",700,d,1)),transfers=transfers)
        val rewards = book.achievements()
        assertEquals(7,rewards.streak)
        assertEquals(4,rewards.badges.size)
        assertEquals(0,book.copy(day=d+1).achievements().streak)
        val spent = book.copy(transfers=transfers+Transfer(1,100,d-3,false)).achievements()
        assertEquals(2,spent.streak)
        assertEquals(4,spent.best)
        assertFalse("Goal reached" in spent.badges)
        assertEquals(0,Ledger(day=d).achievements().best)
    }

    @Test fun csvSignedAmountsAndEscaping() {
        val out = ByteArrayOutputStream()
        val book = Ledger(day=d,allowances=listOf(Allowance(155,d-1,Frequency.Daily)),
            expenses=listOf(Expense(50,"Food",d,"=A1,\"hi\"\nnext")),debts=listOf(Debt("Kai",200,true,d,1)),
            repayments=listOf(Repayment(1,20,d)),transfers=listOf(Transfer(1,90,d,true),Transfer(1,10,d,false)))
        book.writeCsv(out)
        val text = out.toString("UTF-8")
        assertTrue(text.contains("\"'=A1,\"\"hi\"\"\nnext\",-0.50"))
        val rows = text.trim().split("\r\n").drop(1)
        assertEquals(7, rows.size)
        assertEquals(book.balance,rows.sumOf { it.substringAfterLast(",").toBigDecimal().movePointRight(2).longValueExact() })
    }

    @Test fun reminderBeforeAndAfterEight() {
        val time = ZonedDateTime.parse("2025-12-31T19:30:00+08:00[Asia/Manila]")
        assertEquals(1800000L,delayUntilNight(time))
        assertEquals(86400000L,delayUntilNight(time.plusMinutes(30)))
        assertEquals(84600000L,delayUntilNight(time.plusHours(1)))
    }
}
