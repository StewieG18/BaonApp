package ph.baon.tracker

import android.os.Bundle
import android.content.Intent
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.material.icons.automirrored.rounded.EventNote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : FragmentActivity() {
    private var locked by mutableStateOf(false)
    private var addExpense by mutableStateOf(false)

    fun protectWindow() {
        if (Lock(this).enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    fun lockNow() {
        locked = Lock(this).enabled
    }

    override fun onStop() {
        lockNow()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        addExpense = intent.action == ADD_EXPENSE
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = androidx.activity.SystemBarStyle.light(0, 0))
        lockNow()
        protectWindow()
        addExpense = savedInstanceState == null && intent.action == ADD_EXPENSE
        setContent {
            MaterialTheme(colorScheme = Palette) {
                val holder = rememberSaveableStateHolder()
                if (locked) UnlockScreen(this) { locked = false }
                else holder.SaveableStateProvider("content") {
                    Tracker(this, addExpense, { addExpense = false })
                }
            }
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Activity("Activity", Icons.AutoMirrored.Rounded.ReceiptLong),
    Goals("Goals", Icons.Rounded.Savings),
    Plan("Plan", Icons.AutoMirrored.Rounded.EventNote),
    More("More", Icons.Rounded.MoreHoriz)
}

sealed class Page(val title: String) {
    data class Income(val item: Allowance? = null) : Page(if (item == null) "Add allowance" else "Edit allowance")
    data object Spend : Page("Add expense")
    data class Detail(val item: Expense) : Page("Expense details")
    data object Target : Page("New goal")
    data class Shortcut(val preset: Preset) : Page("Edit quick add")
    data class Limit(val budget: Budget? = null) : Page("Monthly limit")
    data object School : Page("School expense")
    data object Loan : Page("New debt")
    data class Pay(val debt: Debt) : Page("Record payment")
    data class Move(val goal: Goal, val deposit: Boolean) : Page(if (deposit) "Deposit" else "Withdraw")
}

@Composable
fun Tracker(activity: MainActivity, addExpense: Boolean, consumed: () -> Unit, vm: TrackerModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val book = state ?: return Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var page by vm.page
    LaunchedEffect(addExpense) {
        if (addExpense) {
            page = Page.Spend
            consumed()
        }
    }
    LaunchedEffect(book) {
        withContext(Dispatchers.IO) { BalanceWidget.refresh(activity) }
    }
    var section by rememberSaveable { mutableStateOf("School") }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message, page) {
        val notice = message ?: return@LaunchedEffect
        val id = notice.expenseId
        // Never show an old Undo over the editor for a different expense.
        if (id == null || page == null) {
            val result = snackbar.showSnackbar(
                message = notice.text,
                actionLabel = if (id != null) "Undo" else null,
                duration = if (id != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (id != null && result == SnackbarResult.ActionPerformed) vm.undo(id)
        }
        vm.message.compareAndSet(notice, null)
    }
    val close = { page = null }
    val open: (Page) -> Unit = { page = it }
    BackHandler(page != null || tab != Tab.Home) {
        if (!busy) {
            if (page != null) close() else tab = Tab.Home
        }
    }
    Scaffold(containerColor = Paper, snackbarHost = {
        SnackbarHost(snackbar) { data ->
            Snackbar(data, containerColor = Pine, contentColor = Color.White, actionColor = Lime)
        }
    },
        modifier = Modifier.imePadding(), bottomBar = {
            if (page == null) NavigationBar(containerColor = Color.White) {
                Tab.entries.forEach {
                    NavigationBarItem(selected = tab == it, onClick = { tab = it },
                        icon = { Icon(it.icon, null) }, label = { Text(it.label, maxLines = 1) })
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            val active = page
            Row(Modifier.widthIn(max = 630.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (active != null) IconButton(onClick = close, enabled = !busy) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
                val home = tab == Tab.Home && active == null
                if (home) {
                    Icon(Icons.Rounded.AccountBalanceWallet, null, Modifier.size(28.dp), tint = Leaf)
                    Spacer(Modifier.width(8.dp))
                }
                Text(active?.title ?: if (home) "Baon" else tab.label,
                    fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.6).sp)
                if (home) {
                    Spacer(Modifier.weight(1f))
                    Hint(book.day.date().format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)))
                }
            }
            if (busy) LinearProgressIndicator(Wide)
            Box(Modifier.widthIn(max = 630.dp).fillMaxSize()) {
                if (active != null) key(active) { Editor(active, vm, book, close) }
                else key(tab) {
                    LazyColumn(Modifier.fillMaxSize().testTag("list"),
                        contentPadding = PaddingValues(18.dp, 8.dp, 18.dp, 28.dp), verticalArrangement = Gap) {
                        when (tab) {
                            Tab.Home -> {
                                item { BalanceCard(book) }
                                item { SafePanel(book) }
                                item { AddButtons(open) }
                                item { QuickAdd(book, vm, open) }
                                items(book.budgets.filter { it.threshold(book.used(it)) != 0 }) {
                                    BudgetWarning(it, book)
                                }
                                if (book.surplus > 0) item { Rollover(book, vm, open) }
                                item {
                                    Line {
                                        Title("Recent activity", Modifier.weight(1f))
                                        TextButton({ tab = Tab.Activity }) { Text("See all") }
                                    }
                                    Panel {
                                        val recent = book.history(4)
                                        if (recent.isEmpty()) Hint("Start by adding your allowance. Your transactions will appear here.")
                                        recent.forEach { HistoryItem(it, open) }
                                    }
                                }
                            }
                            Tab.Activity -> {
                                item { AddButtons(open) }
                                item {
                                    Title("Allowance schedules")
                                    Spacer(Modifier.height(10.dp))
                                    Panel {
                                        if (book.allowances.isEmpty()) Hint("No allowances yet.")
                                        book.allowances.forEach {
                                            Line {
                                                Column(Modifier.weight(1f)) {
                                                    Title(it.amount.php())
                                                    Hint(it.frequency.title + " · " + it.start.pretty())
                                                    it.next(book.day)?.let { date -> Hint("Next " + date.pretty(), Leaf) }
                                                }
                                                TextButton({ open(Page.Income(it)) }) { Text("Edit") }
                                            }
                                        }
                                    }
                                }
                                item { Title("All transactions") }
                                val entries = book.history()
                                if (entries.isEmpty()) item { Hint("Nothing recorded yet.") }
                                items(entries) { HistoryItem(it, open) }
                            }
                            Tab.Plan -> planItems(book, vm, open, section) { section = it }
                            Tab.More -> {
                                item { Insights(book) }
                                item { Utilities(activity, book, vm) }
                                item { LockPanel(activity, false) }
                            }
                            Tab.Goals -> {
                                item { Milestones(book) }
                                item { Action("New goal", Icons.Rounded.Add) { open(Page.Target) } }
                                if (book.goals.isEmpty()) item {
                                    Panel { Title("Save for something"); Hint("Set a target and a deadline, then add your first deposit.") }
                                }
                                items(book.goals) { GoalPanel(it, book, open) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BalanceCard(book: Ledger) {
    Panel(Pine) {
        Line {
            Column(Modifier.weight(1f)) {
                Hint("Available balance", Mint)
                Text(book.balance.php(), Modifier.testTag("balance"), fontWeight = FontWeight.Bold, color = Color.White,
                    fontSize = if (book.balance.php().length < 12) 34.sp else 24.sp, lineHeight = 40.sp)
            }
            WalletArt()
        }
        HorizontalDivider(color = Color.White.copy(alpha = .2f))
        Line {
            Column(Modifier.weight(1f)) {
                Hint("Total spent", Mint)
                Text(book.spent.php(), fontWeight = FontWeight.Bold, color = Color.White, fontSize = 19.sp)
            }
            Column(Modifier.weight(1f)) {
                Hint("Total saved", Mint)
                Text(book.saved.php(), fontWeight = FontWeight.Bold, color = Lime, fontSize = 19.sp)
            }
        }
        Hint("Top category   ·   " + (book.top ?: "No expenses yet"), Mint)
    }
}

@Composable
fun AddButtons(open: (Page) -> Unit) {
    Line {
        Action("Expense", Icons.Rounded.Add, Modifier.weight(1f)) { open(Page.Spend) }
        Action("Allowance", Icons.Rounded.Add, Modifier.weight(1f), true) { open(Page.Income()) }
    }
}

@Composable
fun GoalPanel(goal: Goal, book: Ledger, open: (Page) -> Unit) {
    Panel {
        Line {
            Symbol(Icons.Rounded.Savings)
            Column(Modifier.weight(1f)) {
                Title(goal.name)
                Hint("By " + goal.deadline.pretty())
            }
            val percent = book.percent(goal)
            Text(if (percent == 100L) "Reached" else "$percent%", color = Leaf, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(progress = { book.progress(goal) }, modifier = Wide.height(10.dp), trackColor = Mint)
        Text(book.inGoal(goal.id).php() + " of " + goal.target.php())
        Line {
            Action("Deposit", Icons.Rounded.Add, Modifier.weight(1f)) { open(Page.Move(goal, true)) }
            Action("Withdraw", Icons.Rounded.Remove, Modifier.weight(1f), true) { open(Page.Move(goal, false)) }
        }
    }
}
