package app.blockway.journal.email

import android.content.Context
import app.blockway.journal.data.DigestStatus
import app.blockway.journal.data.Store
import app.blockway.journal.screentime.ScreenTime
import java.time.LocalDate
import java.time.LocalDateTime

/** Sends the daily email for a date and records the result. Runs on a background thread. */
object DigestSender {
    private val lock = Any()

    fun isConfigured(ctx: Context): Boolean {
        val st = Store.get(ctx).value.settings
        return st.senderEmail.isNotBlank() && st.parentEmails.any { it.isNotBlank() } && Secrets.hasAppPassword(ctx)
    }

    /** Dates whose email is due but not yet sent: yesterday (if missed) and today once the send time has passed. */
    fun pendingDates(ctx: Context, now: LocalDateTime = LocalDateTime.now()): List<LocalDate> {
        val s = Store.get(ctx).value
        val today = now.toLocalDate()
        val install = runCatching { LocalDate.parse(s.installDate) }.getOrDefault(today)
        val sendTimePassed = now.toLocalTime() >= java.time.LocalTime.of(s.settings.sendHour, s.settings.sendMinute)
        return listOfNotNull(today.minusDays(1).takeIf { !it.isBefore(install) }, today.takeIf { sendTimePassed })
            .filter { s.digests[it.toString()]?.ok != true }
    }

    /** Returns null on success, or a short error message. */
    fun send(ctx: Context, date: LocalDate, test: Boolean = false): String? = synchronized(lock) {
        val store = Store.get(ctx)
        val s = store.value
        if (!test && s.digests[date.toString()]?.ok == true) return null
        if (!isConfigured(ctx)) return "Email isn't set up yet (Journal Master)."
        val password = Secrets.appPassword(ctx) ?: return "The saved app password can't be read. Send it again from Journal Master."
        val recipients = s.settings.parentEmails.map { it.trim() }.filter { it.isNotBlank() }
        val usage = runCatching { ScreenTime.day(ctx, date) }.getOrNull()
        val week = runCatching { ScreenTime.week(ctx, date) }.getOrDefault(emptyList())
        val weekly = !test && Digest.isWeeklyDay(date) && s.settings.weeklyBackup
        val historyOn = runCatching { app.blockway.journal.watch.WatchService.isOn(ctx) }.getOrDefault(false)
        val mail = Digest.build(s, date, usage, week, includeWeek = weekly, historyOn = historyOn)
        val attachments = if (weekly) listOf(Mime.Attachment("duggus-journal-backup-$date.json", "application/json", store.export().toByteArray())) else emptyList()
        val message = Mime.build("Duggu's Journal", s.settings.senderEmail.trim(), recipients,
            (if (test) "[Test] " else "") + mail.subject, mail.text, mail.html, attachments)
        val error = runCatching { Smtp().send(s.settings.senderEmail.trim(), password, recipients, message) }
            .exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        if (!test) store.update { it.copy(digests = (it.digests + (date.toString() to DigestStatus(error == null, System.currentTimeMillis(), error ?: ""))).toList().takeLast(60).toMap()) }
        if (!test && error == null) runCatching { app.blockway.journal.family.KidSync.upload(ctx, force = true) }
        return error
    }

    /** Sends everything pending. Returns true when nothing is left to send. */
    fun sendPending(ctx: Context): Boolean {
        if (!isConfigured(ctx)) return true
        return pendingDates(ctx).map { send(ctx, it) }.all { it == null }
    }
}
