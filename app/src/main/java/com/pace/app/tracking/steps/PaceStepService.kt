package com.pace.app.tracking.steps

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.pace.app.MainActivity
import com.pace.app.PaceApplication
import com.pace.app.PaceUnits
import com.pace.app.R
import com.pace.app.data.local.dao.DailySteps
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal object PaceSteps {
    private const val ENABLED = "enabled"
    private const val RESET_BASELINE = "reset_baseline"
    private const val DAILY_GOAL = "daily_goal"
    const val DEFAULT_DAILY_GOAL = 8_000L

    private fun options(context: Context) = context.getSharedPreferences("pace_step_tracking", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = options(context).getBoolean(ENABLED, false)
    fun dailyGoal(context: Context): Long = options(context).getLong(DAILY_GOAL, DEFAULT_DAILY_GOAL).coerceIn(1_000L, 50_000L)
    fun setDailyGoal(context: Context, goal: Long) {
        options(context).edit().putLong(DAILY_GOAL, goal.coerceIn(1_000L, 50_000L)).apply()
    }

    fun hasPermission(context: Context): Boolean = Build.VERSION.SDK_INT < 29 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED

    /** Prefers hardware STEP_COUNTER (wake-up or non-wake-up), with STEP_DETECTOR fallback for broader device compatibility. */
    fun sensor(context: Context): Sensor? {
        val manager = context.getSystemService(SensorManager::class.java) ?: return null
        val counter = if (Build.VERSION.SDK_INT >= 21) {
            manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER, true) ?: manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        } else {
            manager.getDefaultSensor(Sensor.TYPE_STEP_COUNTER)
        }
        return counter ?: manager.getDefaultSensor(Sensor.TYPE_STEP_DETECTOR)
    }

    fun start(context: Context, userEnabled: Boolean): Boolean {
        if (!hasPermission(context) || sensor(context) == null) return false
        if (userEnabled) options(context).edit().putBoolean(ENABLED, true).putBoolean(RESET_BASELINE, true).apply()
        val started = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, PaceStepService::class.java))
        }.onFailure { if (userEnabled) options(context).edit().putBoolean(ENABLED, false).apply() }.isSuccess
        if (started) PaceStepWatchdog.schedule(context)
        return started
    }

    /** Restarts the foreground service if the system reclaimed it. Safe to call repeatedly. */
    fun ensureRunning(context: Context): Boolean {
        if (!enabled(context) || !hasPermission(context) || sensor(context) == null) return false
        PaceStepWatchdog.schedule(context)
        if (PaceStepService.isRunning) return true
        return runCatching {
            ContextCompat.startForegroundService(context, Intent(context, PaceStepService::class.java))
        }.isSuccess
    }

    /** True when Android's battery optimiser is still allowed to freeze the step service. */
    fun batteryOptimisationActive(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 23 &&
            context.getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(context.packageName) != true

    fun batterySettingsIntent(): Intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    fun stop(context: Context) {
        options(context).edit().putBoolean(ENABLED, false).apply()
        PaceStepWatchdog.cancel(context)
        context.stopService(Intent(context, PaceStepService::class.java))
    }

    fun needsBaseline(context: Context): Boolean = options(context).getBoolean(RESET_BASELINE, false)
    fun baselineSaved(context: Context) = options(context).edit().remove(RESET_BASELINE).apply()
    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        270,
        Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Periodically repairs step tracking after aggressive OEM task killers or a process restart. */
internal object PaceStepWatchdog {
    private const val UNIQUE_WORK = "pace-step-watchdog"
    private const val UNIQUE_REPAIR = "pace-step-repair"

    fun schedule(context: Context) {
        if (!PaceSteps.enabled(context)) return
        val request = PeriodicWorkRequestBuilder<PaceStepWatchdogWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(UNIQUE_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Asks WorkManager for a near-immediate repair, e.g. after the task is swiped away. */
    fun repairSoon(context: Context) {
        if (!PaceSteps.enabled(context)) return
        val request = OneTimeWorkRequestBuilder<PaceStepWatchdogWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_REPAIR, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK)
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_REPAIR)
    }
}

class PaceStepWatchdogWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        runCatching {
            PaceSteps.ensureRunning(applicationContext)
            val container = (applicationContext as PaceApplication).container
            val dao = container.database.dailyStepsDao()
            val (dailySteps, imperial) = kotlinx.coroutines.runBlocking {
                dao.forDay(LocalDate.now().toString()) to (container.settingsRepository.preferences.first().units == PaceUnits.Imperial)
            }
            PaceStepWidget.render(applicationContext, dailySteps, imperial = imperial)
        }
        return Result.success()
    }
}

