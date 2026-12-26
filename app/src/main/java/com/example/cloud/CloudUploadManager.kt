package com.example.cloud

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.ExpiryPreset
import com.example.data.FileCategory
import com.example.data.normalizeCloudflareUrl
import com.example.data.sanitizeFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

data class CloudUploadResult(
    val downloadUrl: String,
    val providerName: String,
    val uploadedBytes: Long,
    val effectiveExpiryMillis: Long?
)

data class CloudUploadProgress(
    val fileName: String,
    val providerLabel: String,
    val bytesUploaded: Long,
    val totalBytes: Long,
    val itemIndex: Int,
    val totalItems: Int
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesUploaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

private class ProgressFileRequestBody(
    private val file: File,
    private val contentType: MediaType?,
    private val onProgress: (written: Long, total: Long) -> Unit
) : RequestBody() {
    override fun contentType(): MediaType? = contentType
    override fun contentLength(): Long = file.length()

    override fun writeTo(sink: BufferedSink) {
        val total = file.length()
        val buffer = ByteArray(32 * 1024)
        var uploaded = 0L
        FileInputStream(file).use { input ->
            var read: Int
            var lastEmitTime = 0L
            while (input.read(buffer).also { read = it } != -1) {
                uploaded += read
                sink.write(buffer, 0, read)
                val now = System.currentTimeMillis()
                if (now - lastEmitTime >= 120L || uploaded >= total) {
                    lastEmitTime = now
                    onProgress(uploaded, total)
                }
            }
        }
    }
}

class CloudUploadManager(private val context: Context) {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(180, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun upload(
        localFilePath: String?,
        sourceUri: Uri?,
        fileName: String,
        displayTitle: String? = null,
        mimeType: String,
        category: FileCategory,
        expiryPreset: ExpiryPreset,
        maxDownloads: Int? = null,
        cloudflareWorkerUrl: String = "",
        cloudflareUploadSecret: String = "",
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): Result<CloudUploadResult> = withContext(Dispatchers.IO) {
        val safeName = sanitizeFileName(fileName)
        var tempFile: File? = null
        try {
            val fileToUpload: File = when {
                !localFilePath.isNullOrBlank() && File(localFilePath).let { it.exists() && it.canRead() } -> {
                    File(localFilePath)
                }
                sourceUri != null -> {
                    val temp = File(context.cacheDir, "upload_${System.currentTimeMillis()}_$safeName")
                    context.contentResolver.openInputStream(sourceUri)?.use { input ->
                        temp.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                    } ?: return@withContext Result.failure(IllegalStateException("ফাইলটি পড়া যাচ্ছে না।"))
                    tempFile = temp
                    temp
                }
                else -> return@withContext Result.failure(IllegalStateException("কোনো ফাইল পাওয়া যায়নি।"))
            }

            if (fileToUpload.length() <= 0L) {
                return@withContext Result.failure(IllegalStateException("ফাইলটি খালি (0 বাইট)।"))
            }

            val mediaType = mimeType.ifBlank { "application/octet-stream" }.toMediaTypeOrNull()
            val fileSize = fileToUpload.length()

            // When user configured a custom branded URL:
            //   - GitHub Pages / static hosts (*.github.io etc.): zero backend, wrap link in #f=...
            //   - Cloudflare Worker: auto-detect R2 direct storage vs Zero-Card /api/register
            val normalizedCfUrl = normalizeCloudflareUrl(cloudflareWorkerUrl)
            if (normalizedCfUrl.isNotEmpty()) {
                val title = displayTitle?.takeIf { it.isNotBlank() } ?: safeName

                if (isStaticBrandedPageUrl(normalizedCfUrl)) {
                    val hostUpload = uploadToDirectHostPool(
                        file = fileToUpload,
                        safeName = safeName,
                        mediaType = mediaType,
                        fileSize = fileSize,
                        category = category,
                        expiryPreset = expiryPreset,
                        itemIndex = itemIndex,
                        totalItems = totalItems,
                        onProgress = onProgress
                    )
                    if (hostUpload.isFailure) {
                        return@withContext Result.failure(
                            hostUpload.exceptionOrNull()
                                ?: IllegalStateException("ফাইল আপলোড সম্পন্ন হয়নি।")
                        )
                    }
                    val hosted = hostUpload.getOrThrow()
                    val branded = buildStaticBrandedLink(
                        pageBaseUrl = normalizedCfUrl,
                        targetUrl = hosted.downloadUrl,
                        safeName = safeName,
                        title = title,
                        categoryLabel = category.label,
                        mimeType = mimeType.ifBlank { "application/octet-stream" },
                        totalBytes = hosted.uploadedBytes,
                        effectiveExpiryMillis = hosted.effectiveExpiryMillis
                    )
                    return@withContext Result.success(branded)
                }

                val cfSecret = cloudflareUploadSecret.trim()
                val healthMode = runCatching { fetchCloudflareMode(normalizedCfUrl, cfSecret) }
                if (healthMode.isFailure) {
                    return@withContext Result.failure(
                        healthMode.exceptionOrNull()
                            ?: IllegalStateException("Cloudflare সার্ভারের সাথে সংযোগ করা যায়নি।")
                    )
                }
                val storageMode = healthMode.getOrThrow()
                if (storageMode == "r2") {
                    val cfResult = runCatching {
                        uploadToCloudflare(
                            workerBaseUrl = normalizedCfUrl,
                            secret = cfSecret,
                            file = fileToUpload,
                            safeName = safeName,
                            title = title,
                            categoryLabel = category.label,
                            mediaType = mediaType,
                            totalBytes = fileSize,
                            expiryPreset = expiryPreset,
                            maxDownloads = maxDownloads,
                            itemIndex = itemIndex,
                            totalItems = totalItems,
                            onProgress = onProgress
                        )
                    }
                    return@withContext cfResult
                }

                // Zero-Card Mode: upload file to fast direct host, then wrap in user's own
                // Cloudflare Worker branded link (https://<worker>/d/<token>)
                val hostUpload = uploadToDirectHostPool(
                    file = fileToUpload,
                    safeName = safeName,
                    mediaType = mediaType,
                    fileSize = fileSize,
                    category = category,
                    expiryPreset = expiryPreset,
                    itemIndex = itemIndex,
                    totalItems = totalItems,
                    onProgress = onProgress
                )
                if (hostUpload.isFailure) {
                    return@withContext Result.failure(
                        hostUpload.exceptionOrNull()
                            ?: IllegalStateException("ফাইল আপলোড সম্পন্ন হয়নি।")
                    )
                }
                val hosted = hostUpload.getOrThrow()
                val wrapped = runCatching {
                    registerBrandedCloudflareLink(
                        workerBaseUrl = normalizedCfUrl,
                        secret = cfSecret,
                        targetUrl = hosted.downloadUrl,
                        safeName = safeName,
                        title = title,
                        categoryLabel = category.label,
                        mimeType = mimeType.ifBlank { "application/octet-stream" },
                        totalBytes = hosted.uploadedBytes,
                        expiryPreset = expiryPreset,
                        effectiveExpiryMillis = hosted.effectiveExpiryMillis,
                        maxDownloads = maxDownloads
                    )
                }
                return@withContext wrapped
            }

            val hostResult = uploadToDirectHostPool(
                file = fileToUpload,
                safeName = safeName,
                mediaType = mediaType,
                fileSize = fileSize,
                category = category,
                expiryPreset = expiryPreset,
                itemIndex = itemIndex,
                totalItems = totalItems,
                onProgress = onProgress
            )
            return@withContext hostResult
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile?.let { runCatching { if (it.exists()) it.delete() } }
        }
    }

    private suspend fun uploadToDirectHostPool(
        file: File,
        safeName: String,
        mediaType: MediaType?,
        fileSize: Long,
        category: FileCategory,
        expiryPreset: ExpiryPreset,
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): Result<CloudUploadResult> {
        val isApk = category == FileCategory.APK || category == FileCategory.APP_APK ||
            safeName.lowercase().endsWith(".apk")

        val providers: List<suspend () -> CloudUploadResult> = when {
            isApk -> listOf(
                { uploadToLitterbox(file, safeName, mediaType, fileSize, expiryPreset, itemIndex, totalItems, onProgress) },
                { uploadToTmpFiles(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToGoFile(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) }
            )
            expiryPreset == ExpiryPreset.NEVER -> listOf(
                { uploadToCatbox(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToLitterbox(file, safeName, mediaType, fileSize, ExpiryPreset.THREE_DAYS, itemIndex, totalItems, onProgress) },
                { uploadToTmpFiles(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToGoFile(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) }
            )
            else -> listOf(
                { uploadToLitterbox(file, safeName, mediaType, fileSize, expiryPreset, itemIndex, totalItems, onProgress) },
                { uploadToTmpFiles(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToCatbox(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToGoFile(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) }
            )
        }

        val errors = ArrayList<String>()
        for (attempt in providers) {
            val res = runCatching { attempt() }
            if (res.isSuccess) return res
            errors.add(res.exceptionOrNull()?.localizedMessage ?: "আপলোড ব্যর্থ")
        }

        return Result.failure(
            IllegalStateException(
                "ইন্টারনেট আপলোড সম্পন্ন হয়নি। ইন্টারনেট সংযোগ যাচাই করে আবার চেষ্টা করুন। (${errors.lastOrNull() ?: ""})"
            )
        )
    }

    private fun fetchCloudflareMode(workerBaseUrl: String, secret: String): String {
        val reqBuilder = Request.Builder()
            .url("$workerBaseUrl/api/health")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .get()
        if (secret.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $secret")
        }
        client.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string()?.trim().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
                ?: throw IllegalStateException("Cloudflare সার্ভার থেকে সঠিক উত্তর আসেনি (HTTP ${response.code})। URL চেক করুন।")
            if (!response.isSuccessful || !json.optBoolean("ok", false)) {
                throw IllegalStateException(json.optString("message").ifBlank { "Cloudflare সার্ভার চালু নেই।" })
            }
            if (!json.optBoolean("authOk", true)) {
                throw IllegalStateException("UPLOAD_SECRET মিলছে না। সেটিংস থেকে সিক্রেট কী চেক করুন।")
            }
            return json.optString("storageMode").ifBlank {
                if (json.optBoolean("bucketBound", false)) "r2" else "stateless_branded"
            }
        }
    }

    private fun registerBrandedCloudflareLink(
        workerBaseUrl: String,
        secret: String,
        targetUrl: String,
        safeName: String,
        title: String,
        categoryLabel: String,
        mimeType: String,
        totalBytes: Long,
        expiryPreset: ExpiryPreset,
        effectiveExpiryMillis: Long?,
        maxDownloads: Int?
    ): CloudUploadResult {
        val expiryHours = when {
            effectiveExpiryMillis != null -> (effectiveExpiryMillis / (60L * 60L * 1000L)).coerceAtLeast(1L)
            expiryPreset == ExpiryPreset.NEVER -> 0L
            else -> when (expiryPreset) {
                ExpiryPreset.ONE_HOUR -> 1L
                ExpiryPreset.TWELVE_HOURS -> 12L
                ExpiryPreset.TWENTY_FOUR_HOURS -> 24L
                ExpiryPreset.THREE_DAYS -> 72L
                ExpiryPreset.SEVEN_DAYS -> 168L
                ExpiryPreset.NEVER -> 0L
            }
        }

        val payload = JSONObject().apply {
            put("targetUrl", targetUrl)
            put("title", title)
            put("originalFileName", safeName)
            put("category", categoryLabel)
            put("mimeType", mimeType)
            put("sizeBytes", totalBytes)
            put("expiryHours", expiryHours)
            if (maxDownloads != null && maxDownloads > 0) {
                put("maxDownloads", maxDownloads)
            }
        }

        val reqBuilder = Request.Builder()
            .url("$workerBaseUrl/api/register")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaTypeOrNull()))
        if (secret.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $secret")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string()?.trim().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (!response.isSuccessful || json == null || !json.optBoolean("ok", false)) {
                val err = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: raw.take(100).ifBlank { "HTTP ${response.code}" }
                throw IllegalStateException("Cloudflare লিংক তৈরি হয়নি: $err")
            }

            val pageUrl = json.optString("downloadPageUrl").ifBlank { json.optString("directUrl") }
            if (!pageUrl.startsWith("http")) {
                throw IllegalStateException("Cloudflare থেকে সঠিক ব্র্যান্ডেড লিংক আসেনি।")
            }

            val providerLabel = json.optString("provider").ifBlank { "Tamim Cloudflare" }
            return CloudUploadResult(
                downloadUrl = pageUrl,
                providerName = providerLabel,
                uploadedBytes = totalBytes,
                effectiveExpiryMillis = effectiveExpiryMillis
            )
        }
    }

    private fun isStaticBrandedPageUrl(normalizedUrl: String): Boolean {
        val host = runCatching { Uri.parse(normalizedUrl).host?.lowercase() }.getOrNull().orEmpty()
        return host.endsWith(".github.io") ||
            host.endsWith(".netlify.app") ||
            host.endsWith(".vercel.app") ||
            host.endsWith(".pages.dev")
    }

    private fun buildStaticBrandedLink(
        pageBaseUrl: String,
        targetUrl: String,
        safeName: String,
        title: String,
        categoryLabel: String,
        mimeType: String,
        totalBytes: Long,
        effectiveExpiryMillis: Long?
    ): CloudUploadResult {
        val expiresAt = effectiveExpiryMillis?.let { System.currentTimeMillis() + it } ?: 0L
        val compact = JSONObject().apply {
            put("t", title.take(140))
            put("f", safeName.take(160))
            put("c", categoryLabel.take(30))
            put("m", mimeType.take(100))
            put("s", totalBytes)
            put("u", targetUrl)
            put("e", expiresAt)
        }
        val encoded = Base64.encodeToString(
            compact.toString().toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        val cleanBase = pageBaseUrl.trimEnd('/')
        return CloudUploadResult(
            downloadUrl = "$cleanBase/#f=$encoded",
            providerName = "Tamim Pages",
            uploadedBytes = totalBytes,
            effectiveExpiryMillis = effectiveExpiryMillis
        )
    }

    suspend fun testCloudflareConnection(
        workerUrl: String,
        secret: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val baseUrl = normalizeCloudflareUrl(workerUrl)
        if (baseUrl.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("আগে আপনার GitHub Pages বা Worker URL দিন।"))
        }

        if (isStaticBrandedPageUrl(baseUrl)) {
            val req = Request.Builder()
                .url(baseUrl)
                .header("User-Agent", "TamimDownloader/1.0 Android")
                .get()
                .build()
            return@withContext runCatching {
                client.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("পেজটি পাওয়া যায়নি (HTTP ${response.code})। GitHub Pages চালু আছে কিনা দেখুন।")
                    }
                    "ব্র্যান্ডেড ডাউনলোড পেজ সফলভাবে সংযুক্ত! (কোনো কার্ড বা সার্ভার লাগে না)"
                }
            }
        }

        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/health")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .get()

        val cleanSecret = secret.trim()
        if (cleanSecret.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $cleanSecret")
        }

        runCatching {
            client.newCall(reqBuilder.build()).execute().use { response ->
                val raw = response.body?.string()?.trim().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                if (json == null) {
                    throw IllegalStateException("সার্ভার থেকে সঠিক উত্তর আসেনি (HTTP ${response.code})। URL চেক করুন।")
                }
                val ok = json.optBoolean("ok", false)
                val authOk = json.optBoolean("authOk", true)
                val brand = json.optString("brand", "Cloudflare")
                val msg = json.optString("message").ifBlank {
                    if (ok && authOk) "সংযোগ সফল হয়েছে!" else "সংযোগ ব্যর্থ হয়েছে"
                }
                if (!response.isSuccessful || !ok) {
                    throw IllegalStateException(msg)
                }
                if (!authOk) {
                    throw IllegalStateException("সার্ভার পাওয়া গেছে, কিন্তু UPLOAD_SECRET মিলছে না।")
                }
                "$msg ($brand)"
            }
        }
    }

    private fun uploadToCloudflare(
        workerBaseUrl: String,
        secret: String,
        file: File,
        safeName: String,
        title: String,
        categoryLabel: String,
        mediaType: MediaType?,
        totalBytes: Long,
        expiryPreset: ExpiryPreset,
        maxDownloads: Int?,
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): CloudUploadResult {
        if (totalBytes > 100L * 1024L * 1024L) {
            throw IllegalStateException("Cloudflare Free প্ল্যানে ১০০ MB এর বেশি ফাইল এক সাথে আপলোড করা যায় না।")
        }

        val expiryHours = when (expiryPreset) {
            ExpiryPreset.ONE_HOUR -> "1"
            ExpiryPreset.TWELVE_HOURS -> "12"
            ExpiryPreset.TWENTY_FOUR_HOURS -> "24"
            ExpiryPreset.THREE_DAYS -> "72"
            ExpiryPreset.SEVEN_DAYS -> "168"
            ExpiryPreset.NEVER -> "0"
        }

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("title", title)
            .addFormDataPart("category", categoryLabel)
            .addFormDataPart("expiryHours", expiryHours)
        if (maxDownloads != null && maxDownloads > 0) {
            bodyBuilder.addFormDataPart("maxDownloads", maxDownloads.toString())
        }
        bodyBuilder.addFormDataPart(
            "file",
            safeName,
            ProgressFileRequestBody(file, mediaType) { written, total ->
                onProgress(CloudUploadProgress(safeName, "Cloudflare সার্ভার", written, total, itemIndex, totalItems))
            }
        )

        val reqBuilder = Request.Builder()
            .url("$workerBaseUrl/api/upload")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .post(bodyBuilder.build())
        if (secret.isNotEmpty()) {
            reqBuilder.header("Authorization", "Bearer $secret")
        }

        client.newCall(reqBuilder.build()).execute().use { response ->
            val raw = response.body?.string()?.trim().orEmpty()
            val json = runCatching { JSONObject(raw) }.getOrNull()
            if (!response.isSuccessful || json == null || !json.optBoolean("ok", false)) {
                val errDetail = json?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: raw.take(100).ifBlank { "HTTP ${response.code}" }
                throw IllegalStateException("Cloudflare আপলোড ব্যর্থ: $errDetail")
            }

            val downloadPageUrl = json.optString("downloadPageUrl").ifBlank { json.optString("directUrl") }
            if (!downloadPageUrl.startsWith("http")) {
                throw IllegalStateException("Cloudflare থেকে সঠিক ডাউনলোড লিংক পাওয়া যায়নি।")
            }

            val expiresAt = if (json.isNull("expiresAt")) null else json.optLong("expiresAt").takeIf { it > 0L }
            val effectiveMillis = expiresAt?.let { (it - System.currentTimeMillis()).coerceAtLeast(60_000L) }
            val providerLabel = json.optString("provider").ifBlank { "Tamim Cloudflare" }

            return CloudUploadResult(
                downloadUrl = downloadPageUrl,
                providerName = providerLabel,
                uploadedBytes = json.optLong("sizeBytes", totalBytes).coerceAtLeast(totalBytes),
                effectiveExpiryMillis = effectiveMillis
            )
        }
    }

    private fun uploadToLitterbox(
        file: File,
        safeName: String,
        mediaType: MediaType?,
        totalBytes: Long,
        expiryPreset: ExpiryPreset,
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): CloudUploadResult {
        val timeParam = when (expiryPreset) {
            ExpiryPreset.ONE_HOUR -> "1h"
            ExpiryPreset.TWELVE_HOURS -> "12h"
            ExpiryPreset.TWENTY_FOUR_HOURS -> "24h"
            ExpiryPreset.THREE_DAYS, ExpiryPreset.SEVEN_DAYS, ExpiryPreset.NEVER -> "72h"
        }
        val effectiveMillis = when (timeParam) {
            "1h" -> 60L * 60L * 1000L
            "12h" -> 12L * 60L * 60L * 1000L
            "24h" -> 24L * 60L * 60L * 1000L
            else -> 72L * 60L * 60L * 1000L
        }

        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("reqtype", "fileupload")
            .addFormDataPart("time", timeParam)
            .addFormDataPart(
                "fileToUpload",
                safeName,
                ProgressFileRequestBody(file, mediaType) { written, total ->
                    onProgress(CloudUploadProgress(safeName, "Litterbox Cloud", written, total, itemIndex, totalItems))
                }
            )
            .build()

        val request = Request.Builder()
            .url("https://litterbox.catbox.moe/resources/internals/api.php")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string()?.trim().orEmpty()
            if (!response.isSuccessful || !text.startsWith("https://")) {
                throw IllegalStateException("Litterbox: HTTP ${response.code} ${text.take(80)}")
            }
            return CloudUploadResult(
                downloadUrl = text,
                providerName = "Litterbox ($timeParam)",
                uploadedBytes = totalBytes,
                effectiveExpiryMillis = effectiveMillis
            )
        }
    }

    private fun uploadToCatbox(
        file: File,
        safeName: String,
        mediaType: MediaType?,
        totalBytes: Long,
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): CloudUploadResult {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("reqtype", "fileupload")
            .addFormDataPart(
                "fileToUpload",
                safeName,
                ProgressFileRequestBody(file, mediaType) { written, total ->
                    onProgress(CloudUploadProgress(safeName, "Catbox Cloud", written, total, itemIndex, totalItems))
                }
            )
            .build()

        val request = Request.Builder()
            .url("https://catbox.moe/user/api.php")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val text = response.body?.string()?.trim().orEmpty()
            if (!response.isSuccessful || !text.startsWith("https://")) {
                throw IllegalStateException("Catbox: HTTP ${response.code} ${text.take(80)}")
            }
            return CloudUploadResult(
                downloadUrl = text,
                providerName = "Catbox (স্থায়ী)",
                uploadedBytes = totalBytes,
                effectiveExpiryMillis = null
            )
        }
    }

    private fun uploadToTmpFiles(
        file: File,
        safeName: String,
        mediaType: MediaType?,
        totalBytes: Long,
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): CloudUploadResult {
        if (totalBytes > 100L * 1024L * 1024L) {
            throw IllegalStateException("TmpFiles: ১০০ MB এর বেশি সমর্থিত নয়")
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                safeName,
                ProgressFileRequestBody(file, mediaType) { written, total ->
                    onProgress(CloudUploadProgress(safeName, "TmpFiles Cloud", written, total, itemIndex, totalItems))
                }
            )
            .build()

        val request = Request.Builder()
            .url("https://tmpfiles.org/api/v1/upload")
            .header("User-Agent", "TamimDownloader/1.0 Android")
            .post(body)
            .build()

        client.newCall(request).execute().use { response ->
            val raw = response.body?.string()?.trim().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("TmpFiles: HTTP ${response.code}")
            }
            val json = JSONObject(raw)
            val pageUrl = json.optJSONObject("data")?.optString("url").orEmpty()
            if (!pageUrl.startsWith("http")) {
                throw IllegalStateException("TmpFiles: অবৈধ লিংক")
            }
            val httpsUrl = pageUrl.replaceFirst("http://", "https://")
            val directUrl = if (httpsUrl.contains("tmpfiles.org/dl/")) {
                httpsUrl
            } else {
                httpsUrl.replaceFirst("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
            }
            return CloudUploadResult(
                downloadUrl = directUrl,
                providerName = "TmpFiles Direct",
                uploadedBytes = totalBytes,
                effectiveExpiryMillis = 60L * 60L * 1000L
            )
        }
    }

    private fun uploadToGoFile(
        file: File,
        safeName: String,
        mediaType: MediaType?,
        totalBytes: Long,
        itemIndex: Int,
        totalItems: Int,
        onProgress: (CloudUploadProgress) -> Unit
    ): CloudUploadResult {
        val serverName = runCatching {
            val req = Request.Builder()
                .url("https://api.gofile.io/servers")
                .header("User-Agent", "TamimDownloader/1.0 Android")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching "store1"
                val json = JSONObject(resp.body?.string().orEmpty())
                val servers = json.optJSONObject("data")?.optJSONArray("servers")
                if (servers != null && servers.length() > 0) {
                    servers.getJSONObject(0).optString("name", "store1").ifBlank { "store1" }
                } else {
                    "store1"
                }
            }
        }.getOrDefault("store1")

        val endpoints = listOf(
            "https://$serverName.gofile.io/contents/uploadfile",
            "https://$serverName.gofile.io/uploadFile",
            "https://store1.gofile.io/uploadFile"
        )

        var lastError = "GoFile ব্যর্থ"
        for (endpoint in endpoints) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    safeName,
                    ProgressFileRequestBody(file, mediaType) { written, total ->
                        onProgress(CloudUploadProgress(safeName, "GoFile Cloud", written, total, itemIndex, totalItems))
                    }
                )
                .build()

            val request = Request.Builder()
                .url(endpoint)
                .header("User-Agent", "TamimDownloader/1.0 Android")
                .post(body)
                .build()

            val result = runCatching {
                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string()?.trim().orEmpty()
                    if (!response.isSuccessful) {
                        throw IllegalStateException("GoFile HTTP ${response.code}")
                    }
                    val json = JSONObject(raw)
                    if (json.optString("status") != "ok") {
                        throw IllegalStateException("GoFile status: ${json.optString("status")}")
                    }
                    val data = json.optJSONObject("data")
                    val downloadPage = data?.optString("downloadPage").orEmpty()
                    if (!downloadPage.startsWith("http")) {
                        throw IllegalStateException("GoFile লিংক পাওয়া যায়নি")
                    }
                    CloudUploadResult(
                        downloadUrl = downloadPage,
                        providerName = "GoFile Cloud",
                        uploadedBytes = totalBytes,
                        effectiveExpiryMillis = 7L * 24L * 60L * 60L * 1000L
                    )
                }
            }
            if (result.isSuccess) return result.getOrThrow()
            lastError = result.exceptionOrNull()?.localizedMessage ?: lastError
        }
        throw IllegalStateException(lastError)
    }
}
