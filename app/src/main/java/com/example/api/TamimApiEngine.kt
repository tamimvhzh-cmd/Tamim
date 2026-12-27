package com.example.api

import android.net.Uri
import android.util.Base64
import com.example.data.DEFAULT_BRANDED_PAGE_URL
import com.example.data.FileCategory
import com.example.data.classifyFile
import com.example.data.sanitizeFileName
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale

const val API_GATEWAY_URL = "$DEFAULT_BRANDED_PAGE_URL/api.html"

private const val ADMIN_PASSWORD_SALT = "tamim_dl_v1:"
private const val ADMIN_PASSWORD_SHA256 = "0e701600ccbc19e8b4db4f4d5157010afccd6aa935070c37596b5e5e2faab26a"

data class ValidatedDirectUrl(
    val url: String,
    val host: String,
    val suggestedFileName: String,
    val suggestedTitle: String,
    val category: FileCategory,
    val mimeType: String
)

enum class SnippetFormat(val label: String) {
    DIRECT_URL("Direct URL"),
    DOWNLOAD_PAGE("Download Page"),
    HTML("HTML Button")
}

object TamimApiEngine {

    private val random = SecureRandom()
    private val keyChars = "abcdefghjkmnpqrstuvwxyz23456789"
    private val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

    fun verifyAdminPassword(input: String): Boolean {
        val candidate = (ADMIN_PASSWORD_SALT + input.trim()).toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(candidate)
        val hex = digest.joinToString("") { "%02x".format(it) }
        return MessageDigest.isEqual(
            hex.toByteArray(Charsets.UTF_8),
            ADMIN_PASSWORD_SHA256.toByteArray(Charsets.UTF_8)
        )
    }

    fun generateApiKey(): String {
        val suffix = buildString(8) {
            repeat(8) { append(keyChars[random.nextInt(keyChars.length)]) }
        }
        return "tm_$suffix"
    }

    fun buildApiEndpointUrl(apiKey: String): String {
        val enc = URLEncoder.encode(apiKey.trim(), "UTF-8")
        return "$API_GATEWAY_URL?k=$enc"
    }

    fun buildApiDownloadUrl(apiKey: String, directFileUrl: String, title: String? = null): String {
        val encKey = URLEncoder.encode(apiKey.trim(), "UTF-8")
        val encUrl = URLEncoder.encode(directFileUrl.trim(), "UTF-8")
        val namePart = title?.trim()?.takeIf { it.isNotEmpty() }?.let {
            "&name=${URLEncoder.encode(it, "UTF-8")}"
        }.orEmpty()
        return "$API_GATEWAY_URL?k=$encKey&url=$encUrl$namePart"
    }

