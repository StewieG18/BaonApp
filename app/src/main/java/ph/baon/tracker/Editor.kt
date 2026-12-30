package ph.baon.tracker

import android.app.DatePickerDialog
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun Field(label: String, value: String, tag: String, money: Boolean = false, onChange: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= if (money) 16 else 160) onChange(it) },
        modifier = Wide.testTag(tag), label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (money) KeyboardType.Decimal else KeyboardType.Text),
        shape = MaterialTheme.shapes.medium)
}

@Composable
fun DateField(label: String, day: Long, max: Long? = null, onChange: (Long) -> Unit) {
    val context = LocalContext.current
    OutlinedButton(onClick = {
        val d = day.date()
        DatePickerDialog(context, { _, y, m, date -> onChange(LocalDate.of(y, m+1, date).toEpochDay()) },
            d.year, d.monthValue - 1, d.dayOfMonth).apply {
            max?.let { datePicker.maxDate = it.date().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        }.show()
    }, modifier = Wide.heightIn(min = 52.dp), shape = MaterialTheme.shapes.medium) {
        Icon(Icons.Rounded.CalendarToday, null, Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text("$label · ${day.pretty()}")
    }
}

@Composable
fun Choices(options: List<String>, current: String, select: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(current == it, { select(it) }, { Text(it) }) }
    }
}

@Composable
fun Editor(page: Page, vm: TrackerModel, book: Ledger, close: () -> Unit) {
    if (page is Page.Shortcut || page is Page.Limit || page == Page.Loan || page == Page.School || page is Page.Pay) {
        return PlanEditor(page, vm, book, close)
    }
    val existing = (page as? Page.Income)?.item
    var amount by rememberSaveable { mutableStateOf(existing?.amount?.decimal().orEmpty()) }
    var day by rememberSaveable { mutableLongStateOf(existing?.start ?: book.day) }
    var name by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("Food") }
    var frequency by rememberSaveable { mutableStateOf(existing?.frequency ?: Frequency.Once) }
    var uri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { if (it != null) uri = it }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Gap) {
        Panel {
            if (page is Page.Detail) {
                val item = page.item
                Title(item.amount.php())
                Text(item.category + " · " + item.day.pretty())
                if (item.note.isNotEmpty()) Text(item.note)
                TextButton({ deleting = true }) { Text("Undo expense", color = Rust) }
                item.receipt?.let { Receipt(it) }
                return@Panel
            }
            if (page is Page.Move) {
                Title(page.goal.name)
                Hint("Saved " + book.inGoal(page.goal.id).php())
            }
            if (page == Page.Target) Field("Goal name", name, "name") { name = it }
            Field(if (page == Page.Target) "Target (₱)" else "Amount (₱)", amount, "amount", true) {
                amount = it
                error = null
            }
            when (page) {
                is Page.Income -> {
                    DateField("First payment", day) { day = it }
                    Hint("Repeat")
                    Choices(Frequency.entries.map { it.title }, frequency.title) { chosen ->
                        frequency = Frequency.entries.first { it.title == chosen }
                    }
                    if (existing != null) Hint("Edits apply to this entire schedule, including past payments.")
                }
                Page.Spend -> {
                    Field("Category", category, "category") { category = it }
                    Choices(listOf("Food", "Fare", "School", "Printing", "Other"), category) { category = it }
                    DateField("Spent on", day, book.day) { day = it }
                    Field("Note (optional)", note, "note") { note = it }
                    if (uri == null) TextButton({ photo.launch("image/*") }) { Text("Attach receipt photo") }
                    else TextButton({ uri = null }) { Text("Photo attached · Remove") }
                }
                Page.Target -> DateField("Deadline", day) { day = it }
                else -> Unit
            }
            error?.let { Hint(it, MaterialTheme.colorScheme.error) }
            Action("Save", Icons.Rounded.Check, Wide.testTag("save")) {
                val cents = parseMoney(amount)
                if (cents == null) error = "Enter ₱0.01 to ₱999,999,999.99 with at most two decimal places."
                else if (page == Page.Target && name.isBlank()) error = "Enter a name."
                else if (page == Page.Spend && category.isBlank()) error = "Enter a category."
                else if (page == Page.Spend) {
                    val item = Expense(cents, category.trim(), day, note.trim())
                    vm.addExpense(item.category, cents, close) { with(vm) { record(item, uri) } }
                } else vm.save(close) {
                    when (page) {
                        is Page.Income -> put(Allowance(cents, day, frequency, existing?.id ?: 0))
                        Page.Target -> goal(Goal(name.trim(), cents, day))
                        is Page.Move -> transfer(Transfer(page.goal.id, cents, book.day, page.deposit))
                        else -> Unit
                    }
                }
            }
            if (existing != null) TextButton({ deleting = true }) { Text("Delete allowance", color = Rust) }
        }
    }
    if (deleting && page is Page.Detail) {
        val item = page.item
        val bill = book.bills.firstOrNull { it.expenseId == item.id }
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Remove expense?") },
            text = {
                Text(buildString {
                    append("Remove ${item.amount.php()} from ${item.category} on ${item.day.pretty()}?")
                    if (bill != null) append(" ${bill.name} will be marked unpaid.")
                    if (item.receipt != null) append(" The saved receipt copy will also be removed.")
                })
            },
            confirmButton = { TextButton({ vm.undo(item.id, close) }) { Text("Remove", color = Rust) } },
            dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } }
        )
    }
    if (deleting && existing != null) AlertDialog(onDismissRequest = { deleting = false },
        title = { Text("Delete allowance?") },
        text = { Text("All past and future payments from this schedule will be removed.") },
        confirmButton = { TextButton({ vm.save(close) { delete(existing) } }) { Text("Delete", color = Rust) } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } })
}

@Composable
fun Receipt(filename: String) {
    val context = LocalContext.current
    val image by produceState<android.graphics.Bitmap?>(null, filename) {
        value = withContext(Dispatchers.IO) {
            val file = File(context.filesDir, filename)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 2048) {
                options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
            }
            BitmapFactory.decodeFile(file.path, options)
        }
    }
    image?.let { Image(it.asImageBitmap(), "Receipt", Wide) } ?: Hint("Loading receipt…")
}
