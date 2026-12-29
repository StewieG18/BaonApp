package ph.baon.tracker

import org.junit.Assert.*
import org.junit.Test

class PlanningTest {
    private val d = date("2025-01-01")
    private val a = Allowance(10001,d,Frequency.Weekly)
    private val bill = Bill("Fee",1500,d+2)
    private val book = Ledger(allowances=listOf(a), day=d, bills=listOf(bill))

    @Test fun reserveOnlyUnpaidBeforeNextIncome() {
        val mixed = book.copy(bills=listOf(bill,bill.copy(due=d-10),bill.copy(due=d+7),
            bill.copy(due=d+8),bill.copy(expenseId=3)))
        assertEquals(3000L,mixed.reserved)
        assertEquals(1000L,mixed.safe)
        assertEquals(d+7, mixed.nextPayment)
        assertEquals(3500L,mixed.copy(allowances=listOf(a,Allowance(1,d+2,Frequency.Once)),
            bills=listOf(bill.copy(due=d,amount=3000))).safe)
        assertNull(mixed.copy(allowances=emptyList()).safe)
        assertEquals(0L,dailyLimit(100,0,0))
        assertEquals(0L,dailyLimit(100,0,-1))
        assertEquals(0L,dailyLimit(0,0,4))
        assertEquals(0L,dailyLimit(-100,0,1))
        assertEquals(0L,dailyLimit(500,501,1))
        assertEquals(33L,dailyLimit(100,0,3))
    }

    @Test fun weeklySetAsideRoundsUp() {
        val b = bill.copy(amount=1001)
        assertEquals(1001L,b.weekly(d+3))
        assertEquals(1001L,b.weekly(b.due-7))
        assertEquals(501L,b.weekly(b.due-8))
        assertEquals(334L,b.weekly(b.due-21))
        assertEquals(0L,b.copy(expenseId=1).weekly(d))
    }

    @Test fun thresholdBoundariesAndMonthlyReset() {
        val limit = Budget("Food",101)
        assertEquals(0,limit.threshold(80))
        assertEquals(80,limit.threshold(81))
        assertEquals(80,limit.threshold(100))
        assertEquals(100,limit.threshold(101))
        assertEquals(100,limit.threshold(120))
        assertEquals(80,limit.copy(cap=100).threshold(80))
        val expenses = listOf(Expense(200,"Food",d-1),Expense(81,"food",d),Expense(50,"Other",d))
        assertEquals(81L,book.copy(expenses=expenses).used(limit))
    }

    @Test fun allEightBalanceTermsIncludePartialPayments() {
        val debts = listOf(Debt("Alex",400,true,d,1),Debt("Pat",700,false,d,2))
        val full = book.copy(expenses=listOf(Expense(600,"Food",d)), debts=debts,
            repayments=listOf(Repayment(1,100,d), Repayment(2,250,d), Repayment(1,20,d+1)),
            transfers=listOf(Transfer(1,550,d,true), Transfer(1,90,d,false)))
        assertEquals(10001L-600-550+90-400+100+700-250,full.balance)
        assertEquals(300L,full.outstanding(debts.first()))
        assertEquals(450L,full.outstanding(debts.last()))
        assertEquals(full.balance,full.history().sumOf { it.change })
        assertEquals(600L,full.spent)
        assertEquals(460L,full.saved)
    }

    @Test fun januaryOfferIsLimitedToUnreservedCash() {
        val previous = Ledger(day=d, allowances=listOf(Allowance(400,d-50,Frequency.Once),
            Allowance(1300,d-2,Frequency.Once)), expenses=listOf(Expense(300,"Food",d-1)))
        assertEquals(1000L,previous.surplus)
        assertEquals(400L,previous.copy(bills=listOf(bill.copy(amount=1000))).surplus)
        assertEquals(0L,previous.copy(reviews=listOf(MonthReview(d-1))).surplus)
        assertEquals(0L,previous.copy(expenses=listOf(Expense(2200,"Fare",d))).surplus)
        assertEquals(0L,previous.copy(expenses=listOf(Expense(1500,"Fare",d-5))).surplus)
        assertEquals(0L,book.surplus)
    }

    @Test fun rejectInvalidAmounts() {
        for (n in listOf(0L,-1L)) {
            assertThrows(IllegalArgumentException::class.java) { Budget("Food",n) }
            assertThrows(IllegalArgumentException::class.java) { Preset(1,"Lunch",n,"Food") }
            assertThrows(IllegalArgumentException::class.java) { Bill("Fee",n,d) }
            assertThrows(IllegalArgumentException::class.java) { Debt("Pat",n,false,d) }
            assertThrows(IllegalArgumentException::class.java) { Repayment(1,n,d) }
        }
    }
}
