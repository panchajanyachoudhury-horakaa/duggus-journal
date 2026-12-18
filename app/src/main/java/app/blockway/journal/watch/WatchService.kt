package app.blockway.journal.watch

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import app.blockway.journal.data.Store
import app.blockway.journal.data.WatchItem
import java.time.LocalDate

/**
 * Notes what he watches on YouTube and the websites he opens in Chrome, so the evening email can list them.
 * This is the only way Android allows one app to see another's content, and only after the child switches it on
 * himself in Settings (it can't be turned on silently). It never reads anything the child types, only page titles
 * and web addresses, and it keeps just a few days on the phone.
 *
 * Built light for an old, slow phone: it listens only to "screen changed" events (not the constant stream of
 * content changes), scans only a shallow slice of the screen, ignores repeats, and saves to disk at most once
 * every 20 seconds in one batch rather than writing after every video.
 */
class WatchService : AccessibilityService() {

    private var lastYt = ""
    private var lastWeb = ""
    private var lastEventAt = 0L
    private val pending = ArrayList<WatchItem>()
    private val main = Handler(Looper.getMainLooper())
    private var flushQueued = false

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        // Cheap throttle: never do real work more than twice a second, whatever arrives.
        val now = System.currentTimeMillis()
        if (now - lastEventAt < 500) return
        lastEventAt = now
        when (event.packageName?.toString()) {
            "com.google.android.youtube", "app.rvx.android.youtube", "com.google.android.apps.youtube.kids" -> grab("title", "yt") { it != lastYt }.also { if (it != null) lastYt = it }
            "com.android.chrome", "org.chromium.chrome", "com.chrome.beta" -> grabWeb()
        }
    }

    private fun grabWeb() {
        val raw = grab("url_bar", null) { true } ?: return
        val host = host(raw) ?: return
        if (host == lastWeb) return
        lastWeb = host
        note("web", host)
    }

    /** Reads the first matching node's text and, if [keep] accepts it, records it. Returns the text seen. */
    private inline fun grab(idEndsWith: String, kind: String?, keep: (String) -> Boolean): String? {
        val root = rootInActiveWindow ?: return null
        val text = firstText(root, idEndsWith)?.trim()?.takeIf { it.length in 3..200 } ?: return null
        if (kind != null && keep(text)) note(kind, text)
        return text
    }

    private fun host(s: String): String? {
        if (s.isBlank() || s.contains(' ') || !s.contains('.')) return null
        val h = s.removePrefix("https://").removePrefix("http://").substringBefore('/').removePrefix("www.").lowercase()
        return if (h.contains('.') && h.length in 4..100) h else null
    }

    /** Finds the text of the first node whose view id ends with the given name. Shallow, to stay cheap. */
    private fun firstText(root: AccessibilityNodeInfo, idEndsWith: String): String? {
        runCatching { root.findAccessibilityNodeInfosByViewId("*:id/$idEndsWith") }
            .getOrNull()?.firstOrNull { !TextUtils.isEmpty(it.text) }?.let { return it.text.toString() }
        // Fall back to a shallow breadth scan (budget kept small for slow phones).
        val q = ArrayDeque<AccessibilityNodeInfo>(); q.add(root); var seen = 0
        while (q.isNotEmpty() && seen < 120) {
            val n = q.removeFirst(); seen++
            if ((n.viewIdResourceName?.endsWith("/$idEndsWith") == true) && !TextUtils.isEmpty(n.text)) return n.text.toString()
            for (i in 0 until n.childCount) n.getChild(i)?.let { q.add(it) }
        }
        return null
    }

    /** Buffers the item and flushes the buffer to disk at most once every 20 s, to spare the disk and CPU. */
    private fun note(kind: String, label: String) {
        val today = LocalDate.now().toString()
        if (pending.lastOrNull()?.let { it.kind == kind && it.label == label } == true) return
        pending.add(WatchItem(today, kind, label, System.currentTimeMillis()))
        if (pending.size >= 40) flush() else if (!flushQueued) { flushQueued = true; main.postDelayed({ flush() }, FLUSH_MS) }
    }

    private fun flush() {
        flushQueued = false
        if (pending.isEmpty()) return
        val batch = ArrayList(pending); pending.clear()
        val cutoff = LocalDate.now().minusDays(KEEP_DAYS).toString()
        Store.get(applicationContext).update { s ->
            val merged = (s.history + batch).filter { it.date >= cutoff }
            // Drop immediate duplicates, then cap.
            val out = ArrayList<WatchItem>(merged.size)
            for (it in merged) if (out.lastOrNull()?.let { p -> p.kind == it.kind && p.label == it.label && p.date == it.date } != true) out.add(it)
            s.copy(history = out.takeLast(MAX_ITEMS))
        }
    }

    override fun onInterrupt() { flush() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { flush(); return super.onUnbind(intent) }

    companion object {
        private const val KEEP_DAYS = 6L
        private const val MAX_ITEMS = 1200
        private const val FLUSH_MS = 20_000L

        /** True when the child has switched Duggu's Journal on in Accessibility settings. */
        fun isOn(ctx: Context): Boolean {
            val flat = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val me = ctx.packageName
            return flat.split(':').any { it.substringBefore('/').equals(me, true) && it.contains("WatchService") }
        }
    }
}
