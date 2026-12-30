package ph.baon.tracker

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun SafePanel(book: Ledger) {
    Surface(color = Mint, shape = Corners) {
        Column(Wide.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Line {
                Text("Safe to spend today", Modifier.weight(1f), fontWeight = FontWeight.SemiBold, color = Pine)
                Text(book.safe?.php() ?: "—", Modifier.testTag("safe"), fontWeight = FontWeight.Bold,
                    fontSize = 19.sp, color = Pine)
            }
            val next = book.nextPayment
            Hint(if (next == null) "Add a future or repeating allowance to estimate this."
                else "${book.reserved.php()} reserved · Next allowance ${next.pretty()}")
        }
    }
}

@Composable
fun QuickAdd(book: Ledger, vm: TrackerModel, open: (Page) -> Unit) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var pendingSlot by rememberSaveable { mutableStateOf<Int?>(null) }
    val selected = book.buttons.firstOrNull { it.slot == pendingSlot }
    if (selected != null) {
        val dismiss = { pendingSlot = null }
        AlertDialog(
            onDismissRequest = dismiss,
            icon = { Symbol(categoryIcon(selected.name), incoming = false) },
            title = { Text("Add ${selected.name}?") },
            text = { Text("Record ${selected.amount.php()} under ${selected.category} for today?") },
            confirmButton = {
                Button(onClick = {
                    if (pendingSlot == selected.slot) {
                        dismiss()
                        vm.addExpense(selected.name, selected.amount, {}) {
                            expense(Expense(selected.amount, selected.category, book.day, selected.name))
                        }
                    }
                }) { Text("Add expense") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } }
        )
    }
    Column {
        Line {
            Title(if (edit) "Choose a preset" else "Quick add", Modifier.weight(1f))
            TextButton({ edit = !edit }) { Text(if (edit) "Cancel" else "Edit presets") }
        }
        Line {
            book.buttons.forEach { p ->
                Surface(modifier = Modifier.weight(1f).testTag("preset${p.slot}"),
                    color = if (edit) Lime else Color.White, shape = RoundedCornerShape(18.dp),
                    onClick = {
                        if (edit) {
                            edit = false
                            open(Page.Shortcut(p))
                        } else pendingSlot = p.slot
                    }) {
                    Column(Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(if (edit) Icons.Rounded.Edit else categoryIcon(p.name), null, tint = Leaf)
                        Spacer(Modifier.height(4.dp))
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Hint(p.amount.php())
                    }
                }
            }
        }
    }
}

