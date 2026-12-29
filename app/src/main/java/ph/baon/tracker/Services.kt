package ph.baon.tracker

import android.Manifest
import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.RemoteViews
import androidx.work.*
import kotlinx.coroutines.*
import java.time.Duration
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

const val ADD_EXPENSE = "ph.baon.tracker.ADD_EXPENSE"
private const val REMINDER = "nightly-log"
private const val CHANNEL = "daily"
const val REMINDER_ID = 110

private fun launch(context: Context, expense: Boolean): PendingIntent {
    val intent = Intent(context, MainActivity::class.java).apply {
        action = if (expense) ADD_EXPENSE else Intent.ACTION_MAIN
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    return PendingIntent.getActivity(context, if (expense) 2 else 1, intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

class BalanceWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                refresh(context)
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        fun views(context: Context, amount: Long): RemoteViews =
            RemoteViews(context.packageName, R.layout.balance).apply {
                setTextViewText(R.id.money, if (Lock(context).enabled) "Locked" else amount.php())
                setOnClickPendingIntent(R.id.open_app, launch(context, false))
                setOnClickPendingIntent(R.id.add, launch(context, true))
            }

        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BalanceWidget::class.java))
            if (ids.isNotEmpty()) {
                val amount = BaonDb.get(context).books().snapshot(today()).balance
                manager.updateAppWidget(ids, views(context, amount))
            }
        }
    }
}

fun delayUntilNight(now: ZonedDateTime): Long {
    val evening = now.toLocalDate().atTime(20,0).atZone(now.zone)
    val next = if (now < evening) evening else evening.plusDays(1)
    return Duration.between(now, next).toMillis()
}

fun Context.reminders() = getSharedPreferences("reminders", Context.MODE_PRIVATE)

fun setReminder(context: Context, enabled: Boolean) {
    context.reminders().edit().putBoolean("enabled",enabled).apply()
    val work = WorkManager.getInstance(context)
    if (enabled) {
        val request = PeriodicWorkRequestBuilder<NightlyReminder>(24, TimeUnit.HOURS)
            .setInitialDelay(delayUntilNight(ZonedDateTime.now()),TimeUnit.MILLISECONDS).build()
        work.enqueueUniquePeriodicWork(REMINDER, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request)
    } else {
        work.cancelUniqueWork(REMINDER)
        context.getSystemService(NotificationManager::class.java).cancel(REMINDER_ID)
    }
}

class NightlyReminder(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        if (!app.reminders().getBoolean("enabled",false)) return Result.success()
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Nightly reminder", NotificationManager.IMPORTANCE_DEFAULT))
        if (Build.VERSION.SDK_INT >= 33 &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return Result.success()
        }
        val notification = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("How did your day go?")
            .setContentText("Log today’s expenses in Baon.")
            .setContentIntent(launch(app,true))
            .setAutoCancel(true).build()
        manager.notify(REMINDER_ID, notification)
        return Result.success()
    }
}
