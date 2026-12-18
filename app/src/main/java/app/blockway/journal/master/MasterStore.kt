package app.blockway.journal.master

import android.content.Context
import app.blockway.journal.family.FamilySettings
import app.blockway.journal.family.GitHub
import app.blockway.journal.family.KidSync
import app.blockway.journal.family.Progress
import app.blockway.journal.family.Vault
import app.blockway.journal.email.Secrets
import app.blockway.journal.update.Updater
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

/** Everything Journal Master keeps on the parent's phone. Stored as one blob encrypted by the phone's keystore. */
data class MasterState(
    val pinSalt: String = "",
    val pinHash: String = "",
    val token: String = "",
    val kidPassword: String = "",
    val keySalt: String = "",          // base64; changes whenever his username or password changes
    val shareProgress: Boolean = true,  // give his app the token so it can send its progress back
    val draft: FamilySettings = FamilySettings(),
    val sent: String = "",              // the draft as last sent, to spot unsent changes
    val sentRev: Long = 0,
    val progress: String = "",          // his last progress, already unlocked
    val progressNote: String = "",
) {
    fun encode(): String = JSONObject().put("pinSalt", pinSalt).put("pinHash", pinHash).put("token", token)
        .put("kidPassword", kidPassword).put("keySalt", keySalt).put("shareProgress", shareProgress)
        .put("draft", draft.encode()).put("sent", sent).put("sentRev", sentRev)
        .put("progress", progress).put("progressNote", progressNote).toString()

    /** The draft as it would be sent, without the parts that change on every send. */
    fun comparable(): String = draft.copy(rev = 0, uploadToken = "").encode() + "|" + kidPassword + "|" + shareProgress
    val unsent: Boolean get() = comparable() != sent

    companion object {
        fun decode(s: String): MasterState = JSONObject(s).let {
            MasterState(it.optString("pinSalt"), it.optString("pinHash"), it.optString("token"), it.optString("kidPassword"),
                it.optString("keySalt"), it.optBoolean("shareProgress", true),
                runCatching { FamilySettings.decode(it.optString("draft")) }.getOrDefault(FamilySettings()),
                it.optString("sent"), it.optLong("sentRev"), it.optString("progress"), it.optString("progressNote"))
        }
    }
}

class MasterStore private constructor(initial: MasterState, private val save: (String) -> Unit) {
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<MasterState> = _state
    val value get() = _state.value
    private var cachedKey: Pair<String, Vault.Key>? = null

    @Synchronized
    fun update(change: (MasterState) -> MasterState) {
        val old = _state.value
        var next = change(old)
        if (next == old) return
        // A new username or password gets a new salt, so the old key can't open new files.
        if (next.kidPassword != old.kidPassword || !next.draft.username.equals(old.draft.username, ignoreCase = true) || next.keySalt.isBlank())
            next = next.copy(keySalt = Base64.getEncoder().encodeToString(Vault.newSalt()))
        _state.value = next
        save(next.encode())
    }

    /** His key, as his app will make it from his username and password. Slow the first time (on purpose). */
    private fun key(s: MasterState): Vault.Key {
        val id = s.draft.username.lowercase() + "\n" + s.kidPassword + "\n" + s.keySalt
        cachedKey?.let { if (it.first == id) return it.second }
        return Vault.derive(s.draft.username, s.kidPassword, Base64.getDecoder().decode(s.keySalt)).also { cachedKey = id to it }
    }

    /** What still needs filling in before Send works, or null if ready. */
    fun missing(s: MasterState = value): String? = when {
        s.token.isBlank() -> "Add your GitHub token (Releases tab)."
        s.draft.username.isBlank() -> "Choose his username."
        s.kidPassword.length < 10 -> "His password needs at least 10 characters. Tap \"Make a new password\"."
        s.draft.parentEmails.all { it.isBlank() } -> "Add at least one parent email."
        s.draft.senderEmail.isBlank() -> "Add the journal's Gmail address."
        s.draft.appPassword.replace(" ", "").length < 16 -> "Add the 16-letter Gmail app password."
        else -> null
    }

    /** Seals the settings with his key and puts them in the repo. Returns null on success, or what went wrong. */
    fun send(): String? {
        missing()?.let { return it }
        val s = value
        val cutoff = java.time.LocalDate.now().minusDays(60).toString()
        val rev = System.currentTimeMillis()
        val f = s.draft.copy(rev = rev, username = s.draft.username.trim().lowercase(),
            boosts = s.draft.boosts.filter { it.date >= cutoff },
            uploadToken = if (s.shareProgress) s.token else "")
        return try {
            GitHub().write(KidSync.SETTINGS, Vault.seal(key(s), f.encode()), s.token, "Settings from Journal Master")
            update { it.copy(draft = it.draft.copy(boosts = f.boosts), sent = it.copy(draft = it.draft.copy(boosts = f.boosts)).comparable(), sentRev = rev) }
            null
        } catch (e: Exception) { e.message ?: "No internet?" }
    }