    fun validateDirectHttpsUrl(rawInput: String): Result<ValidatedDirectUrl> {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("একটি HTTPS ডাউনলোড লিংক দিন।"))
        }
        val lower = trimmed.lowercase(Locale.US)
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("file:") ||
            lower.startsWith("content:") || lower.startsWith("ftp:")
        ) {
            return Result.failure(IllegalArgumentException("অনিরাপদ লিংক সমর্থিত নয়। শুধুমাত্র https:// লিংক দিন।"))
        }
        if (!lower.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("নিরাপত্তার জন্য শুধুমাত্র https:// দিয়ে শুরু হওয়া লিংক দিন।"))
        }

        val parsed = runCatching { URI(trimmed) }.getOrNull()
            ?: return Result.failure(IllegalArgumentException("লিংকটি সঠিক নয়। সম্পূর্ণ https:// URL দিন।"))

        val scheme = parsed.scheme?.lowercase(Locale.US).orEmpty()
        if (scheme != "https") {
            return Result.failure(IllegalArgumentException("শুধুমাত্র https:// লিংক অনুমোদিত।"))
        }
        val host = parsed.host?.lowercase(Locale.US).orEmpty()
        if (host.isBlank() || !host.contains('.')) {
            return Result.failure(IllegalArgumentException("একটি বৈধ পাবলিক ডোমেইন লিংক দিন।"))
        }
        if (!parsed.userInfo.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("ইউজারনেম বা পাসওয়ার্ডযুক্ত লিংক সমর্থিত নয়।"))
        }
        if (isBlockedHost(host)) {
            return Result.failure(IllegalArgumentException("লোকাল বা প্রাইভেট নেটওয়ার্ক লিংক অনুমোদিত নয়।"))
        }

        val rawPath = parsed.rawPath.orEmpty()
        val lastSegment = rawPath.substringAfterLast('/', "").let { seg ->
            runCatching { URLDecoder.decode(seg, "UTF-8") }.getOrDefault(seg)
        }.trim()

        val safeName = if (lastSegment.isNotBlank() && lastSegment != "/") {
            sanitizeFileName(lastSegment)
        } else {
            sanitizeFileName(host.substringBefore('.').ifBlank { "download_file" })
        }

        val mimeType = guessMimeFromFileName(safeName)
        val category = classifyFile(safeName, mimeType)
        val cleanTitle = safeName.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim()
            .ifBlank { safeName }

        return Result.success(
            ValidatedDirectUrl(
                url = trimmed,
                host = host,
                suggestedFileName = safeName,
                suggestedTitle = cleanTitle,
                category = category,
                mimeType = mimeType
            )
        )
    }

    private fun isBlockedHost(host: String): Boolean {
        val h = host.trim().lowercase(Locale.US)
        if (h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".internal")) {
            return true
        }
        if (h.startsWith("[") && h.endsWith("]")) {
            val inner = h.removePrefix("[").removeSuffix("]")
            if (inner == "::1" || inner.startsWith("fe80:") || inner.startsWith("fc") || inner.startsWith("fd")) {
                return true
            }
        }
        val ipMatch = ipv4Regex.matchEntire(h)
        if (ipMatch != null) {
            val octets = ipMatch.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size == 4 && octets.all { it in 0..255 }) {
                val a = octets[0]
                val b = octets[1]
                if (a == 0 || a == 10 || a == 127) return true
                if (a == 169 && b == 254) return true
                if (a == 192 && b == 168) return true
                if (a == 172 && b in 16..31) return true
                if (a == 100 && b in 64..127) return true
            }
        }
        return false
    }

    private fun guessMimeFromFileName(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "apk", "xapk", "apks" -> "application/vnd.android.package-archive"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "rar" -> "application/x-rar-compressed"
            "7z" -> "application/x-7z-compressed"
            "txt" -> "text/plain"
            "json" -> "application/json"
            "csv" -> "text/csv"
            else -> "application/octet-stream"
        }
    }

    fun buildPayloadToken(
        title: String,
        fileName: String,
        categoryLabel: String,
        mimeType: String,
        sizeBytes: Long,
        targetUrl: String,
        expiresAt: Long,
        isExternalConverted: Boolean = false
    ): String {
        val compact = JSONObject().apply {
            put("t", title.take(140))
            put("f", fileName.take(160))
            put("c", categoryLabel.take(30))
            put("m", mimeType.take(100))
            put("s", sizeBytes.coerceAtLeast(0L))
            put("u", targetUrl)
            put("e", expiresAt.coerceAtLeast(0L))
            if (isExternalConverted) {
                put("src", "conv")
            }
        }
        return Base64.encodeToString(
            compact.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    fun buildBrandedPageUrl(payloadToken: String): String {
        return "${DEFAULT_BRANDED_PAGE_URL.trimEnd('/')}/#f=$payloadToken"
    }

    fun extractDirectUrlFromBranded(brandedUrl: String): String? {
        val marker = "#f="
        val idx = brandedUrl.indexOf(marker)
        if (idx < 0) return null
        val raw = brandedUrl.substring(idx + marker.length).substringBefore('&').trim()
        if (raw.isEmpty()) return null
        return runCatching {
            val decoded = Base64.decode(raw, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val json = JSONObject(String(decoded, Charsets.UTF_8))
            json.optString("u").takeIf { it.startsWith("https://") }
        }.getOrNull()
    }

    fun extractHost(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return runCatching { Uri.parse(url).host?.lowercase(Locale.US) }.getOrNull()
    }

    fun buildCodeSnippet(
        format: SnippetFormat,
        directUrl: String,
        downloadPageUrl: String,
        fileName: String,
        title: String
    ): String {
        val safeFile = fileName.ifBlank { "file" }.replace("\"", "")
        val safeTitle = title.ifBlank { safeFile }.replace("\"", "")
        return when (format) {
            SnippetFormat.DIRECT_URL -> directUrl
            SnippetFormat.DOWNLOAD_PAGE -> downloadPageUrl
            SnippetFormat.HTML ->
                """<a href="$downloadPageUrl" rel="noopener noreferrer">$safeTitle ডাউনলোড</a>"""
        }
    }
}