@Composable
fun BudgetWarning(budget: Budget, book: Ledger) {
    val used = book.used(budget)
    val threshold = budget.threshold(used)
    if (threshold > 0) {
        Surface(color = Peach, shape = RoundedCornerShape(14.dp)) {
            Text("${budget.category} · $threshold% of monthly limit reached",
                Wide.padding(12.dp), color = Rust, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun Rollover(book: Ledger, vm: TrackerModel, open: (Page) -> Unit) {
    val amount = book.surplus
    Panel {
        Title("Last month’s leftover")
        Hint("Move ${amount.php()} to a goal? This excludes reserved school money.")
        if (book.goals.isEmpty()) Action("New goal", Icons.Rounded.Add) { open(Page.Target) }
        book.goals.forEach { goal ->
            Action("Move to ${goal.name}", Icons.Rounded.Savings) {
                vm.save({}) { sweep(book.day, goal.id, amount) }
            }
        }
        TextButton({ vm.save({}) { reviewed(MonthReview(book.monthStart - 1)) } }) { Text("Keep in balance") }
    }
}

fun LazyListScope.planItems(book: Ledger, vm: TrackerModel, open: (Page) -> Unit,
                            section: String, change: (String) -> Unit) {
    item {
        Column(verticalArrangement = Gap) {
            Choices(listOf("School", "Limits", "Debts"), section, change)
            when (section) {
                "School" -> {
                    Action("Add school expense", Icons.Rounded.Add) { open(Page.School) }
                    if (book.bills.isEmpty()) Hint("Plan for fees, supplies and projects. A bill becomes an expense when you pay it.")
                    book.bills.forEach { bill ->
                        var confirm by remember(bill) { mutableStateOf(false) }
                        Panel {
                            Line {
                                Symbol(Icons.Rounded.School)
                                Column(Modifier.weight(1f)) {
                                    Title(bill.name)
                                    Hint("Due " + bill.due.pretty())
                                }
                                Text(bill.amount.php(), fontWeight = FontWeight.Bold)
                            }
                            if (bill.expenseId == null) {
                                Hint("Set aside ${bill.weekly(book.day).php()} per week")
                                Action("Mark paid", Icons.Rounded.Check, tinted = true) { confirm = true }
                            } else Hint("Paid · recorded under School", Leaf)
                        }
                        if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                            title = { Text("Pay ${bill.name}?") },
                            text = { Text("This adds a ${bill.amount.php()} school expense today.") },
                            confirmButton = {
                                TextButton({
                                    vm.addExpense(bill.name, bill.amount, { confirm = false }) { payBill(bill.id, book.day) }
                                }) { Text("Pay now") }
                            }, dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
                    }
                }
                "Limits" -> {
                    Action("Add limit", Icons.Rounded.Add) { open(Page.Limit()) }
                    Hint("Monthly limits reset on the first. Warnings appear here and on Home at 80% and 100%.")
                    book.budgets.forEach { budget ->
                        val used = book.used(budget)
                        Panel {
                            Line {
                                Title(budget.category, Modifier.weight(1f))
                                TextButton({ open(Page.Limit(budget)) }) { Text("Edit") }
                            }
                            Text("${used.php()} of ${budget.cap.php()}")
                            LinearProgressIndicator(progress = { (used.toFloat() / budget.cap).coerceAtMost(1f) },
                                modifier = Wide.height(9.dp), color = if (used >= budget.cap) Rust else Leaf,
                                trackColor = Mint)
                            BudgetWarning(budget, book)
                        }
                    }
                }
                else -> {
                    Action("Add debt", Icons.Rounded.Add) { open(Page.Loan) }
                    if (book.debts.isEmpty()) Hint("Track money you lend or borrow and record each repayment.")
                    book.debts.forEach { debt ->
                        val left = book.outstanding(debt)
                        Panel {
                            Title(debt.person)
                            Hint((if (debt.lent) "Lent " else "Borrowed ") + debt.amount.php() + " · " + debt.day.pretty())
                            Text(if (left == 0L) "Settled" else (if (debt.lent) "Owes you " else "You owe ") + left.php())
                            book.repayments.filter { it.debtId == debt.id }.forEach {
                                Hint("Payment · ${it.day.pretty()} · ${it.amount.php()}")
                            }
                            if (left > 0) Action("Record payment", Icons.Rounded.Add, tinted = true) { open(Page.Pay(debt)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PlanEditor(page: Page, vm: TrackerModel, book: Ledger, close: () -> Unit) {
    val preset = (page as? Page.Shortcut)?.preset
    val budget = (page as? Page.Limit)?.budget
    var amount by rememberSaveable { mutableStateOf((preset?.amount ?: budget?.cap)?.decimal().orEmpty()) }
    var name by rememberSaveable { mutableStateOf(preset?.name.orEmpty()) }
    var category by rememberSaveable { mutableStateOf(preset?.category ?: budget?.category ?: "Food") }
    var day by rememberSaveable { mutableLongStateOf(book.day) }
    var direction by rememberSaveable { mutableStateOf("Lent") }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp)) {
        Panel {
            if (page is Page.Pay) {
                Title(page.debt.person)
                Hint("Remaining " + book.outstanding(page.debt).php())
            }
            if (page == Page.Loan) Choices(listOf("Lent", "Borrowed"), direction) { direction = it }
            if (page !is Page.Limit && page !is Page.Pay) {
                Field(if (page == Page.Loan) "Person" else "Name", name,"name") { name = it }
            }
            if (page is Page.Limit || preset != null) {
                if (budget == null) {
                    Field("Category",category,"category") { category = it }
                    Choices(listOf("Food","Fare","School","Printing","Other"),category) { category = it }
                } else Title(budget.category)
            }
            Field("Amount (₱)",amount,"amount",true) { amount = it; error = null }
            if (page == Page.School) DateField("Due",day) { day = it }
            error?.let { Hint(it,Rust) }
            Action("Save", Icons.Rounded.Check, Wide.testTag("save")) {
                val cents = parseMoney(amount)
                val key = category.trim()
                val label = name.trim()
                if (cents == null) error = "Enter ₱0.01 to ₱999,999,999.99 with at most two decimal places."
                else if (key.isBlank() || (label.isBlank() && page !is Page.Limit && page !is Page.Pay)) {
                    error = "Complete the required fields."
                } else vm.save(close) {
                    when (page) {
                        is Page.Shortcut -> preset(Preset(page.preset.slot, label, cents, key))
                        is Page.Limit -> budget(Budget(book.budgets.firstOrNull { it.category.equals(key,true) }?.category ?: key, cents))
                        Page.School -> bill(Bill(label,cents,day))
                        Page.Loan -> debt(Debt(label,cents,direction == "Lent",book.day))
                        is Page.Pay -> repay(Repayment(page.debt.id,cents,book.day))
                        else -> error("Unsupported editor")
                    }
                }
            }
        }
    }
}