class PaceStepService : Service(), SensorEventListener {
    private data class Sample(val counter: Long, val timeNanos: Long, val isDelta: Boolean = false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val samples = Channel<Sample>(Channel.UNLIMITED)
    private var listening = false
    private var activeSensorType: Int = Sensor.TYPE_STEP_COUNTER
    private var wakeLock: android.os.PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(steps: Long?, imperial: Boolean): Notification {
        val goal = PaceSteps.dailyGoal(this)
        val count = steps?.coerceAtLeast(0L) ?: 0L
        val title = if (steps != null) {
            "${NumberFormat.getIntegerInstance().format(count)} / ${NumberFormat.getIntegerInstance().format(goal)} steps"
        } else {
            getString(R.string.pace_steps_notification)
        }
        val subtitle = "${estimatedDistance(count, imperial)} · ${estimatedCalories(count)} kcal"
        return NotificationCompat.Builder(this, "pace_daily_steps")
            .setSmallIcon(R.drawable.ic_pace_mark)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setProgress(goal.toInt().coerceAtLeast(1), count.coerceAtMost(goal).toInt(), false)
            .setContentIntent(PaceSteps.openApp(this))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val sensor = PaceSteps.sensor(this)
        if (!PaceSteps.enabled(this) || !PaceSteps.hasPermission(this) || sensor == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (listening) {
            isRunning = true
            return START_STICKY
        }
        activeSensorType = sensor.type
        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel("pace_daily_steps", getString(R.string.pace_steps_channel), NotificationManager.IMPORTANCE_LOW),
        )
        val notification = buildNotification(steps = null, imperial = false)
        try {
            val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH else 0
            ServiceCompat.startForeground(this, 270, notification, type)
        } catch (_: SecurityException) {
            PaceSteps.stop(this)
            return START_NOT_STICKY
        }
        val sm = getSystemService(SensorManager::class.java)
        // Use 0 maxReportLatencyUs so steps update immediately instead of stalling for 60s in hardware FIFO.
        listening = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI, 0)
        if (!listening) {
            PaceSteps.stop(this)
            return START_NOT_STICKY
        }
        val pm = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        wakeLock = pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "pace:step_tracking")?.apply {
            setReferenceCounted(false)
            runCatching { acquire(24 * 60 * 60 * 1000L) }
        }
        isRunning = true
        scope.launch {
            val container = (application as PaceApplication).container
            val database = container.database
            val dao = database.dailyStepsDao()
            val boot = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1)
            val initialImperial = runCatching { container.settingsRepository.preferences.first().units == PaceUnits.Imperial }.getOrDefault(false)
            dao.forDay(LocalDate.now().toString())?.let { existing ->
                notificationManager.notify(270, buildNotification(existing.count, initialImperial))
            }
            var lastUiUpdate = 0L
            var widgetRefresh: Job? = null
            for (sample in samples) {
                val nowMillis = System.currentTimeMillis()
                val delayMillis = ((SystemClock.elapsedRealtimeNanos() - sample.timeNanos) / 1_000_000).coerceAtLeast(0)
                val day = Instant.ofEpochMilli(nowMillis - delayMillis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                val reset = PaceSteps.needsBaseline(this@PaceStepService)
                val value = database.withTransaction {
                    val previous = dao.current()
                    val today = if (previous?.day == day) previous else dao.forDay(day)
                    val next = if (sample.isDelta) {
                        DailySteps(
                            day = day,
                            count = (today?.count ?: 0L) + sample.counter.coerceAtLeast(1L),
                            sensorCount = previous?.sensorCount ?: 0L,
                            bootCount = boot,
                        )
                    } else {
                        updateDailySteps(previous, day, sample.counter, boot, reset, today?.count ?: 0L)
                    }.copy(updatedAt = maxOf(nowMillis, (previous?.updatedAt ?: 0L) + 1))
                    dao.save(next)
                    next
                }
                if (reset) PaceSteps.baselineSaved(this@PaceStepService)
                val timestamp = SystemClock.elapsedRealtime()
                if (lastUiUpdate == 0L || timestamp - lastUiUpdate >= 4_000) {
                    widgetRefresh?.cancel()
                    val imperial = runCatching { container.settingsRepository.preferences.first().units == PaceUnits.Imperial }.getOrDefault(false)
                    PaceStepWidget.render(this@PaceStepService, value, imperial = imperial)
                    notificationManager.notify(270, buildNotification(value.count, imperial))
                    lastUiUpdate = timestamp
                } else if (widgetRefresh?.isActive != true) {
                    widgetRefresh = launch {
                        delay(4_000 - (timestamp - lastUiUpdate))
                        val currentDay = dao.forDay(LocalDate.now().toString())
                        val imperial = runCatching { container.settingsRepository.preferences.first().units == PaceUnits.Imperial }.getOrDefault(false)
                        PaceStepWidget.render(this@PaceStepService, currentDay, imperial = imperial)
                        notificationManager.notify(270, buildNotification(currentDay?.count ?: 0L, imperial))
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onSensorChanged(event: SensorEvent) {
        val value = event.values.firstOrNull() ?: return
        if (!value.isFinite() || value < 0f) return
        if (event.sensor.type == Sensor.TYPE_STEP_DETECTOR || activeSensorType == Sensor.TYPE_STEP_DETECTOR) {
            samples.trySend(Sample(counter = 1L, timeNanos = event.timestamp, isDelta = true))
        } else {
            samples.trySend(Sample(counter = value.toLong(), timeNanos = event.timestamp, isDelta = false))
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (PaceSteps.enabled(this)) {
            PaceStepWatchdog.schedule(this)
            PaceStepWatchdog.repairSoon(this)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        isRunning = false
        runCatching { wakeLock?.release() }
        wakeLock = null
        getSystemService(SensorManager::class.java).unregisterListener(this)
        samples.close()
        scope.cancel()
        if (PaceSteps.enabled(this)) PaceStepWatchdog.repairSoon(this)
        super.onDestroy()
    }

    companion object {
        /** True while the sensor listener is registered, so repair calls do not double-start it. */
        @Volatile var isRunning: Boolean = false
            private set
    }
}

internal fun updateDailySteps(prior: DailySteps?, day: String, sensor: Long, boot: Int, reset: Boolean, previousToday: Long = prior?.count?.takeIf { prior.day == day } ?: 0L): DailySteps {
    val increment = if (prior != null && !reset && prior.bootCount == boot && sensor >= prior.sensorCount) sensor - prior.sensorCount else 0L
    return DailySteps(day = day, count = previousToday + increment, sensorCount = sensor, bootCount = boot)
}

class PaceStepBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!PaceSteps.enabled(context)) return
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                PaceStepWatchdog.schedule(context)
                PaceSteps.start(context, userEnabled = false)
            }
        }
    }
}

class PaceStepWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val container = (context.applicationContext as PaceApplication).container
                val dao = container.database.dailyStepsDao()
                render(context, dao.forDay(LocalDate.now().toString()), ids, container.settingsRepository.preferences.first().units == PaceUnits.Imperial)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        internal fun render(context: Context, value: DailySteps?, widgetIds: IntArray? = null, imperial: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = widgetIds ?: manager.getAppWidgetIds(ComponentName(context, PaceStepWidget::class.java))
            if (ids.isEmpty()) return
            val count = value?.count?.takeIf { value.day == LocalDate.now().toString() } ?: 0L
            val views = RemoteViews(context.packageName, R.layout.pace_step_widget).apply {
                setTextViewText(R.id.pace_step_value, NumberFormat.getIntegerInstance().format(count))
                setTextViewText(R.id.pace_step_estimates, context.getString(
                    R.string.pace_steps_estimated_widget,
                    estimatedDistance(count, imperial),
                    estimatedCalories(count),
                ))
                setOnClickPendingIntent(R.id.pace_step_widget, PaceSteps.openApp(context))
            }
            manager.updateAppWidget(ids, views)
        }
    }
}
