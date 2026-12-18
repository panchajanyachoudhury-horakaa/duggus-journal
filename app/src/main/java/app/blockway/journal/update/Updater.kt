package app.blockway.journal.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.blockway.journal.BuildConfig
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/**
 * Updates the same way as the family's other apps: a GitHub repo holds DuggusJournal.apk and version.json.
 * The app only reads those two files; it sends nothing. Android refuses any APK not signed with
 * the app's own key, so a changed file can't replace the app.
 */
object Updater {
    data class Release(val versionCode: Int, val versionName: String, val apk: String, val notes: String)

    val available = MutableStateFlow<Release?>(null)
    val status = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    private val base get() = "https://raw.githubusercontent.com/${BuildConfig.UPDATE_REPO}/main/"
    private const val PREFS = "updates"
    private const val CHECK_EVERY_MS = 3 * 3600_000L
    private const val MAX_APK_BYTES = 60L * 1024 * 1024

    val enabled get() = BuildConfig.UPDATE_REPO.isNotBlank()

    fun parse(json: String): Release = JSONObject(json).let {
        Release(it.getInt("versionCode"), it.optString("versionName"), it.optString("apk", "DuggusJournal.apk"), it.optString("notes"))
    }

    private fun get(url: String): HttpsURLConnection = (URL(url).openConnection() as HttpsURLConnection).apply {
        connectTimeout = 15_000; readTimeout = 30_000; useCaches = false; instanceFollowRedirects = true
    }

    /** Looks for a newer version, at most every few hours unless forced. Call off the main thread. */
    fun check(ctx: Context, force: Boolean = false): Release? {
        if (!enabled) return null
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("lastCheck", 0) < CHECK_EVERY_MS) return available.value
        val r = runCatching {
            val c = get(base + "version.json?t=$now")
            c.inputStream.bufferedReader().use { parse(it.readText()) }
        }.getOrNull() ?: return available.value
        prefs.edit().putLong("lastCheck", now).apply()
        available.value = if (r.versionCode > BuildConfig.VERSION_CODE && r.apk.matches(Regex("[A-Za-z0-9._-]+\\.apk"))) r else null
        return available.value
    }

    /** True when Android lets Duggu's Journal update itself without asking (it installed the last update itself). */
    fun canUpdateSilently(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        val installer = runCatching { ctx.packageManager.getInstallSourceInfo(ctx.packageName).installingPackageName }.getOrNull()
        return installer == ctx.packageName
    }

    /** Downloads and installs. Call off the main thread. Returns false if the child must first allow installs. */
    fun install(ctx: Context, r: Release): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            status.value = "First let Duggu's Journal install its own updates: switch on \"Allow from this source\", come back and tap Update again."
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        busy.value = true
        status.value = "Downloading version ${r.versionName}..."
        try {
            val file = File(ctx.cacheDir, "update.apk")
            val c = get(base + r.apk + "?t=${System.currentTimeMillis()}")
            var total = 0L
            c.inputStream.use { input -> file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    total += n; if (total > MAX_APK_BYTES) error("The update file is too big.")
                    out.write(buf, 0, n)
                }
            } }
            status.value = "Installing..."
            val pi = ctx.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(ctx.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = pi.createSession(params)
            pi.openSession(id).use { session ->
                file.inputStream().use { input -> session.openWrite("base.apk", 0, file.length()).use { out -> input.copyTo(out); session.fsync(out) } }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val done = PendingIntent.getBroadcast(ctx, id, Intent(ctx, UpdateResultReceiver::class.java).setPackage(ctx.packageName), flags)
                session.commit(done.intentSender)
            }
            file.delete()
        } catch (e: Exception) {
            busy.value = false
            status.value = "Update didn't work (${e.message ?: "no internet?"}). It will try again later."
        }
        return true
    }
}

/** Android reports the install result here; it may need the child to confirm once. */
class UpdateResultReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                Updater.status.value = "Tap Update on the screen Android shows."
                confirm?.let { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> { Updater.busy.value = false; Updater.status.value = "Updated!" }
            else -> {
                Updater.busy.value = false
                Updater.status.value = "Update didn't finish: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "cancelled"}."
            }
        }
    }
}
