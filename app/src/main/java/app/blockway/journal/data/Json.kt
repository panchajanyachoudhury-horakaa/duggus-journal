package app.blockway.journal.data

import org.json.JSONArray
import org.json.JSONObject

/** Hand-written JSON mapping (org.json ships with Android, so no extra library is needed). */
object Json {

    fun encode(s: AppState): String = JSONObject().apply {
        put("v", 1)
        put("onboarded", s.onboarded)
        put("installDate", s.installDate)
        put("settings", JSONObject().apply {
            val st = s.settings
            put("childName", st.childName)
            put("parentEmails", JSONArray(st.parentEmails))
            put("senderEmail", st.senderEmail)
            put("sendHour", st.sendHour); put("sendMinute", st.sendMinute)
            put("screenTargetMin", st.screenTargetMin)
            put("pinHash", st.pinHash); put("pinSalt", st.pinSalt)
            put("weeklyBackup", st.weeklyBackup)
            put("accounts", JSONArray(st.accounts.map {
                JSONObject().put("name", it.name).put("email", it.email).put("isChild", it.isChild).put("pinSalt", it.pinSalt).put("pinHash", it.pinHash)
            }))
        })
        put("subjects", JSONArray(s.subjects.map {
            JSONObject().put("id", it.id).put("name", it.name).put("creature", it.creature)
                .put("companionName", it.companionName).put("color", it.color).put("light", it.light)
        }))
        put("quests", JSONArray(s.quests.map {
            JSONObject().put("id", it.id).put("created", it.created).put("subjectId", it.subjectId)
                .put("title", it.title).put("doneDate", it.doneDate ?: "").put("byParent", it.byParent).put("rewarded", it.rewarded)
        }))
        put("trips", JSONArray(s.trips.map {
            JSONObject().put("id", it.id).put("date", it.date).put("subjectId", it.subjectId).put("topic", it.topic)
                .put("plannedMin", it.plannedMin).put("focusedSec", it.focusedSec).put("explanation", it.explanation)
                .put("rating", it.rating).put("ore", it.ore).put("isRecall", it.isRecall).put("endedAt", it.endedAt)
        }))
        put("recalls", JSONArray(s.recalls.map {
            JSONObject().put("id", it.id).put("subjectId", it.subjectId).put("topic", it.topic)
                .put("due", it.due).put("done", it.done)
        }))
        put("journal", JSONArray(s.journal.values.map {
            JSONObject().put("date", it.date).put("mood", it.mood).put("learned", it.learned)
                .put("hardest", it.hardest).put("distractions", JSONArray(it.distractions))
        }))
        put("ore", intMap(s.ore)); put("oreEarned", intMap(s.oreEarned))
        put("dailyOre", JSONObject(s.dailyOre as Map<*, *>))
        put("xp", s.xp)
        put("crafted", JSONArray(s.crafted))
        put("equipped", JSONObject().apply { s.equipped.forEach { (k, v) -> put(k.toString(), v) } })
        put("boosts", JSONArray(s.boosts.map {
            JSONObject().put("id", it.id).put("date", it.date).put("subjectId", it.subjectId)
                .put("ore", it.ore).put("message", it.message).put("seen", it.seen)
        }))
        put("digests", JSONObject().apply {
            s.digests.forEach { (d, st) -> put(d, JSONObject().put("ok", st.ok).put("at", st.at).put("error", st.error)) }
        })
        put("screenCache", JSONObject().apply {
            s.screenCache.forEach { (d, m) -> put(d, JSONObject(m as Map<*, *>)) }
        })
        put("labelCache", JSONObject(s.labelCache as Map<*, *>))
        s.activeTrip?.let { a ->
            put("activeTrip", JSONObject().put("subjectId", a.subjectId).put("topic", a.topic)
                .put("plannedMin", a.plannedMin).put("startedAt", a.startedAt)
                .put("pausedAt", a.pausedAt ?: -1L).put("pausedTotalMs", a.pausedTotalMs).put("autoPaused", a.autoPaused))
        }
        put("lastBackup", s.lastBackup)
        put("session", s.session)
        put("kidUser", s.kidUser); put("familyRev", s.familyRev); put("restoreId", s.restoreId)
        put("history", JSONArray(s.history.map {
            JSONObject().put("date", it.date).put("kind", it.kind).put("label", it.label).put("at", it.at)
        }))
    }.toString()

