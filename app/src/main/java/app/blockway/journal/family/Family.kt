package app.blockway.journal.family

import app.blockway.journal.data.AppState
import app.blockway.journal.data.Boost
import app.blockway.journal.data.Json
import app.blockway.journal.data.Quest
import org.json.JSONArray
import org.json.JSONObject

/** A homework quest set from Journal Master. */
data class ParentQuest(val id: String, val date: String, val subjectId: Int, val title: String)

/**
 * Everything Journal Master sends to Reeyansh's phone, as one file (family/settings.json, sealed by Vault).
 * rev goes up every time a parent presses Send, so his app knows there is something new.
 */
data class FamilySettings(
    val rev: Long = 0,
    val childName: String = "",
    val username: String = "",
    val parentEmails: List<String> = listOf("", ""),
    val senderEmail: String = "",
    val appPassword: String = "",
    val sendHour: Int = 20,
    val sendMinute: Int = 0,
    val screenTargetMin: Int = 120,
    val subjectNames: Map<Int, String> = emptyMap(),
    val quests: List<ParentQuest> = emptyList(),
    val boosts: List<Boost> = emptyList(),
    /** GitHub token his app uses to send its progress back. Blank: his app sends nothing. */
    val uploadToken: String = "",
    /** A progress backup to put back on his phone once (after a reinstall). */
    val restoreId: String = "",
    val restoreState: String = "",
) {
    fun encode(): String = JSONObject().apply {
        put("v", 1); put("rev", rev); put("childName", childName); put("username", username)
        put("parentEmails", JSONArray(parentEmails)); put("senderEmail", senderEmail); put("appPassword", appPassword)
        put("sendHour", sendHour); put("sendMinute", sendMinute); put("screenTargetMin", screenTargetMin)
        put("subjectNames", JSONObject().apply { subjectNames.forEach { (k, v) -> put(k.toString(), v) } })
        put("quests", JSONArray(quests.map { JSONObject().put("id", it.id).put("date", it.date).put("subjectId", it.subjectId).put("title", it.title) }))
        put("boosts", JSONArray(boosts.map { JSONObject().put("id", it.id).put("date", it.date).put("subjectId", it.subjectId).put("ore", it.ore).put("message", it.message) }))
        put("uploadToken", uploadToken); put("restoreId", restoreId); put("restoreState", restoreState)
    }.toString()

    companion object {
        fun decode(text: String): FamilySettings {
            val o = JSONObject(text)
            fun arr(name: String) = o.optJSONArray(name).let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it) } }
            return FamilySettings(
                rev = o.optLong("rev"), childName = o.optString("childName"), username = o.optString("username"),
                parentEmails = o.optJSONArray("parentEmails").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) } }
                    .let { (it + listOf("", "")).take(2) },
                senderEmail = o.optString("senderEmail"), appPassword = o.optString("appPassword"),
                sendHour = o.optInt("sendHour", 20), sendMinute = o.optInt("sendMinute", 0), screenTargetMin = o.optInt("screenTargetMin", 120),
                subjectNames = o.optJSONObject("subjectNames").let { j -> j?.keys()?.asSequence()?.associate { it.toInt() to j.getString(it) } ?: emptyMap() },
                quests = arr("quests").map { ParentQuest(it.getString("id"), it.getString("date"), it.getInt("subjectId"), it.getString("title")) },
                boosts = arr("boosts").map { Boost(it.getString("id"), it.getString("date"), it.getInt("subjectId"), it.getInt("ore"), it.optString("message")) },
                uploadToken = o.optString("uploadToken"), restoreId = o.optString("restoreId"), restoreState = o.optString("restoreState"),
            )
        }

        /** What's new for him, in a few words, for the Update card. Empty when nothing changed that he'd notice. */
        fun whatsNew(s: AppState, f: FamilySettings): List<String> {
            val have = s.quests.map { it.id }.toSet()
            val newQuests = f.quests.count { it.id !in have }
            val newBoosts = f.boosts.count { b -> s.boosts.none { it.id == b.id } }
            return listOfNotNull(
                if (newQuests > 0) "$newQuests new homework quest" + (if (newQuests > 1) "s" else "") else null,
                if (newBoosts > 0) "$newBoosts boost" + (if (newBoosts > 1) "s" else "") + " to collect" else null,
                if (f.restoreId.isNotBlank() && f.restoreId != s.restoreId) "your saved progress" else null,
            ).ifEmpty { listOf("new settings") }
        }

        /**
         * Puts Journal Master's settings into his app's state. Pure, so it can be tested; the app password and
         * upload token are kept by the caller in the phone's keystore, never in the state file.
         */
        fun apply(s0: AppState, f: FamilySettings): AppState {
            var s = s0
            if (f.restoreId.isNotBlank() && f.restoreId != s.restoreId && f.restoreState.isNotBlank()) {
                val r = runCatching { Json.decode(f.restoreState) }.getOrNull()
                if (r != null) s = r.copy(onboarded = true, settings = s.settings, session = s.session, kidUser = s.kidUser,
                    activeTrip = null, digests = s.digests, installDate = s.installDate.ifBlank { r.installDate })
                s = s.copy(restoreId = f.restoreId)
            }
            val sentIds = f.quests.map { it.id }.toSet()
            val keptQuests = s.quests.filter { !it.byParent || it.doneDate != null || it.id in sentIds }
            val haveIds = keptQuests.map { it.id }.toSet()
            val added = f.quests.filter { it.id !in haveIds }.map { Quest(it.id, it.date, it.subjectId, it.title, byParent = true) }
            val newBoosts = f.boosts.filter { b -> s.boosts.none { it.id == b.id } }.map { it.copy(seen = false) }
            return s.copy(
                settings = s.settings.copy(
                    childName = f.childName.ifBlank { s.settings.childName },
                    parentEmails = f.parentEmails, senderEmail = f.senderEmail.trim().lowercase(),
                    sendHour = f.sendHour, sendMinute = f.sendMinute, screenTargetMin = f.screenTargetMin),
                subjects = s.subjects.map { sub -> f.subjectNames[sub.id]?.takeIf { it.isNotBlank() }?.let { sub.copy(name = it) } ?: sub },
                quests = keptQuests.map { q -> f.quests.firstOrNull { it.id == q.id && q.doneDate == null }?.let { q.copy(title = it.title, subjectId = it.subjectId) } ?: q } + added,
                boosts = s.boosts + newBoosts,
                familyRev = f.rev,
            )
        }
    }
}

/** What his app sends back (family/progress.json, sealed with the same key): his whole journal plus a health check. */
data class Progress(
    val at: Long,
    val appVersion: String,
    val appliedRev: Long,
    val usageAccess: Boolean,
    val journeyOn: Boolean,
    val emailReady: Boolean,
    val state: AppState,
) {
    fun encode(): String = JSONObject().put("v", 1).put("at", at).put("appVersion", appVersion).put("appliedRev", appliedRev)
        .put("usageAccess", usageAccess).put("journeyOn", journeyOn).put("emailReady", emailReady)
        .put("state", JSONObject(Json.encode(state))).toString()

    companion object {
        fun decode(text: String): Progress = JSONObject(text).let {
            Progress(it.optLong("at"), it.optString("appVersion"), it.optLong("appliedRev"), it.optBoolean("usageAccess"),
                it.optBoolean("journeyOn"), it.optBoolean("emailReady"), Json.decode(it.getJSONObject("state").toString()))
        }
    }
}
