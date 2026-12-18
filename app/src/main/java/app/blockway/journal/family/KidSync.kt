package app.blockway.journal.family

import android.content.Context
import app.blockway.journal.BuildConfig
import app.blockway.journal.alarms.Alarms
import app.blockway.journal.data.Store
import app.blockway.journal.email.DigestSender
import app.blockway.journal.email.Secrets
import app.blockway.journal.screentime.ScreenTime
import app.blockway.journal.watch.WatchService
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Reeyansh's side of the link with Journal Master.
 * - Login: his username and password unlock family/settings.json; the key is then kept in the phone's keystore.
 * - Check: is there a newer settings file? It waits on the Update card until he taps Update.
 * - Upload: his progress goes back to family/progress.json, sealed with the same key.
 */
object KidSync {
    const val SETTINGS = "family/settings.json"
    const val PROGRESS = "family/progress.json"
    private const val PREFS = "family"
    private const val CHECK_EVERY_MS = 10 * 60_000L
    private const val UPLOAD_EVERY_MS = 30 * 60_000L

    /** New settings from a parent, waiting for him to tap Update. */
    val pending = MutableStateFlow<FamilySettings?>(null)
    /** His password was changed in Journal Master: he needs to log in again. */
    val needsLogin = MutableStateFlow(false)

    private fun key(ctx: Context): Vault.Key? = Secrets.get(ctx, "familyKey")?.let { runCatching { Vault.Key.decode(it) }.getOrNull() }

    /** Logs him in and puts the settings in place. Returns null on success, or what to tell him. Call off the main thread. */
    fun login(ctx: Context, username: String, password: String): String? {
        val sealed = try { GitHub().readFresh(SETTINGS) } catch (e: IOException) { return "Can't reach the internet. Check Wi-Fi and try again." }
            ?: return "Your app isn't set up yet. Ask your parent to press Send in Journal Master."
        val (key, text) = try { Vault.openWith(username, password, sealed) } catch (e: Vault.WrongPassword) {
            return "That username or password isn't right. Check with your parent."
        } catch (e: Exception) { return "Something went wrong reading your settings. Ask your parent to press Send again." }
        val f = FamilySettings.decode(text)
        if (!f.username.trim().equals(username.trim(), ignoreCase = true)) return "That username or password isn't right. Check with your parent."
        Secrets.put(ctx, "familyKey", key.encode())
        Store.get(ctx).update { it.copy(kidUser = f.username.trim().lowercase()) }
        apply(ctx, f)
        needsLogin.value = false
        return null
    }

    /** Puts a settings file in place: state, email password, upload token, email time. */
    fun apply(ctx: Context, f: FamilySettings) {
        Store.get(ctx).update { FamilySettings.apply(it, f) }
        if (f.appPassword.isNotBlank() && Secrets.appPassword(ctx) != f.appPassword.replace(" ", "")) Secrets.setAppPassword(ctx, f.appPassword)
        Secrets.put(ctx, "uploadToken", f.uploadToken.ifBlank { null })
        Alarms.scheduleDigest(ctx)
        pending.value = null
        Thread { runCatching { upload(ctx, force = true) } }.start()
    }

    /** Looks for newer settings (at most every few minutes unless forced). Call off the main thread. */
    fun check(ctx: Context, force: Boolean = false) {
        val s = Store.get(ctx).value
        if (!s.onboarded || s.kidUser.isBlank()) return
        val key = key(ctx) ?: run { needsLogin.value = true; return }
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("lastCheck", 0) < CHECK_EVERY_MS) return
        val sealed = runCatching { GitHub().readFresh(SETTINGS, Secrets.get(ctx, "uploadToken")) }.getOrNull() ?: return
        prefs.edit().putLong("lastCheck", now).apply()
        if (!Vault.matches(key, sealed)) { needsLogin.value = true; return }
        val f = try { FamilySettings.decode(Vault.open(key, sealed)) } catch (e: Vault.WrongPassword) { needsLogin.value = true; return } catch (e: Exception) { return }
        if (!f.username.trim().equals(s.kidUser, ignoreCase = true)) { needsLogin.value = true; return }
        pending.value = if (f.rev > s.familyRev) f else null
    }

    /** Sends his progress to Journal Master (at most every half hour unless forced). Call off the main thread. */
    fun upload(ctx: Context, force: Boolean = false) {
        val token = Secrets.get(ctx, "uploadToken") ?: return
        val key = key(ctx) ?: return
        val store = Store.get(ctx)
        if (store.value.kidUser.isBlank()) return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!force && now - prefs.getLong("lastUpload", 0) < UPLOAD_EVERY_MS) return
        val p = Progress(now, BuildConfig.VERSION_NAME, store.value.familyRev,
            usageAccess = runCatching { ScreenTime.hasAccess(ctx) }.getOrDefault(false),
            journeyOn = runCatching { WatchService.isOn(ctx) }.getOrDefault(false),
            emailReady = DigestSender.isConfigured(ctx), state = withToday(ctx, store.value))
        GitHub().write(PROGRESS, Vault.seal(key, p.encode()), token, "Progress from Duggu's Journal")
        prefs.edit().putLong("lastUpload", now).apply()
    }

    /** Adds today's screen time (normally only past days are kept) and app names, so Journal Master can show them. */
    private fun withToday(ctx: Context, s: app.blockway.journal.data.AppState): app.blockway.journal.data.AppState {
        val day = runCatching { ScreenTime.day(ctx, java.time.LocalDate.now()) }.getOrNull() ?: return s
        return s.copy(screenCache = s.screenCache + (day.date to day.apps.associate { it.pkg to it.ms }),
            labelCache = s.labelCache + day.apps.associate { it.pkg to it.label })
    }
}
