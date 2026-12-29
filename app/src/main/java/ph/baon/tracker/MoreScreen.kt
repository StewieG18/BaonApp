package ph.baon.tracker

import android.Manifest
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Milestones(book: Ledger) {
    val result = remember(book) { book.achievements() }
    Panel {
        Line {
            Symbol(Icons.Rounded.LocalFireDepartment, false)
            Column(Modifier.weight(1f)) {
                Title("${result.streak}-day savings streak")
                Hint("Best · ${result.best} days")
            }
        }
        Hint("End each day with more deposited than withdrawn to build your streak.")
        if (result.badges.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                result.badges.forEach {
                    Surface(color = Lime, shape = RoundedCornerShape(12.dp)) {
                        Row(Modifier.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.EmojiEvents,null,Modifier.size(18.dp),tint=Pine)
                            Spacer(Modifier.width(4.dp))
                            Text(it,fontSize=13.sp,color=Pine,fontWeight=FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Insights(book: Ledger) {
    val report = remember(book) { book.summary() }
    var period by rememberSaveable { mutableStateOf("Weekly") }
    Panel {
        Title("Spending")
        Line {
            Column(Modifier.weight(1f)) { Hint("This week"); Title(report.current.php()) }
            Column(Modifier.weight(1f)) { Hint("Last week"); Title(report.previous.php()) }
        }
        val change = report.difference
        Hint(when {
            change > 0 -> "${change.php()} more than last week"
            change < 0 -> "${(-change).php()} less than last week"
            else -> "Same as last week"
        }, if (change > 0) Rust else Leaf)
        Choices(listOf("Weekly","Monthly"), period) { period = it }
        val bars = if (period == "Weekly") report.days else report.months
        val max = bars.maxOf { it.amount }.coerceAtLeast(1)
        bars.forEach { bar ->
            Row(Wide.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(bar.label, Modifier.width(42.dp), fontSize = 14.sp)
                Box(Modifier.weight(1f).height(13.dp).clip(RoundedCornerShape(6.dp)).background(Mint)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(bar.amount.toFloat() / max).background(Leaf))
                }
                Text(bar.amount.php(),fontSize=14.sp,fontWeight=FontWeight.SemiBold)
            }
        }
        Hint(if (period == "Weekly") "Monday to Sunday · Expenses only" else "Last six months · Expenses only")
    }
}

@Composable
fun Utilities(activity: MainActivity, book: Ledger, vm: TrackerModel) {
    val scope = rememberCoroutineScope()
    var reminders by remember { mutableStateOf(activity.reminders().getBoolean("enabled",false)) }
    fun schedule(value: Boolean) {
        reminders = value
        setReminder(activity,value)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) schedule(true) else vm.message.value = "Allow notifications in Android settings for reminders."
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    runCatching {
                        val stream = requireNotNull(activity.contentResolver.openOutputStream(uri,"wt"))
                        book.writeCsv(stream)
                    }.isSuccess
                }
                vm.message.value = if (success) "Transactions exported." else "Export failed. Choose a writable location."
            }
        }
    }
    Panel {
        Title("Tools")
        Line {
            Column(Modifier.weight(1f)) {
                Text("Nightly reminder",fontWeight=FontWeight.SemiBold)
                Hint("Around 8 PM · Local time")
            }
            Switch(checked = reminders, onCheckedChange = { enabled ->
                when {
                    !enabled -> schedule(false)
                    Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                        PackageManager.PERMISSION_GRANTED -> permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    !activity.getSystemService(NotificationManager::class.java).areNotificationsEnabled() ->
                        vm.message.value = "Allow notifications in Android settings for reminders."
                    else -> schedule(true)
                }
            })
        }
        Action("Export CSV", Icons.Rounded.FileDownload, tinted=true) {
            create.launch("Baon-${book.day.date()}.csv")
        }
        Hint("CSV includes transaction amounts and notes. Choose a private location.")
        val manager = android.appwidget.AppWidgetManager.getInstance(activity)
        if (manager.isRequestPinAppWidgetSupported) {
            TextButton({
                manager.requestPinAppWidget(android.content.ComponentName(activity, BalanceWidget::class.java),null,null)
            }) { Text("Add home screen widget") }
        }
    }
}
