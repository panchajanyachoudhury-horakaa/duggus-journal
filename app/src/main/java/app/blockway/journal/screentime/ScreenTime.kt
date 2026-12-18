package app.blockway.journal.screentime

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import app.blockway.journal.data.Store
import java.time.LocalDate
import java.time.ZoneId

/** One foreground/background change, reduced from Android's UsageEvents so the maths can be unit-tested. */
data class Ev(val pkg: String, val cls: String, val type: Int, val ts: Long)

data class AppUsage(val pkg: String, val label: String, val ms: Long)
data class DayUsage(val date: String, val totalMs: Long, val apps: List<AppUsage>)

object ScreenTime {
    // Values of UsageEvents.Event constants.
    const val RESUMED = 1; const val PAUSED = 2; const val STOPPED = 23
    const val SCREEN_OFF = 16; const val KEYGUARD_SHOWN = 17; const val SHUTDOWN = 26

    /**
     * Foreground time per app between [start] and [end] from a stream of events.
     * An app counts as on screen while at least one of its activities is resumed; screen-off or lock ends everything.
     */
    fun foregroundMs(events: List<Ev>, start: Long, end: Long, openUntil: Long = end): Map<String, Long> {
        val resumed = HashMap<String, MutableSet<String>>()
        val since = HashMap<String, Long>()
        val total = HashMap<String, Long>()
        fun add(pkg: String, from: Long, to: Long) {
            val a = maxOf(from, start); val b = minOf(to, end)
            if (b > a) total[pkg] = (total[pkg] ?: 0L) + (b - a)
        }
        fun closeAll(ts: Long) {
            since.forEach { (p, t) -> add(p, t, ts) }
            since.clear(); resumed.clear()
        }
        for (e in events.sortedBy { it.ts }) {
            when (e.type) {
                RESUMED -> {
                    val set = resumed.getOrPut(e.pkg) { mutableSetOf() }
                    if (set.isEmpty()) since[e.pkg] = e.ts
                    set.add(e.cls)
                }
                PAUSED, STOPPED -> {
                    val set = resumed[e.pkg] ?: continue
                    if (set.remove(e.cls) && set.isEmpty()) {
                        since.remove(e.pkg)?.let { add(e.pkg, it, e.ts) }
                    }
                }
                SCREEN_OFF, KEYGUARD_SHOWN, SHUTDOWN -> closeAll(e.ts)
            }
        }
        // Whatever is still open is on screen right now (only meaningful for today).
        since.forEach { (p, t) -> add(p, t, openUntil) }
        return total
    }

    fun hasAccess(ctx: Context): Boolean {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT)
            ctx.checkCallingOrSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        else mode == AppOpsManager.MODE_ALLOWED
    }

    fun accessIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).let {
            if (it.resolveActivity(ctx.packageManager) != null) it
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Screen time for one day. Past days are cached in the app's own data because Android only keeps
     * detailed events for a few days. Returns null when usage access has not been granted.
     */
    fun day(ctx: Context, date: LocalDate): DayUsage? {
        val store = Store.get(ctx)
        val key = date.toString()
        val today = LocalDate.now()
        val cached = store.value.screenCache[key]
        val raw: Map<String, Long> = if (date.isBefore(today) && cached != null) cached else {
            if (!hasAccess(ctx)) return cached?.let { toDay(ctx, key, it) }
            val zone = ZoneId.systemDefault()
            val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
            val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val now = System.currentTimeMillis()
            val end = minOf(dayEnd, now)
            val events = readEvents(ctx, start - 3 * 3600_000L, end)
            val ms = foregroundMs(events, start, end, openUntil = if (date == today) now else dayEnd)
                .filterKeys { countable(ctx, it) }
            if (ms.isEmpty() && cached != null) cached else {
                if (date.isBefore(today) && ms.isNotEmpty()) {
                    store.update { s -> s.copy(screenCache = (s.screenCache + (key to ms)).toList().sortedBy { it.first }.takeLast(60).toMap()) }
                }
                ms
            }
        }
        return toDay(ctx, key, raw)
    }

    fun week(ctx: Context, today: LocalDate): List<DayUsage?> = (6 downTo 0).map { day(ctx, today.minusDays(it.toLong())) }

    private fun toDay(ctx: Context, key: String, raw: Map<String, Long>): DayUsage {
        val apps = raw.filter { it.value >= 60_000 }.map { (p, ms) -> AppUsage(p, label(ctx, p), ms) }.sortedByDescending { it.ms }
        return DayUsage(key, raw.values.sum(), apps)
    }

    private fun readEvents(ctx: Context, from: Long, to: Long): List<Ev> {
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val out = ArrayList<Ev>()
        val it = usm.queryEvents(from, to) ?: return out
        val e = UsageEvents.Event()
        while (it.hasNextEvent()) {
            it.getNextEvent(e)
            val t = e.eventType
            if (t == RESUMED || t == PAUSED || t == STOPPED || t == SCREEN_OFF || t == KEYGUARD_SHOWN || t == SHUTDOWN) {
                out.add(Ev(e.packageName ?: "", e.className ?: "", t, e.timeStamp))
            }
        }
        return out
    }

    private var homePkgs: Set<String>? = null
    /** Leave out the home screen and system parts that are not apps he opens. */
    private fun countable(ctx: Context, pkg: String): Boolean {
        if (pkg.isEmpty() || pkg == "android" || pkg.startsWith("com.android.systemui")) return false
        val homes = homePkgs ?: ctx.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
        ).map { it.activityInfo.packageName }.toSet().also { homePkgs = it }
        if (pkg in homes) return false
        return pkg == ctx.packageName || ctx.packageManager.getLaunchIntentForPackage(pkg) != null
    }

    fun label(ctx: Context, pkg: String): String {
        if (pkg == ctx.packageName) return "Duggu's Journal (this app)"
        Store.get(ctx).value.labelCache[pkg]?.let { return it }
        val l = runCatching {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg.substringAfterLast('.'))
        Store.get(ctx).update { it.copy(labelCache = it.labelCache + (pkg to l)) }
        return l
    }

    fun fmt(ms: Long): String {
        val m = (ms / 60_000).toInt()
        return if (m < 60) "$m m" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} m"
    }
}
