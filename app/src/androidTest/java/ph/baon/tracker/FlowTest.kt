package ph.baon.tracker

import android.graphics.Bitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File

class FlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Before fun reset() {
        BaonDb.get(context).clearAllTables()
        await("Home")
        balance("₱0.00")
    }

    private fun await(label: String) {
        rule.waitUntil(15000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
    }
    private fun tap(label: String) {
        await(label)
        rule.onNodeWithText(label).performScrollTo().performClick()
    }
    private fun nav(label: String) {
        await(label)
        rule.onNode(hasText(label) and hasClickAction()).performClick()
    }
    private fun input(tag: String, text: String) {
        rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
    }
    private fun save(amount: String) {
        input("amount",amount)
        rule.onNodeWithTag("amount").assertTextContains(amount)
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        rule.onNodeWithTag("save").performScrollTo().assertIsDisplayed().performClick()
        await("Home")
    }
    private fun balance(expected: String) {
        rule.waitUntil(15000) {
            rule.onAllNodes(hasTestTag("balance") and hasText(expected)).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("balance").assertTextEquals(expected)
    }
    private fun shot(name: String) {
        rule.waitForIdle()
        instrumentation.waitForIdleSync()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        val dir = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
            ?.let { File(it).apply { mkdirs() } } ?: context.getExternalFilesDir(null)
        File(dir, "$name.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,it)
        }
        bitmap.recycle()
    }

    private fun scroll(label: String) {
        rule.onNodeWithTag("list").performScrollToNode(hasText(label))
    }

    @Test fun insightsFlow() {
        val db = BaonDb.get(context).books()
        val today = today()
        kotlinx.coroutines.runBlocking {
            db.expense(Expense(3000,"Food",today))
            db.expense(Expense(8000,"Fare",today-7))
            val goal = db.goal(Goal("Books",3000,today))
            for (i in 0L..2L) db.transfer(Transfer(goal,1000,today-i,true))
        }
        balance("−₱140.00")
        nav("Goals")
        await("3-day savings streak")
        await("Three days")
        await("Goal reached")
        shot("badges")
        nav("More")
        await("₱50.00 less than last week")
        shot("weekly")
        tap("Monthly")
        await("Last six months · Expenses only")
        shot("monthly")
        scroll("App lock")
        rule.onNodeWithText("Enable lock").performScrollTo()
        shot("tools")
    }

    @org.junit.After fun removeTestPin() {
        val lock = Lock(context)
        if (lock.enabled) org.junit.Assert.assertNull(lock.disable("482603"))
    }

    @Test fun pinFlow() {
        nav("More")
        scroll("Enable lock")
        input("pin","482603")
        input("confirmPin","482603")
        tap("Enable lock")
        await("Lock now")
        tap("Lock now")
        await("Unlock Baon")
        rule.onNodeWithTag("balance").assertDoesNotExist()
        input("pin","000000")
        tap("Unlock")
        await("Incorrect PIN.")
        input("pin","482603")
        tap("Unlock")
        await("Home")
        nav("More")
        scroll("Remove PIN")
        input("pin","482603")
        tap("Remove PIN")
        await("Enable lock")
    }

    @Test fun widgetButtonAndBalance() {
        rule.runOnUiThread {
            val parent = rule.activity.findViewById<android.widget.FrameLayout>(android.R.id.content)
            val views = BalanceWidget.views(context, 12345L).apply(rule.activity,parent)
            parent.addView(views,android.widget.FrameLayout.LayoutParams(-1,400))
            org.junit.Assert.assertEquals("₱123.45",views.findViewById<android.widget.TextView>(R.id.money).text.toString())
            org.junit.Assert.assertTrue(views.findViewById<android.view.View>(R.id.add).performClick())
            parent.removeView(views)
        }
        await("Add expense")
        save("25.50")
        balance("−₱25.50")
    }

    @Test fun receiptFlow() {
        val uri = android.net.Uri.fromFile(File(context.cacheDir,"sample.png").also { file ->
            val bitmap = Bitmap.createBitmap(100,130,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.GREEN)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG,100,it) }
            bitmap.recycle()
        })
        val db = BaonDb.get(context).books()
        val vm = TrackerModel(context.applicationContext as android.app.Application)
        kotlinx.coroutines.runBlocking {
            with(vm) { db.record(Expense(1500,"Supplies",today(),"Receipt test"),uri) }
        }
        File(context.cacheDir,"sample.png").delete()
        balance("−₱15.00")
        nav("Activity")
        tap("Supplies")
        await("Expense details")
        rule.waitUntil(15000) { rule.onAllNodesWithContentDescription("Receipt").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Receipt").assertIsDisplayed()
        shot("receipt")
        val receipt = kotlinx.coroutines.runBlocking { db.expenses().single().receipt!! }
        val copy = File(context.filesDir,receipt)
        org.junit.Assert.assertTrue(copy.exists())
        tap("Undo expense")
        nav("Cancel")
        await("Expense details")
        org.junit.Assert.assertTrue(copy.exists())
        tap("Undo expense")
        nav("Remove")
        await("Nothing recorded yet.")
        org.junit.Assert.assertFalse(copy.exists())
        nav("Home")
        balance("₱0.00")
    }

    private fun choosePreset(slot: Int, name: String, amount: String, category: String) {
        rule.onNodeWithTag("preset$slot").performScrollTo().performClick()
        await("Add $name?")
        rule.onNodeWithText("Record $amount under $category for today?").assertIsDisplayed()
    }

    @Test fun confirmCancelAndUndoQuickAdds() {
        val db = BaonDb.get(context).books()
        for (preset in defaults) {
            choosePreset(preset.slot, preset.name, preset.amount.php(), preset.category)
            if (preset.slot == 2) shot("confirmLunch")
            org.junit.Assert.assertTrue(kotlinx.coroutines.runBlocking { db.expenses().isEmpty() })
            nav("Cancel")
            balance("₱0.00")
            org.junit.Assert.assertTrue(kotlinx.coroutines.runBlocking { db.expenses().isEmpty() })

            choosePreset(preset.slot, preset.name, preset.amount.php(), preset.category)
            nav("Add expense")
            balance((-preset.amount).php())
            val row = kotlinx.coroutines.runBlocking { db.expenses().single() }
            org.junit.Assert.assertEquals(preset.category,row.category)
            org.junit.Assert.assertEquals(preset.name,row.note)
            await("Added ${preset.name} · ${preset.amount.php()}")
            if (preset.slot == 2) shot("undoLunch")
            nav("Undo")
            balance("₱0.00")
            await("Removed ${preset.amount.php()} expense.")
            org.junit.Assert.assertTrue(kotlinx.coroutines.runBlocking { db.expenses().isEmpty() })
        }
    }

    @Test fun undoManualExpenseAndReopenBill() {
        tap("Allowance")
        tap("Weekly")
        save("700")
        tap("Expense")
        save("30.75")
        balance("₱669.25")
        nav("Undo")
        balance("₱700.00")
        nav("Plan")
        tap("Add school expense")
        input("name","Project")
        save("70")
        tap("Mark paid")
        nav("Pay now")
        await("Paid · recorded under School")
        nav("Undo")
        await("Set aside ₱70.00 per week")
        rule.onNodeWithText("Mark paid").assertIsDisplayed()
        nav("Home")
        balance("₱700.00")
        rule.onNodeWithTag("safe").assertTextEquals("₱90.00")
    }

    @Test fun budgetFlow() {
        tap("Allowance")
        tap("Weekly")
        save("1000")
        balance("₱1,000.00")
        nav("Plan")
        tap("Limits")
        tap("Add limit")
        save("100")
        await("₱0.00 of ₱100.00")
        nav("Home")
        choosePreset(2,"Lunch","₱80.00","Food")
        nav("Add expense")
        balance("₱920.00")
        nav("Plan")
        await("Food · 80% of monthly limit reached")
        shot("limits80")
        nav("Home")
        tap("Edit presets")
        rule.onNodeWithTag("preset2").performScrollTo().performClick()
        save("20")
        await("₱20.00")
        choosePreset(2,"Lunch","₱20.00","Food")
        nav("Add expense")
        balance("₱900.00")
        nav("Plan")
        await("Food · 100% of monthly limit reached")
        shot("limits100")
        tap("School")
        tap("Add school expense")
        input("name","Lab fee")
        save("200")
        await("Set aside ₱200.00 per week")
        shot("school")
        nav("Home")
        rule.onNodeWithTag("safe").assertTextEquals("₱100.00")
        nav("Plan")
        tap("Mark paid")
        nav("Pay now")
        await("Paid · recorded under School")
        nav("Home")
        balance("₱700.00")
        rule.onNodeWithTag("safe").assertTextEquals("₱100.00")
        nav("Plan")
        tap("Debts")
        tap("Add debt")
        input("name","Kai")
        save("200")
        tap("Record payment")
        save("50")
        await("Owes you ₱150.00")
        shot("debts")
        nav("Home")
        balance("₱550.00")
        shot("budget")
    }

    @Test fun monthEndFlow() {
        val db = BaonDb.get(context).books()
        val end = java.time.LocalDate.now().withDayOfMonth(1).toEpochDay() - 1
        kotlinx.coroutines.runBlocking {
            db.put(Allowance(20000,end,Frequency.Once))
            db.goal(Goal("Books",40000,end+10))
        }
        balance("₱200.00")
        rule.onNodeWithTag("list").performScrollToNode(hasText("Move to Books"))
        shot("leftover")
        tap("Move to Books")
        balance("₱0.00")
        nav("Goals")
        await("₱200.00 of ₱400.00")
    }

    @Test fun coreFlow() {
        tap("Allowance")
        tap("Weekly")
        shot("allowance")
        save("1000")
        balance("₱1,000.00")
        tap("Expense")
        input("note","Lunch at school")
        rule.onNodeWithTag("note").assertTextContains("Lunch at school")
        shot("expense")
        save("80.50")
        balance("₱919.50")
        nav("Goals")
        tap("New goal")
        input("name","Laptop")
        save("5000")
        tap("Deposit")
        save("200")
        await("₱200.00 of ₱5,000.00")
        tap("Withdraw")
        save("20")
        await("₱180.00 of ₱5,000.00")
        shot("goals")
        nav("Home")
        balance("₱739.50")
        shot("home")
        nav("Activity")
        shot("activity")
        tap("Edit")
        save("1100")
        nav("Home")
        balance("₱839.50")
        nav("Activity")
        tap("Edit")
        tap("Delete allowance")
        nav("Delete")
        nav("Home")
        balance("−₱260.50")
    }
}
