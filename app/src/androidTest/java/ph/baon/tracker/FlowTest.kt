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
        rule.onNodeWithText(label).performClick()
    }
    private fun input(tag: String, text: String) {
        rule.onNodeWithTag(tag).performScrollTo().performTextReplacement(text)
    }
    private fun save(amount: String) {
        input("amount",amount)
        rule.onNodeWithTag("save").performScrollTo().performClick()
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