    fun decode(text: String): AppState {
        val o = JSONObject(text)
        val st = o.optJSONObject("settings") ?: JSONObject()
        val subjects = o.optJSONArray("subjects").objs().map {
            Subject(it.getInt("id"), it.getString("name"), it.getString("creature"),
                it.getString("companionName"), it.getLong("color"), it.getLong("light"))
        }.let { saved ->
            DefaultSubjects.map { d ->
                val mine = saved.firstOrNull { it.id == d.id } ?: return@map d
                if (mine.name == OldDefaultNames[d.id]) mine.copy(name = d.name) else mine
            } + saved.filter { s -> DefaultSubjects.none { it.id == s.id } }
        }
        return AppState(
            onboarded = o.optBoolean("onboarded"),
            installDate = o.optString("installDate"),
            settings = Settings(
                childName = st.optString("childName"),
                parentEmails = st.optJSONArray("parentEmails").strings().let { (it + listOf("", "")).take(2) },
                senderEmail = st.optString("senderEmail"),
                sendHour = st.optInt("sendHour", 20), sendMinute = st.optInt("sendMinute", 0),
                screenTargetMin = st.optInt("screenTargetMin", 120),
                pinHash = st.optString("pinHash"), pinSalt = st.optString("pinSalt"),
                weeklyBackup = st.optBoolean("weeklyBackup", true),
                accounts = st.optJSONArray("accounts").objs().map {
                    Account(it.getString("name"), it.getString("email"), it.optBoolean("isChild"), it.getString("pinSalt"), it.getString("pinHash"))
                },
            ),
            subjects = subjects,
            quests = o.optJSONArray("quests").objs().map {
                Quest(it.getString("id"), it.getString("created"), it.getInt("subjectId"), it.getString("title"),
                    it.optString("doneDate").ifEmpty { null }, it.optBoolean("byParent"), it.optBoolean("rewarded"))
            },
            trips = o.optJSONArray("trips").objs().map {
                Trip(it.getString("id"), it.getString("date"), it.getInt("subjectId"), it.getString("topic"),
                    it.getInt("plannedMin"), it.getInt("focusedSec"), it.optString("explanation"),
                    it.getInt("rating"), it.optInt("ore"), it.optBoolean("isRecall"), it.optLong("endedAt"))
            },
            recalls = o.optJSONArray("recalls").objs().map {
                Recall(it.getString("id"), it.getInt("subjectId"), it.getString("topic"), it.getString("due"), it.optBoolean("done"))
            },
            journal = o.optJSONArray("journal").objs().associate {
                it.getString("date") to JournalEntry(it.getString("date"), it.getInt("mood"), it.optString("learned"),
                    it.optString("hardest"), it.optJSONArray("distractions").strings())
            },
            ore = o.optJSONObject("ore").ints(), oreEarned = o.optJSONObject("oreEarned").ints(),
            dailyOre = o.optJSONObject("dailyOre").let { j -> j?.keys()?.asSequence()?.associateWith { j.getInt(it) } ?: emptyMap() },
            xp = o.optInt("xp"),
            crafted = o.optJSONArray("crafted").strings(),
            equipped = o.optJSONObject("equipped").let { j -> j?.keys()?.asSequence()?.associate { it.toInt() to j.getString(it) } ?: emptyMap() },
            boosts = o.optJSONArray("boosts").objs().map {
                Boost(it.getString("id"), it.getString("date"), it.getInt("subjectId"), it.getInt("ore"),
                    it.optString("message"), it.optBoolean("seen"))
            },
            digests = o.optJSONObject("digests").let { j ->
                j?.keys()?.asSequence()?.associateWith { d ->
                    val x = j.getJSONObject(d); DigestStatus(x.getBoolean("ok"), x.getLong("at"), x.optString("error"))
                } ?: emptyMap()
            },
            screenCache = o.optJSONObject("screenCache").let { j ->
                j?.keys()?.asSequence()?.associateWith { d ->
                    val m = j.getJSONObject(d); m.keys().asSequence().associateWith { m.getLong(it) }
                } ?: emptyMap()
            },
            labelCache = o.optJSONObject("labelCache").let { j -> j?.keys()?.asSequence()?.associateWith { j.getString(it) } ?: emptyMap() },
            activeTrip = o.optJSONObject("activeTrip")?.let {
                ActiveTrip(it.getInt("subjectId"), it.getString("topic"), it.getInt("plannedMin"), it.getLong("startedAt"),
                    it.getLong("pausedAt").takeIf { p -> p >= 0 }, it.getLong("pausedTotalMs"), it.optBoolean("autoPaused"))
            },
            lastBackup = o.optString("lastBackup"),
            session = o.optString("session"),
            kidUser = o.optString("kidUser"), familyRev = o.optLong("familyRev"), restoreId = o.optString("restoreId"),
            history = o.optJSONArray("history").objs().map {
                WatchItem(it.getString("date"), it.getString("kind"), it.getString("label"), it.optLong("at"))
            },
        )
    }

    private fun intMap(m: Map<Int, Int>) = JSONObject().apply { m.forEach { (k, v) -> put(k.toString(), v) } }
    private fun JSONObject?.ints(): Map<Int, Int> =
        this?.keys()?.asSequence()?.associate { it.toInt() to getInt(it) } ?: emptyMap()
    private fun JSONArray?.objs(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
}
