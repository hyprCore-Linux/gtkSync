package net.hyprcore.gtksync

import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

class SyncException(val code: Int, message: String) : IOException(message)

/** The server's certificate is not the one the user trusted, or none is trusted yet. */
class UntrustedCertificateException(
    val address: String,
    val fingerprint: String,
) : CertificateException("untrusted certificate")

/** The untrusted certificate behind a failed request, if that is why it failed. */
fun Throwable.untrustedCertificate(): UntrustedCertificateException? =
    generateSequence(this) { it.cause }
        .take(10)
        .filterIsInstance<UntrustedCertificateException>()
        .firstOrNull()

/**
 * Talks to a gtk-sync server: GET /v1/index lists files, GET /v1/blob downloads one.
 *
 * Servers use a self-signed certificate, so there is no authority to check it against. The
 * connection is accepted only if the certificate's SHA-256 fingerprint is [trustedFingerprint].
 * Anything else fails during the TLS handshake, before the password is sent.
 */
class SyncClient(
    host: String,
    port: Int,
    user: String,
    pass: String,
    private val trustedFingerprint: String?,
) {
    private val host = cleanHost(host)
    private val address = address(host, port)

    private val auth = "Basic " + Base64.encodeToString(
        "$user:$pass".toByteArray(Charsets.UTF_8),
        Base64.NO_WRAP,
    )

    fun healthName(): String {
        val body = get("/v1/health")
        return JSONObject(body).optString("name").ifBlank { host }
    }

    fun listFiles(): List<RemoteFile> {
        val files = JSONObject(get("/v1/index")).optJSONArray("files") ?: return emptyList()
        val out = ArrayList<RemoteFile>(files.length())
        for (i in 0 until files.length()) {
            val item = files.getJSONObject(i)
            val path = item.optString("path")
            if (!isSafePath(path)) continue
            out.add(RemoteFile(path, item.optLong("ts"), item.optLong("size")))
        }
        out.sortBy { it.path.lowercase() }
        return out
    }

    fun download(file: RemoteFile, output: OutputStream) {
        val path = URLEncoder.encode(file.path, "UTF-8")
        val conn = open("/v1/blob?path=$path&ts=${file.ts}")
        try {
            throwIfBad(conn)
            conn.inputStream.use { it.copyTo(output) }
        } finally {
            conn.disconnect()
        }
    }

    private fun get(path: String): String {
        val conn = open(path)
        try {
            throwIfBad(conn)
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun throwIfBad(conn: HttpURLConnection) {
        val code = conn.responseCode
        if (code == 401) throw SyncException(401, "unauthorized")
        if (code !in 200..299) throw SyncException(code, "http $code")
    }

    private fun open(path: String): HttpsURLConnection {
        val conn = URL("https://$address$path").openConnection() as HttpsURLConnection
        conn.sslSocketFactory = socketFactory
        // The exact certificate is already checked, so the name on it doesn't matter.
        conn.hostnameVerifier = HostnameVerifier { _, _ -> true }
        conn.instanceFollowRedirects = false
        conn.connectTimeout = 15_000
        conn.readTimeout = 600_000
        conn.setRequestProperty("Authorization", auth)
        return conn
    }

    private val socketFactory by lazy {
        val trust = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) =
                throw CertificateException("not a server")

            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                val seen = fingerprint(chain.first())
                if (seen != trustedFingerprint) throw UntrustedCertificateException(address, seen)
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(trust), SecureRandom())
        }.socketFactory
    }

    companion object {
        /** Identifies a server when remembering its certificate. */
        fun address(host: String, port: Int): String = "${cleanHost(host)}:$port"

        private fun cleanHost(host: String): String = host.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .trimEnd('/')
            .lowercase()

        /** Same format as the "Cert fingerprint" line printed by the gtk-sync installer. */
        private fun fingerprint(cert: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded)
                .joinToString("") { "%02x".format(it) }

        fun isSafePath(path: String): Boolean {
            if (path.isBlank() || path.startsWith("/") || path.startsWith("\\")) return false
            return path.split('/').none { it == ".." || it == "." || it.isBlank() }
        }
    }
}
