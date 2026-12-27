package com.icecream.kwklasplus.manager

import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.content.ContentValues
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import android.util.Log
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.icecream.kwklasplus.ui.dialog.ComposeDownloadProgressDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import com.icecream.kwklasplus.core.platform.FileTransfer
import com.icecream.kwklasplus.core.platform.FileTransferPolicy
import com.icecream.kwklasplus.core.platform.FileTransferRequest
import com.icecream.kwklasplus.core.platform.FileTransferValidation
import com.icecream.kwklasplus.core.platform.PlatformActionResult

class AppDownloadManager(private val activity: Activity) : FileTransfer {

    private val downloadManager =
        activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val policy = FileTransferPolicy()

    fun attachTo(webView: WebView) {
        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            downloadNow(
                FileTransferRequest(
                    url = url,
                    suggestedFileName = null,
                    mimeType = mimetype,
                    userAgent = userAgent,
                    contentDisposition = contentDisposition,
                ),
            )
        }
    }

    override suspend fun download(request: FileTransferRequest): PlatformActionResult = downloadNow(request)

    fun downloadNow(request: FileTransferRequest): PlatformActionResult {
        val validated = policy.validate(request)
        if (validated !is FileTransferValidation.Accepted) {
            return PlatformActionResult.Failed("invalid_download_request")
        }
        val safeRequest = validated.request
        return try {
            val url = safeRequest.url
            val request = DownloadManager.Request(Uri.parse(url))

            val mime = resolveMimeType(url, safeRequest.mimeType)
            request.setMimeType(mime)

            val cookies = if (com.icecream.kwklasplus.core.bridge.KlasContentOriginPolicy().isTrustedUrl(url)) {
                CookieManager.getInstance().getCookie(url)
            } else null
            safeRequest.userAgent?.let { request.addRequestHeader("User-Agent", it) }
            request.setDescription("파일 다운로드 중...")

            var filename = safeRequest.suggestedFileName ?: URLUtil.guessFileName(
                url,
                safeRequest.contentDisposition,
                mime,
            )

            try {
                filename = URLDecoder.decode(
                    filename,
                    StandardCharsets.UTF_8.name()
                )
            } catch (_: Exception) {
            }

            filename =
                filename.replace("[\\\\/:*?\"<>|]".toRegex(), "_")

            if (filename.trim() in setOf("", ".", "..")) filename = "download"
            if (!cookies.isNullOrBlank()) {
                return downloadWithCookies(safeRequest, filename, mime)
            }
            request.setTitle(filename)

            request.setNotificationVisibility(
                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
            )

            // 다운로드 폴더 저장
            request.setDestinationInExternalPublicDir(
                Environment.DIRECTORY_DOWNLOADS,
                filename
            )

            val downloadId = downloadManager.enqueue(request)

            showProgressDialog(
                downloadId,
                filename,
                mime
            )
            PlatformActionResult.Success
        } catch (_: Exception) {
            Log.e("AppDownloadManager", "다운로드 요청을 처리하지 못했습니다.")
            Toast.makeText(
                activity,
                "다운로드에 실패했습니다.",
                Toast.LENGTH_SHORT
            ).show()
            PlatformActionResult.Failed("download_enqueue_failed")
        }
    }

    private fun downloadWithCookies(request: FileTransferRequest, filename: String, mime: String): PlatformActionResult {
        val host = activity as? AppCompatActivity ?: return PlatformActionResult.Failed("download_enqueue_failed")
        if (host.isDestroyed || host.isFinishing || !Uri.parse(request.url).scheme.equals("https", ignoreCase = true)) {
            return PlatformActionResult.Failed("invalid_download_request")
        }
        var job: Job? = null
        val dialog = ComposeDownloadProgressDialog(host, filename) { job?.cancel() }
        dialog.show()
        job = host.lifecycleScope.launch {
            try {
                val uri = withContext(Dispatchers.IO) {
                    saveDownload(request, filename, mime) { percent ->
                        host.runOnUiThread { if (dialog.isShowing) dialog.updateProgress(percent) }
                    }
                }
                if (!host.isFinishing && !host.isDestroyed) showCompletionDialog(uri, filename, mime)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                if (!host.isFinishing && !host.isDestroyed) {
                    Toast.makeText(host, "다운로드에 실패했습니다.", Toast.LENGTH_SHORT).show()
                }
            } finally {
                if (!activity.isDestroyed && dialog.isShowing) runCatching { dialog.dismiss() }
            }
        }
        return PlatformActionResult.Success
    }

    private suspend fun saveDownload(
        request: FileTransferRequest, filename: String, mime: String, progress: (Int) -> Unit,
    ): Uri {
        val resolver = activity.applicationContext.contentResolver
        val original = URL(request.url)
        var url = original
        repeat(6) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            check(isAllowedDownloadHop(original, url))
            val connection = url.openConnection() as HttpsURLConnection
            val owner = kotlinx.coroutines.currentCoroutineContext()[Job]!!
            val watcher = kotlinx.coroutines.CoroutineScope(owner + Dispatchers.IO).launch(
                start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED,
            ) {
                try {
                    kotlinx.coroutines.awaitCancellation()
                } finally {
                    if (owner.isCancelled) {
                        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                            runCatching { connection.disconnect() }
                        }
                    }
                }
            }
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 15_000
                connection.readTimeout = 30_000
                request.userAgent?.let { connection.setRequestProperty("User-Agent", it) }
                CookieManager.getInstance().getCookie(url.toString())?.let { connection.setRequestProperty("Cookie", it) }
                val status = connection.responseCode
                if (status in setOf(301, 302, 303, 307, 308)) {
                    url = URL(url, checkNotNull(connection.getHeaderField("Location")))
                    return@repeat
                }
                check(status in 200..299)
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
                try {
                    val total = connection.contentLengthLong
                    var written = 0L
                    var last = 0
                    connection.inputStream.use { input ->
                        checkNotNull(resolver.openOutputStream(uri)).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                written += count
                                if (total > 0) {
                                    val percent = (written * 100 / total).toInt().coerceAtMost(100)
                                    if (percent > last) progress(percent)
                                    last = percent
                                }
                            }
                        }
                    }
                    kotlinx.coroutines.currentCoroutineContext().ensureActive()
                    check(total < 0 || written == total)
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    check(resolver.update(uri, values, null, null) == 1)
                    return uri
                } catch (cause: Throwable) {
                    resolver.delete(uri, null, null)
                    throw cause
                }
            } finally {
                watcher.cancel()
                connection.disconnect()
            }
        }
        error("download_redirect_limit")
    }

    private data class DownloadStatus(val status: Int, val downloaded: Long, val total: Long)

    private fun showProgressDialog(
        downloadId: Long,
        filename: String,
        mimeType: String
    ) {
        var downloading = true
        val dialog = ComposeDownloadProgressDialog(
            context = activity,
            fileName = filename,
            onCancel = {
                downloading = false
                downloadManager.remove(downloadId)
            },
        )

        if (activity.isFinishing || activity.isDestroyed) return
        dialog.show()

        val scope =
            (activity as? AppCompatActivity)?.lifecycleScope
                ?: CoroutineScope(
                    Dispatchers.Main + Job()
                )

        scope.launch {
            try {
                while (downloading) {
                    val query =
                        DownloadManager.Query()
                            .setFilterById(downloadId)

                    val snapshot = withContext(Dispatchers.IO) {
                        runCatching {
                            downloadManager.query(query)?.use { cursor ->
                                if (!cursor.moveToFirst()) return@use null
                                DownloadStatus(
                                    cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                                    cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                                    cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                                )
                            }
                        }.getOrNull()
                    }
                    if (snapshot == null || !downloading || activity.isFinishing || activity.isDestroyed) {
                        break
                    }
                    when (snapshot.status) {
                        DownloadManager.STATUS_SUCCESSFUL -> {
                            downloading = false
                            if (!activity.isDestroyed && dialog.isShowing) runCatching { dialog.dismiss() }
                            showCompletionDialog(downloadManager.getUriForDownloadedFile(downloadId), filename, mimeType)
                        }
                        DownloadManager.STATUS_FAILED -> {
                            downloading = false
                            if (!activity.isDestroyed && dialog.isShowing) runCatching { dialog.dismiss() }
                            Toast.makeText(activity, "다운로드 실패", Toast.LENGTH_SHORT).show()
                        }
                        else -> if (snapshot.total > 0) {
                            dialog.updateProgress((snapshot.downloaded * 100 / snapshot.total).toInt())
                        }
                    }
                    if (downloading) {
                        delay(300)
                    }
                }
            } finally {
                if (!activity.isDestroyed && dialog.isShowing) runCatching { dialog.dismiss() }
            }
        }
    }

    private fun showCompletionDialog(
        uri: Uri?,
        filename: String,
        mimeType: String
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        MaterialAlertDialogBuilder(activity)
            .setTitle("다운로드 완료")
            .setMessage(
                "$filename\n다운로드가 완료되었습니다."
            )
            .setPositiveButton("열기") { _, _ ->
                openFile(
                    uri,
                    filename,
                    mimeType
                )
            }
            .setNeutralButton("폴더 열기") { _, _ ->
                openDownloadsFolder()
            }
            .setNegativeButton("닫기", null)
            .show()
    }

    private fun openFile(
        uri: Uri?,
        filename: String,
        mimeType: String?
    ) {
        try {
            if (uri == null) {
                Toast.makeText(
                    activity,
                    "파일 URI를 찾을 수 없습니다.",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }

            val finalMime =
                resolveMimeType(
                    filename,
                    mimeType
                )

            val intent =
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(
                        uri,
                        finalMime
                    )

                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )

                    clipData =
                        ClipData.newRawUri(
                            "",
                            uri
                        )
                }

            activity.startActivity(
                Intent.createChooser(
                    intent,
                    "파일 열기"
                )
            )
        } catch (e: Exception) {
            Log.e(
                "AppDownloadManager",
                "Failed to open file",
                e
            )

            Toast.makeText(
                activity,
                "파일을 열 수 있는 앱이 없거나 오류가 발생했습니다.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun resolveMimeType(
        filenameOrUrl: String,
        mimeType: String?
    ): String {

        if (!mimeType.isNullOrBlank() &&
            mimeType != "application/octet-stream"
        ) {
            return mimeType
        }

        val ext =
            MimeTypeMap.getFileExtensionFromUrl(
                filenameOrUrl
            ).lowercase()

        return when (ext) {
            "pdf" ->
                "application/pdf"

            "hwp" ->
                "application/x-hwp"

            "hwpx" ->
                "application/haansoft-hwpx"

            "doc" ->
                "application/msword"

            "docx" ->
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

            "xls" ->
                "application/vnd.ms-excel"

            "xlsx" ->
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

            "ppt" ->
                "application/vnd.ms-powerpoint"

            "pptx" ->
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"

            "txt" ->
                "text/plain"

            "csv" ->
                "text/csv"

            "jpg",
            "jpeg" ->
                "image/jpeg"

            "png" ->
                "image/png"

            "gif" ->
                "image/gif"

            "webp" ->
                "image/webp"

            "zip" ->
                "application/zip"

            else ->
                MimeTypeMap.getSingleton()
                    .getMimeTypeFromExtension(ext)
                    ?: "application/octet-stream"
        }
    }

    private fun openDownloadsFolder() {
        val intent =
            Intent(
                DownloadManager.ACTION_VIEW_DOWNLOADS
            ).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK
                )
            }

        try {
            activity.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(
                activity,
                "폴더를 열 수 없습니다.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}

internal fun isAllowedDownloadHop(original: URL, next: URL): Boolean =
    original.protocol == "https" && next.protocol == "https" &&
        next.host.equals(original.host, true) && next.port == original.port && next.userInfo == null &&
        com.icecream.kwklasplus.core.bridge.KlasContentOriginPolicy().isTrustedUrl(next.toExternalForm())
