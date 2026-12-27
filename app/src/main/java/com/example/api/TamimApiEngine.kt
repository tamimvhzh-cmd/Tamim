package com.example.api

import android.net.Uri
import android.util.Base64
import com.example.data.DEFAULT_BRANDED_PAGE_URL
import com.example.data.FileCategory
import com.example.data.classifyFile
import com.example.data.sanitizeFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.TimeUnit

const val API_CONVERTER_PAGE_URL = "$DEFAULT_BRANDED_PAGE_URL/api.html"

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
    AUTO_DL("Auto DL"),
    HTML("HTML"),
    JAVASCRIPT("JS"),
    KOTLIN("Kotlin"),
    CURL("cURL")
}

object TamimApiEngine {

    private val counterClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val ipv4Regex = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""")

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

    fun generateApiSlug(seed: String, token: String): String {
        val cleaned = seed.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(24)
            .ifBlank { "file" }
        val cleanToken = token.lowercase(Locale.US).replace(Regex("[^a-z0-9]"), "").take(8)
        return "tamim-$cleaned-$cleanToken"
    }

    fun sanitizeWorkspace(raw: String): String {
        return raw.trim().lowercase(Locale.US)
            .replace(Regex("[^a-z0-9_-]"), "")
            .take(64)
    }

    fun buildPayloadToken(
        title: String,
        fileName: String,
        categoryLabel: String,
        mimeType: String,
        sizeBytes: Long,
        targetUrl: String,
        expiresAt: Long,
        isExternalConverted: Boolean = false,
        apiSlug: String? = null,
        counterWorkspace: String? = null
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
            val ws = counterWorkspace?.let(::sanitizeWorkspace).orEmpty()
            val slug = apiSlug?.trim().orEmpty()
            if (ws.isNotBlank() && slug.isNotBlank()) {
                put("ws", ws)
                put("k", slug.take(64))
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

    fun buildAutoDownloadUrl(payloadToken: String): String {
        return "${DEFAULT_BRANDED_PAGE_URL.trimEnd('/')}/?dl=1#f=$payloadToken"
    }

    fun buildAutoDownloadUrlFromBranded(brandedUrl: String): String {
        if (brandedUrl.contains("?dl=1")) return brandedUrl
        val hashIndex = brandedUrl.indexOf("#f=")
        return if (hashIndex >= 0) {
            val base = brandedUrl.substring(0, hashIndex).trimEnd('/')
            val hash = brandedUrl.substring(hashIndex)
            "$base/?dl=1$hash"
        } else {
            brandedUrl
        }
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
        autoDownloadUrl: String,
        fileName: String,
        title: String
    ): String {
        val safeFile = fileName.ifBlank { "file" }.replace("\"", "")
        val safeTitle = title.ifBlank { safeFile }.replace("\"", "")
        return when (format) {
            SnippetFormat.DIRECT_URL -> directUrl
            SnippetFormat.AUTO_DL -> autoDownloadUrl
            SnippetFormat.HTML ->
                """<a href="$autoDownloadUrl" download="$safeFile" rel="noopener noreferrer">$safeTitle ডাউনলোড</a>"""
            SnippetFormat.JAVASCRIPT ->
                """// Direct file download (Tamim Downloader API)
const url = "$directUrl";
fetch(url)
  .then((res) => res.blob())
  .then((blob) => {
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob);
    a.download = "$safeFile";
    a.click();
  });"""
            SnippetFormat.KOTLIN ->
                """// Android Kotlin + OkHttp Direct Download
val url = "$directUrl"
val request = okhttp3.Request.Builder().url(url).build()
client.newCall(request).execute().use { response ->
    if (response.isSuccessful) {
        val bytes = response.body?.bytes()
        // Save bytes as "$safeFile"
    }
}"""
            SnippetFormat.CURL ->
                """curl -L -o "$safeFile" "$directUrl""""
        }
    }

    /**
     * Optional real CounterAPI v2 read (only called when user provides their workspace name).
     * Never returns mocked/fake numbers.
     */
    suspend fun fetchGlobalCount(
        workspace: String,
        slug: String,
        token: String = ""
    ): Result<Int> = withContext(Dispatchers.IO) {
        val ws = sanitizeWorkspace(workspace)
        val cleanSlug = sanitizeWorkspace(slug)
        if (ws.isBlank() || cleanSlug.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("CounterAPI v2 workspace ফাঁকা।"))
        }
        val url = "https://api.counterapi.dev/v2/$ws/$cleanSlug"
        executeCounterRequest(url, token)
    }

    /**
     * Optional real CounterAPI v2 increment endpoint.
     */
    suspend fun incrementGlobalCount(
        workspace: String,
        slug: String,
        token: String = ""
    ): Result<Int> = withContext(Dispatchers.IO) {
        val ws = sanitizeWorkspace(workspace)
        val cleanSlug = sanitizeWorkspace(slug)
        if (ws.isBlank() || cleanSlug.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("CounterAPI v2 workspace ফাঁকা।"))
        }
        val url = "https://api.counterapi.dev/v2/$ws/$cleanSlug/up"
        executeCounterRequest(url, token)
    }

    private fun executeCounterRequest(url: String, token: String): Result<Int> {
        return runCatching {
            val builder = Request.Builder()
                .url(url)
                .header("User-Agent", "TamimDownloader/2.0 Android")
                .get()
            val cleanToken = token.trim()
            if (cleanToken.isNotEmpty()) {
                builder.header("Authorization", "Bearer $cleanToken")
            }
            counterClient.newCall(builder.build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw IllegalStateException("CounterAPI HTTP ${response.code}")
                }
                val json = JSONObject(raw)
                val data = json.optJSONObject("data")
                when {
                    data != null && data.has("up_count") -> data.optInt("up_count", 0)
                    data != null && data.has("value") -> data.optInt("value", 0)
                    data != null && data.has("count") -> data.optInt("count", 0)
                    json.has("count") -> json.optInt("count", 0)
                    else -> throw IllegalStateException("কাউন্টার ডেটা পাওয়া যায়নি")
                }
            }
        }
    }
}