    /** Fetches and unlocks his latest progress. Returns a note for the screen. */
    fun refreshProgress(): String {
        val s = value
        if (s.token.isBlank() || s.draft.username.isBlank() || s.kidPassword.isBlank()) return "Finish setup and press Send first."
        val note = try {
            val sealed = GitHub().read(KidSync.PROGRESS, s.token)
            when {
                sealed == null -> "Nothing from his phone yet. It sends after he logs in, and every evening."
                !Vault.matches(key(s), sealed) -> "His phone is still using his old password. He'll be asked to log in again next time he opens the app."
                else -> {
                    val text = Vault.open(key(s), sealed)
                    Progress.decode(text) // check it reads
                    update { it.copy(progress = text) }
                    ""
                }
            }
        } catch (e: Vault.WrongPassword) { "His progress can't be unlocked with the current password." } catch (e: Exception) { e.message ?: "No internet?" }
        update { it.copy(progressNote = note) }
        return note
    }

    data class Releases(val live: Updater.Release?, val waiting: Updater.Release?)

    /** The version his phone is offered, and one that's built but waiting for a parent. */
    fun releases(): Releases {
        val gh = GitHub()
        val token = value.token.ifBlank { null }
        val live = gh.readFresh("version.json", token)?.let { runCatching { Updater.parse(it) }.getOrNull() }
        val waiting = gh.readFresh("pending.json", token)?.let { runCatching { Updater.parse(it) }.getOrNull() }
            ?.takeIf { w -> live == null || w.versionCode > live.versionCode }
        return Releases(live, waiting)
    }

    /** Makes the waiting version the one his phone is offered. Returns null on success. */
    fun release(): String? {
        val token = value.token.ifBlank { return "Add your GitHub token first." }
        return try {
            val gh = GitHub()
            val pending = gh.read("pending.json", token) ?: return "Nothing is waiting."
            Updater.parse(pending)
            gh.write("version.json", pending, token, "Released by Journal Master")
            null
        } catch (e: Exception) { e.message ?: "No internet?" }
    }

    companion object {
        @Volatile private var instance: MasterStore? = null
        fun get(ctx: Context): MasterStore = instance ?: synchronized(this) {
            instance ?: run {
                val app = ctx.applicationContext
                val saved = Secrets.get(app, "master")?.let { runCatching { MasterState.decode(it) }.getOrNull() } ?: MasterState()
                MasterStore(saved) { Secrets.put(app, "master", it) }
            }.also { instance = it }
        }

        /** For tests: kept in memory only. */
        fun inMemory(state: MasterState = MasterState()) = MasterStore(state) {}

        private val words = ("apple arrow badge bamboo banana basket beach bear beetle berry bike bird blanket blue boat bolt book boot " +
            "bottle bridge brick brook brush bubble bucket bunny butter button cabin cactus cake camel camp candle canoe canyon " +
            "carrot castle cat cave cedar chalk cherry chess chip circle cliff clock cloud clover coast cobra coconut comet " +
            "compass copper coral cotton cookie cow crab crane crayon cricket crown crystal cub cup daisy desert diamond dino " +
            "dolphin donkey dragon drum duck eagle earth echo elbow ember engine falcon feather fern ferry fig flag flame flute " +
            "fog forest fossil fox frog frost garden gecko gem giant ginger glacier globe goat gold goose grape grass guitar " +
            "hammer harbor hawk hazel hedge helmet hero hill honey hoop horse igloo island ivy jacket jade jaguar jam jelly " +
            "jewel jungle kayak kettle kite kiwi koala ladder lake lamp lantern lava leaf lemon lion llama lobster lotus magnet " +
            "mango maple marble meadow melon meteor mint mitten monkey moon moose moss mountain mouse mud mushroom nest " +
            "noodle oak ocean octopus olive onion orange orbit otter owl paddle panda paper parrot peach peanut pebble pencil " +
            "penguin pepper piano pickle pilot pine pirate planet plum pocket pond pony popcorn potato puffin pumpkin puzzle " +
            "quartz quilt rabbit raccoon radio rain rainbow raven reef rhino river robin rocket rose ruby saddle sail salmon " +
            "sand saturn scarf seal seed shark shell ship silver skate sky sled sloth snail snow sock spark spider sponge " +
            "spoon squid star stone storm straw sugar summit sun swan taco tiger timber toast tomato torch tower tractor train " +
            "tree tulip tuna turtle umbrella valley violin volcano waffle walrus wave whale wheel willow wind wolf wombat yak zebra").split(" ")

        /** Four easy words and two digits, e.g. "otter-maple-comet-sled-47": easy to type once, very hard to guess. */
        fun suggestPassword(): String {
            val r = SecureRandom()
            return (1..4).joinToString("-") { words[r.nextInt(words.size)] } + "-" + (10 + r.nextInt(90))
        }
    }
}
