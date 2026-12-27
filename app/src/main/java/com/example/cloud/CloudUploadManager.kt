package com.example.cloud

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.data.DEFAULT_BRANDED_PAGE_URL
import com.example.data.ExpiryPreset
import com.example.data.FileCategory
import com.example.data.sanitizeFileName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import com.example.api.TamimApiEngine
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

data class CloudUploadResult(
    val downloadUrl: String,
    val providerName: String,
    val uploadedBytes: Long,
    val effectiveExpiryMillis: Long?,
    val directFileUrl: String? = null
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
        itemIndex: Int,
        totalItems: Int,
        apiSlug: String? = null,
        counterWorkspace: String? = null,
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
            val title = displayTitle?.takeIf { it.isNotBlank() } ?: safeName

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
            if (hostResult.isFailure) return@withContext hostResult

            val hosted = hostResult.getOrThrow()
            val branded = buildBrandedLink(
                targetUrl = hosted.downloadUrl,
                safeName = safeName,
                title = title,
                categoryLabel = category.label,
                mimeType = mimeType.ifBlank { "application/octet-stream" },
                totalBytes = hosted.uploadedBytes,
                effectiveExpiryMillis = hosted.effectiveExpiryMillis,
                apiSlug = apiSlug,
                counterWorkspace = counterWorkspace
            )
            Result.success(branded)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            tempFile?.let { runCatching { if (it.exists()) it.delete() } }
        }
    }

    private fun buildBrandedLink(
        targetUrl: String,
        safeName: String,
        title: String,
        categoryLabel: String,
        mimeType: String,
        totalBytes: Long,
        effectiveExpiryMillis: Long?,
        apiSlug: String? = null,
        counterWorkspace: String? = null
    ): CloudUploadResult {
        val expiresAt = effectiveExpiryMillis?.let { System.currentTimeMillis() + it } ?: 0L
        val encoded = TamimApiEngine.buildPayloadToken(
            title = title,
            fileName = safeName,
            categoryLabel = categoryLabel,
            mimeType = mimeType,
            sizeBytes = totalBytes,
            targetUrl = targetUrl,
            expiresAt = expiresAt,
            isExternalConverted = false,
            apiSlug = apiSlug,
            counterWorkspace = counterWorkspace
        )
        return CloudUploadResult(
            downloadUrl = TamimApiEngine.buildBrandedPageUrl(encoded),
            providerName = "Tamim Official",
            uploadedBytes = totalBytes,
            effectiveExpiryMillis = effectiveExpiryMillis,
            directFileUrl = targetUrl
        )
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
            expiryPreset == ExpiryPreset.NEVER -> listOf(
                { uploadToCatbox(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToGoFile(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToLitterbox(file, safeName, mediaType, fileSize, ExpiryPreset.THREE_DAYS, itemIndex, totalItems, onProgress) },
                { uploadToTmpFiles(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) }
            )
            isApk -> listOf(
                { uploadToLitterbox(file, safeName, mediaType, fileSize, expiryPreset, itemIndex, totalItems, onProgress) },
                { uploadToGoFile(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) },
                { uploadToTmpFiles(file, safeName, mediaType, fileSize, itemIndex, totalItems, onProgress) }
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
                "ইন্টারনেট আপলোড সম্পন্ন হয়নি। সংযোগ যাচাই করে আবার চেষ্টা করুন। (${errors.lastOrNull() ?: ""})"
            )
        )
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
                    onProgress(CloudUploadProgress(safeName, "Tamim সার্ভারে আপলোড হচ্ছে", written, total, itemIndex, totalItems))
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
                throw IllegalStateException("HTTP ${response.code}")
            }
            return CloudUploadResult(
                downloadUrl = text,
                providerName = "Tamim Official",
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
                    onProgress(CloudUploadProgress(safeName, "Tamim স্থায়ী সার্ভারে আপলোড হচ্ছে", written, total, itemIndex, totalItems))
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
                throw IllegalStateException("HTTP ${response.code}")
            }
            return CloudUploadResult(
                downloadUrl = text,
                providerName = "Tamim Official",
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
            throw IllegalStateException("১০০ MB এর বেশি সমর্থিত নয়")
        }
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                safeName,
                ProgressFileRequestBody(file, mediaType) { written, total ->
                    onProgress(CloudUploadProgress(safeName, "Tamim ফাস্ট সার্ভারে আপলোড হচ্ছে", written, total, itemIndex, totalItems))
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
                throw IllegalStateException("HTTP ${response.code}")
            }
            val json = JSONObject(raw)
            val pageUrl = json.optJSONObject("data")?.optString("url").orEmpty()
            if (!pageUrl.startsWith("http")) {
                throw IllegalStateException("অবৈধ লিংক")
            }
            val httpsUrl = pageUrl.replaceFirst("http://", "https://")
            val directUrl = if (httpsUrl.contains("tmpfiles.org/dl/")) {
                httpsUrl
            } else {
                httpsUrl.replaceFirst("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
            }
            return CloudUploadResult(
                downloadUrl = directUrl,
                providerName = "Tamim Official",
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

        var lastError = "আপলোড ব্যর্থ"
        for (endpoint in endpoints) {
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "file",
                    safeName,
                    ProgressFileRequestBody(file, mediaType) { written, total ->
                        onProgress(CloudUploadProgress(safeName, "Tamim সার্ভারে আপলোড হচ্ছে", written, total, itemIndex, totalItems))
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
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val json = JSONObject(raw)
                    if (json.optString("status") != "ok") {
                        throw IllegalStateException("status: ${json.optString("status")}")
                    }
                    val data = json.optJSONObject("data")
                    val downloadPage = data?.optString("downloadPage").orEmpty()
                    if (!downloadPage.startsWith("http")) {
                        throw IllegalStateException("লিংক পাওয়া যায়নি")
                    }
                    CloudUploadResult(
                        downloadUrl = downloadPage,
                        providerName = "Tamim Official",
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
