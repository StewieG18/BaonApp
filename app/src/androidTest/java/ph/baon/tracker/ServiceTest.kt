package ph.baon.tracker

import android.Manifest
import android.app.NotificationManager
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import androidx.work.WorkInfo
import androidx.work.testing.TestListenableWorkerBuilder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ServiceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext

    @Test fun remindersSchedulePostAndCancel() {
        if (Build.VERSION.SDK_INT >= 33) {
            instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.POST_NOTIFICATIONS)
        }
        val manager = app.getSystemService(NotificationManager::class.java)
        val work = WorkManager.getInstance(app)
        setReminder(app,true)
        val scheduled = work.getWorkInfosForUniqueWork("nightly-log").get()
        assertEquals(1,scheduled.count { it.state == WorkInfo.State.ENQUEUED })
        val worker = TestListenableWorkerBuilder<NightlyReminder>(app).build()
        runBlocking { worker.doWork() }
        val limit = System.currentTimeMillis()+5000
        while (manager.activeNotifications.none { it.id == REMINDER_ID } && System.currentTimeMillis()<limit) {
            Thread.sleep(50)
        }
        val note = manager.activeNotifications.single { it.id == REMINDER_ID }
        assertNotNull(note.notification.contentIntent)
        setReminder(app,false)
        assertTrue(work.getWorkInfosForUniqueWork("nightly-log").get().none { it.state == WorkInfo.State.ENQUEUED })
    }

    @Test fun exportedFileIsReadableOffline() {
        val file = File(app.cacheDir,"test-export.csv")
        Ledger(day=0,expenses=listOf(Expense(1234,"Fare",0,"School"))).writeCsv(file.outputStream())
        assertEquals("1970-01-01,\"Expense\",\"Fare\",\"School\",-12.34",file.readLines()[1])
    }
}
