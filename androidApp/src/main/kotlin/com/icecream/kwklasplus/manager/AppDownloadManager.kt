package com.icecream.kwklasplus.manager

import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.withContext
import android.util.Log
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.icecream.kwklasplus.isTrustedKlasContentUrl
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.icecream.kwklasplus.ui.dialog.ComposeDownloadProgressDialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.icecream.kwklasplus.core.platform.DownloadMetadata
import com.icecream.kwklasplus.core.platform.sanitizeDownloadFileName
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

            val reportedMime = safeRequest.mimeType?.substringBefore(';')?.trim()

            downloadCookieHeader(url) { CookieManager.getInstance().getCookie(it) }?.let {
                request.addRequestHeader("Cookie", it)
            }
            safeRequest.userAgent?.let { request.addRequestHeader("User-Agent", it) }
            request.setDescription("파일 다운로드 중...")

            val filename = safeRequest.suggestedFileName
                ?: DownloadMetadata.resolvedContentDispositionFileName(safeRequest.contentDisposition, reportedMime)
                ?: sanitizeDownloadFileName(Uri.decode(URLUtil.guessFileName(url, null, reportedMime)))
                ?: "download"
            val mime = resolveMimeType(filename, reportedMime)
            request.setMimeType(mime)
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

    private fun resolveMimeType(filename: String, mimeType: String?): String {
        val resolved = DownloadMetadata.resolvedMimeType(filename, mimeType)
        if (resolved != "application/octet-stream") return resolved
        val extension = filename.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: resolved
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

internal fun downloadCookieHeader(url: String, readCookies: (String) -> String?): String? {
    if (!url.isTrustedKlasContentUrl()) return null
    return readCookies(url)?.takeUnless { it.isBlank() || it.any(Char::isISOControl) }
}
