package app.blockway.journal

import app.blockway.journal.email.Mime
import app.blockway.journal.email.Smtp
import app.blockway.journal.email.SmtpException
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.util.Base64
import javax.net.SocketFactory
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

/** Runs the real SMTP client against a small fake mail server on this machine. */
class EmailTest {
    private class FakeServer(val acceptPassword: String) {
        val server = ServerSocket(0)
        val log = StringBuilder()
        var data = ""
        val rcpt = mutableListOf<String>()
        val t = thread {
            server.accept().use { s ->
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                val w = s.getOutputStream()
                fun say(x: String) { w.write((x + "\r\n").toByteArray()); w.flush() }
                say("220 fake ready")
                var stage = ""
                while (true) {
                    val line = r.readLine() ?: break
                    log.appendLine(line)
                    when {
                        stage == "user" -> { stage = "pass"; say("334 UGFzc3dvcmQ6") }
                        stage == "pass" -> {
                            stage = ""
                            if (String(Base64.getDecoder().decode(line)) == acceptPassword) say("235 ok") else say("535 bad credentials")
                        }
                        line.startsWith("EHLO") -> { say("250-fake"); say("250 AUTH LOGIN") }
                        line == "AUTH LOGIN" -> { stage = "user"; say("334 VXNlcm5hbWU6") }
                        line.startsWith("MAIL FROM") -> say("250 ok")
                        line.startsWith("RCPT TO") -> { rcpt += line.substringAfter("<").substringBefore(">"); say("250 ok") }
                        line == "DATA" -> {
                            say("354 go")
                            val sb = StringBuilder()
                            while (true) { val l = r.readLine(); if (l == ".") break; sb.appendLine(l) }
                            data = sb.toString(); say("250 queued")
                        }
                        line == "QUIT" -> { say("221 bye"); break }
                    }
                }
            }
        }
    }

    @Test fun sendsToBothParentsWithAppPassword() {
        val fake = FakeServer("abcdefghijklmnop")
        val msg = Mime.build("Duggu's Journal", "kid.blockway@gmail.com", listOf("dad@example.com", "mum@example.com"),
            "Aarav's log", "plain text", "<b>html</b> ✓",
            listOf(Mime.Attachment("backup.json", "application/json", "{\"v\":1}".toByteArray())))
        Smtp("127.0.0.1", fake.server.localPort, SocketFactory.getDefault())
            .send("kid.blockway@gmail.com", "abcd efgh ijkl mnop", listOf("dad@example.com", "mum@example.com"), msg)
        fake.t.join(5000)
        assertEquals(listOf("dad@example.com", "mum@example.com"), fake.rcpt)
        assertTrue(fake.data.contains("Subject: Aarav's log"))
        assertTrue(fake.data.contains("multipart/mixed"))
        assertTrue(fake.data.contains("filename=\"backup.json\""))
        val htmlPart = Regex("text/html; charset=UTF-8\\s+Content-Transfer-Encoding: base64\\s+([A-Za-z0-9+/=\\s]+?)\\s+--").find(fake.data)!!.groupValues[1]
        assertEquals("<b>html</b> ✓", String(Base64.getMimeDecoder().decode(htmlPart.trim())))
    }

    @Test fun wrongPasswordGivesAPlainExplanation() {
        val fake = FakeServer("right")
        val e = assertThrows(SmtpException::class.java) {
            Smtp("127.0.0.1", fake.server.localPort, SocketFactory.getDefault()).send("a@gmail.com", "wrong", listOf("b@x.com"), "x")
        }
        assertTrue(e.message!!.contains("app password"))
    }
}
