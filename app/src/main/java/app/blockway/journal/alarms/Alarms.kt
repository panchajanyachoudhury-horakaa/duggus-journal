package app.blockway.journal.alarms

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import app.blockway.journal.MainActivity
import app.blockway.journal.R
import app.blockway.journal.data.Store
import app.blockway.journal.email.DigestSender
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.concurrent.thread

object Alarms {
    private const val DIGEST_RC = 1
    private const val TRIP_RC = 2
    private const val RETRY_JOB = 7

    private fun am(ctx: Context) = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    private fun setExact(ctx: Context, at: Long, pi: PendingIntent) {
        val am = am(ctx)
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Arms the next daily email at the parent's chosen time. */
    fun scheduleDigest(ctx: Context) {
        val st = Store.get(ctx).value.settings
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(st.sendHour, st.sendMinute)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        setExact(ctx, at, digestPi(ctx))
    }

    private fun digestPi(ctx: Context) = PendingIntent.getBroadcast(ctx, DIGEST_RC,
        Intent(ctx, DigestAlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun scheduleTripEnd(ctx: Context, at: Long) = setExact(ctx, at, tripPi(ctx))
    fun cancelTripEnd(ctx: Context) = am(ctx).cancel(tripPi(ctx))
    private fun tripPi(ctx: Context) = PendingIntent.getBroadcast(ctx, TRIP_RC,
        Intent(ctx, TripEndReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** If sending failed (no internet), try again as soon as there is a connection. */
    fun scheduleRetry(ctx: Context) {
        val js = ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        js.schedule(JobInfo.Builder(RETRY_JOB, ComponentName(ctx, DigestRetryJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(10 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true).build())
    }

    /** Called when the app opens or the phone restarts: re-arm, and send anything that was missed. */
    fun catchUp(ctx: Context) {
        scheduleDigest(ctx)
        val app = ctx.applicationContext
        thread(name = "digest-catchup") { if (!DigestSender.sendPending(app)) scheduleRetry(app) }
    }

    const val CHANNEL_TRIPS = "trips"
    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL_TRIPS, "Mining trips", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Tells you when a study trip is finished"
            enableVibration(true)
        })
    }
}

class DigestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        thread(name = "digest-send") {
            try {
                if (!DigestSender.sendPending(app)) Alarms.scheduleRetry(app)
            } finally {
                Alarms.scheduleDigest(app)
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Alarms.catchUp(context)
        // A trip that was running when the phone restarted: re-arm its end alert.
        Store.get(context).value.activeTrip?.let { t ->
            if (t.pausedAt == null) Alarms.scheduleTripEnd(context, System.currentTimeMillis() + t.remainingMs(System.currentTimeMillis()))
        }
    }
}

class TripEndReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val trip = Store.get(context).value.activeTrip ?: return
        val subject = Store.get(context).value.subject(trip.subjectId)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(context, Alarms.CHANNEL_TRIPS)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Trip complete!")
            .setContentText("${subject.companionName} found ore. Come back to the crafting table.")
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(1, n) }
    }
}

class DigestRetryJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "digest-retry") { jobFinished(params, !DigestSender.sendPending(applicationContext)) }
        return true
    }
    override fun onStopJob(params: JobParameters) = true
}
