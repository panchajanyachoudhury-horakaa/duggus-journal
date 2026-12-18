package app.blockway.journal

import app.blockway.journal.data.*
import app.blockway.journal.family.*
import java.net.ServerSocket
import java.util.Base64
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FamilyTest {
    private val fast = 1_000 // few rounds so tests are quick; the apps use Vault.ITERATIONS

    @Test fun sealedSettingsOpenOnlyWithTheRightLogin() {
        val key = Vault.derive("Reeyansh", "otter-maple-comet-sled-47", iterations = fast)
        val f = FamilySettings(rev = 5, username = "reeyansh", senderEmail = "journal@example.com", appPassword = "abcdefghijklmnop")
        val sealed = Vault.seal(key, f.encode())
        assertFalse("the secret must not appear in the public file", sealed.contains("abcdefghijklmnop"))
        assertFalse(sealed.contains("journal@example.com"))
        val (_, text) = Vault.openWith("reeyansh ", "otter-maple-comet-sled-47", sealed) // username ignores case and spaces
        assertEquals(f, FamilySettings.decode(text))
        assertThrows(Vault.WrongPassword::class.java) { Vault.openWith("reeyansh", "otter-maple-comet-sled-48", sealed) }
        assertThrows(Vault.WrongPassword::class.java) { Vault.openWith("someone", "otter-maple-comet-sled-47", sealed) }
    }

    @Test fun tamperedFileIsRefused() {
        val key = Vault.derive("r", "password-123", iterations = fast)
        val o = JSONObject(Vault.seal(key, "hello"))
        val data = Base64.getDecoder().decode(o.getString("data")).also { it[0] = (it[0] + 1).toByte() }
        o.put("data", Base64.getEncoder().encodeToString(data))
        assertThrows(Vault.WrongPassword::class.java) { Vault.open(key, o.toString()) }
    }

    @Test fun keptKeyStillOpensLaterSendsButNotAfterAPasswordChange() {
        val key = Vault.derive("r", "first-password", iterations = fast)
        val again = Vault.seal(key, "second send")
        assertTrue(Vault.matches(Vault.Key.decode(key.encode()), again))
        assertEquals("second send", Vault.open(Vault.Key.decode(key.encode()), again))
        val newKey = Vault.derive("r", "second-password", iterations = fast)
        assertFalse(Vault.matches(key, Vault.seal(newKey, "x")))
    }

    @Test fun settingsMergeIntoHisJournal() {
        val today = "2026-12-18"
        val s0 = AppState(onboarded = true, kidUser = "reeyansh",
            quests = listOf(
                Quest("own", today, 0, "His own homework"),
                Quest("old", today, 1, "Parent quest already done", doneDate = today, byParent = true),
                Quest("gone", today, 1, "Parent quest removed", byParent = true),
                Quest("keep", today, 2, "Old title", byParent = true)),
            boosts = listOf(Boost("b1", today, 0, 2, "seen one", seen = true)))
        val f = FamilySettings(rev = 9, childName = "Reeyansh", parentEmails = listOf("a@example.com", ""), senderEmail = "Journal@Example.com",
            sendHour = 19, sendMinute = 30, screenTargetMin = 90, subjectNames = mapOf(3 to "Sanskrit"),
            quests = listOf(ParentQuest("keep", today, 2, "New title"), ParentQuest("new", today, 0, "Fractions sheet")),
            boosts = listOf(Boost("b1", today, 0, 2, "seen one"), Boost("b2", today, 1, 5, "Great week!")))
        assertEquals(listOf("1 new homework quest", "1 boost to collect"), FamilySettings.whatsNew(s0, f))
        val s = FamilySettings.apply(s0, f)
        assertEquals("Reeyansh", s.settings.childName)
        assertEquals("journal@example.com", s.settings.senderEmail)
        assertEquals(19, s.settings.sendHour); assertEquals(30, s.settings.sendMinute); assertEquals(90, s.settings.screenTargetMin)
        assertEquals("Sanskrit", s.subject(3).name)
        assertEquals(listOf("own", "old", "keep", "new"), s.quests.map { it.id })
        assertEquals("New title", s.quests.first { it.id == "keep" }.title)
        assertTrue(s.quests.first { it.id == "new" }.byParent)
        assertTrue("an already collected boost stays collected", s.boosts.first { it.id == "b1" }.seen)
        assertFalse(s.boosts.first { it.id == "b2" }.seen)
        assertEquals(9, s.familyRev)
        // Sending the same file again changes nothing.
        assertEquals(s, FamilySettings.apply(s, f))
    }

    @Test fun restorePutsProgressBackOnceAndKeepsHisLogin() {
        val backup = AppState(onboarded = true, xp = 500, ore = mapOf(0 to 9), installDate = "2026-11-01")
        val now = AppState(onboarded = true, kidUser = "reeyansh", xp = 5, installDate = "2026-12-18")
        val f = FamilySettings(rev = 3, restoreId = "r1", restoreState = Json.encode(backup))
        val s = FamilySettings.apply(now, f)
        assertEquals(500, s.xp); assertEquals("reeyansh", s.kidUser); assertEquals("r1", s.restoreId)
        val later = FamilySettings.apply(s.copy(xp = 520), f.copy(rev = 4))
        assertEquals("the same restore is not applied twice", 520, later.xp)
    }

    @Test fun progressRoundTrips() {
        val p = Progress(123, "1.5", 9, true, false, true, AppState(xp = 42, kidUser = "r"))
        assertEquals(p, Progress.decode(p.encode()))
        assertEquals(FamilySettings(rev = 1, quests = listOf(ParentQuest("a", "d", 1, "t"))),
            FamilySettings.decode(FamilySettings(rev = 1, quests = listOf(ParentQuest("a", "d", 1, "t"))).encode()))
    }

    /** A tiny stand-in for GitHub's contents API: one request per connection. */
    private class FakeGitHub : AutoCloseable {
        val files = HashMap<String, Pair<String, String>>() // path -> (content, sha)
        val seen = ArrayList<String>()
        private val server = ServerSocket(0)
        val url get() = "http://127.0.0.1:${server.localPort}"
        private val thread = Thread {
            while (!server.isClosed) {
                val sock = runCatching { server.accept() }.getOrNull() ?: break
                sock.use { c ->
                    val input = c.getInputStream().bufferedReader()
                    val (method, target) = input.readLine().split(" ").let { it[0] to it[1] }
                    val headers = HashMap<String, String>()
                    while (true) { val l = input.readLine(); if (l.isNullOrEmpty()) break; l.split(": ", limit = 2).let { headers[it[0].lowercase()] = it[1] } }
                    val body = CharArray(headers["content-length"]?.toInt() ?: 0).also { var n = 0; while (n < it.size) n += input.read(it, n, it.size - n) }.concatToString()
                    val path = target.substringBefore("?")
                    val file = path.removePrefix("/repos/o/r/contents/")
                    seen += "$method $path ${headers["authorization"] ?: "-"}"
                    val (code, reply) = when {
                        path == "/repos/o/r" -> 200 to """{"permissions":{"push":true}}"""
                        method == "GET" && files[file] == null -> 404 to "{}"
                        method == "GET" && headers["accept"]!!.contains("raw") -> 200 to files[file]!!.first
                        method == "GET" -> 200 to """{"sha":"${files[file]!!.second}"}"""
                        else -> {
                            val o = JSONObject(body)
                            if (files[file] != null && o.optString("sha") != files[file]!!.second) 409 to "{}"
                            else if (o.getString("branch") != "main") 422 to "{}"
                            else { files[file] = String(Base64.getDecoder().decode(o.getString("content"))) to "sha${seen.size}"; 201 to "{}" }
                        }
                    }
                    val bytes = reply.toByteArray()
                    c.getOutputStream().apply {
                        write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush()
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        override fun close() = server.close()
    }

    @Test fun gitHubReadsAndWritesFilesOnMain() = FakeGitHub().use { fake ->
        val gh = GitHub("o/r", api = fake.url, raw = "http://127.0.0.1:1")
        assertNull(gh.read("family/settings.json", "tok"))
        gh.write("family/settings.json", "first", "tok", "m")
        gh.write("family/settings.json", "second", "tok", "m")
        assertEquals("second", gh.read("family/settings.json", "tok"))
        assertNull(gh.checkToken("tok"))
        assertTrue(fake.seen.toString(), fake.seen.all { it.endsWith("Bearer tok") })
        assertEquals("both writes went through, the second with the current sha", 2, fake.seen.count { it.startsWith("PUT") })
    }

    @Test fun olderJournalsGetAllEightSubjects() {
        val old = AppState(subjects = listOf(
            Subject(0, "Maths", "fox", "Frost fox", 1, 2), Subject(1, "Science", "toad", "Moss toad", 1, 2),
            Subject(2, "Eng", "cub", "Ember cub", 1, 2), Subject(3, "Hindi", "owl", "Gem owl", 1, 2), Subject(4, "Social St.", "turtle", "Sand turtle", 1, 2)),
            oreEarned = mapOf(0 to 12))
        val s = Json.decode(Json.encode(old))
        assertEquals(listOf("Hindi", "Sanskrit", "Math", "General Science", "Eng", "English Lang", "Social Studies", "Computer"), s.subjects.map { it.name })
        assertEquals("progress stays with the same subject", 12, s.oreEarned[s.subjects.first { it.name == "Math" }.id])
        assertEquals(8, DefaultSubjects.map { it.id }.toSet().size)
        assertTrue(DefaultSubjects.all { app.blockway.journal.ui.Sprites.creatures.containsKey(it.creature) })
    }

    @Test fun suggestedPasswordsAreLongAndVaried() {
        val a = app.blockway.journal.master.MasterStore.suggestPassword()
        assertTrue(a, Regex("[a-z]+-[a-z]+-[a-z]+-[a-z]+-\\d\\d").matches(a))
        assertEquals(20, (1..20).map { app.blockway.journal.master.MasterStore.suggestPassword() }.toSet().size)
    }
}
