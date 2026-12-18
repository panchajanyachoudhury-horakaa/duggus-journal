package app.blockway.journal.email

import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.net.SocketFactory
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class SmtpException(message: String) : Exception(message)

/**
 * A small SMTP client: implicit TLS on port 465, AUTH LOGIN with a Gmail app password.
 * It talks only to the one host it is given (smtp.gmail.com in the app).
 */
class Smtp(
    private val host: String = "smtp.gmail.com",
    private val port: Int = 465,
    private val socketFactory: SocketFactory = SSLSocketFactory.getDefault(),
    private val timeoutMs: Int = 30_000,
) {
    fun send(user: String, password: String, recipients: List<String>, message: String) {
        val raw = socketFactory.createSocket()
        raw.soTimeout = timeoutMs
        raw.connect(InetSocketAddress(host, port), timeoutMs)
        val sock: Socket = if (raw is SSLSocket) raw.also {
            // Check the server certificate really belongs to this host.
            it.sslParameters = it.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            it.startHandshake()
        } else raw
        sock.use { s ->
            val input = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.US_ASCII))
            val out = s.getOutputStream()
            fun reply(): Pair<Int, String> {
                val sb = StringBuilder()
                while (true) {
                    val line = input.readLine() ?: throw SmtpException("Connection closed by mail server")
                    sb.append(line).append('\n')
                    if (line.length < 4 || line[3] != '-') return (line.take(3).toIntOrNull() ?: 0) to sb.toString().trim()
                }
            }
            fun cmd(c: String, vararg ok: Int, hide: Boolean = false): String {
                out.write((c + "\r\n").toByteArray(Charsets.US_ASCII)); out.flush()
                val (code, text) = reply()
                if (code !in ok) throw SmtpException(friendly(code, if (hide) "(hidden)" else c, text))
                return text
            }
            reply().let { (code, text) -> if (code != 220) throw SmtpException("Mail server did not greet: $text") }
            cmd("EHLO blockway", 250)
            val b64 = Base64.getEncoder()
            cmd("AUTH LOGIN", 334)
            cmd(b64.encodeToString(user.toByteArray()), 334, hide = true)
            cmd(b64.encodeToString(password.replace(" ", "").toByteArray()), 235, hide = true)
            cmd("MAIL FROM:<$user>", 250)
            recipients.forEach { cmd("RCPT TO:<$it>", 250, 251) }
            cmd("DATA", 354)
            writeData(out, message)
            val (code, text) = reply()
            if (code != 250) throw SmtpException("Mail server refused the message: $text")
            runCatching { cmd("QUIT", 221) }
        }
    }

    private fun writeData(out: OutputStream, message: String) {
        val sb = StringBuilder()
        message.replace("\r\n", "\n").split('\n').forEach { line ->
            if (line.startsWith(".")) sb.append('.')
            sb.append(line).append("\r\n")
        }
        sb.append(".\r\n")
        out.write(sb.toString().toByteArray(Charsets.UTF_8)); out.flush()
    }

    private fun friendly(code: Int, cmd: String, text: String): String = when {
        code == 535 || code == 534 -> "Gmail did not accept the sign-in. Check the sender address and the 16-letter app password."
        else -> "Mail server said $code to $cmd: ${text.take(200)}"
    }
}

/** Builds a MIME email with a plain-text part, an HTML part and optional attachments. */
object Mime {
    data class Attachment(val name: String, val type: String, val bytes: ByteArray)

    fun build(
        fromName: String, from: String, to: List<String>, subject: String,
        text: String, html: String, attachments: List<Attachment> = emptyList(), now: Date = Date(),
    ): String {
        val mixed = "mix-" + UUID.randomUUID().toString().take(12)
        val alt = "alt-" + UUID.randomUUID().toString().take(12)
        val sb = StringBuilder()
        sb.append("From: ").append(encodeWord(fromName)).append(" <").append(from).append(">\r\n")
        sb.append("To: ").append(to.joinToString(", ")).append("\r\n")
        sb.append("Subject: ").append(encodeWord(subject)).append("\r\n")
        sb.append("Date: ").append(SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(now)).append("\r\n")
        sb.append("Message-ID: <").append(UUID.randomUUID()).append("@blockway.local>\r\n")
        sb.append("MIME-Version: 1.0\r\n")
        sb.append("Content-Type: multipart/mixed; boundary=\"").append(mixed).append("\"\r\n\r\n")
        sb.append("--").append(mixed).append("\r\n")
        sb.append("Content-Type: multipart/alternative; boundary=\"").append(alt).append("\"\r\n\r\n")
        part(sb, alt, "text/plain; charset=UTF-8", text.toByteArray())
        part(sb, alt, "text/html; charset=UTF-8", html.toByteArray())
        sb.append("--").append(alt).append("--\r\n")
        attachments.forEach { a ->
            sb.append("--").append(mixed).append("\r\n")
            sb.append("Content-Type: ").append(a.type).append("; name=\"").append(a.name).append("\"\r\n")
            sb.append("Content-Disposition: attachment; filename=\"").append(a.name).append("\"\r\n")
            sb.append("Content-Transfer-Encoding: base64\r\n\r\n")
            sb.append(wrap(Base64.getEncoder().encodeToString(a.bytes))).append("\r\n")
        }
        sb.append("--").append(mixed).append("--\r\n")
        return sb.toString()
    }

    private fun part(sb: StringBuilder, boundary: String, type: String, bytes: ByteArray) {
        sb.append("--").append(boundary).append("\r\n")
        sb.append("Content-Type: ").append(type).append("\r\n")
        sb.append("Content-Transfer-Encoding: base64\r\n\r\n")
        sb.append(wrap(Base64.getEncoder().encodeToString(bytes))).append("\r\n")
    }

    private fun wrap(s: String) = s.chunked(76).joinToString("\r\n")

    fun encodeWord(s: String): String =
        if (s.all { it.code in 32..126 }) s else "=?UTF-8?B?" + Base64.getEncoder().encodeToString(s.toByteArray()) + "?="
}
