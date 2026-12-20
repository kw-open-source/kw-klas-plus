package com.icecream.kwklasplus.feature.auth

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.icecream.kwklasplus.core.auth.LoginFailureNotice
import com.icecream.kwklasplus.core.auth.LoginFailureNotices
import com.icecream.kwklasplus.core.legacy.KlasUrls

internal fun AppCompatActivity.createLoginFailureDialog(
    notice: LoginFailureNotice,
    close: () -> Unit,
    retry: (() -> Unit)? = null,
): AlertDialog {
    val builder = MaterialAlertDialogBuilder(this)
        .setTitle(notice.title)
        .setMessage(notice.message)
        .setCancelable(false)
    if (notice.webAction) {
        builder.setPositiveButton(LoginFailureNotices.OPEN_KLAS) { _, _ ->
            openLoginHelp(Uri.parse(KlasUrls.KLAS_BASE))
            close()
        }
        builder.setNegativeButton(if (retry != null) "다시 시도" else "닫기") { _, _ ->
            (retry ?: close)()
        }
    } else {
        builder.setPositiveButton("확인") { _, _ -> close() }
    }
    notice.diagnosticSummary?.let { summary ->
        builder.setNeutralButton(LoginFailureNotices.CONTACT) { _, _ ->
            MaterialAlertDialogBuilder(this)
                .setTitle(LoginFailureNotices.SUPPORT_TITLE)
                .setMessage(LoginFailureNotices.SUPPORT_MESSAGE)
                .setPositiveButton(LoginFailureNotices.OPEN_EMAIL) { _, _ ->
                    val uri = Uri.parse(
                        "mailto:${LoginFailureNotices.SUPPORT_EMAIL}" +
                            "?subject=${Uri.encode("KLAS+ 로그인 문의")}&body=${Uri.encode(summary)}",
                    )
                    openLoginHelp(uri)
                    close()
                }
                .setNegativeButton("취소") { _, _ -> close() }
                .setCancelable(false)
                .show()
        }
    }
    return builder.create()
}

private fun AppCompatActivity.openLoginHelp(uri: Uri) {
    try {
        val action = if (uri.scheme == "mailto") Intent.ACTION_SENDTO else Intent.ACTION_VIEW
        startActivity(Intent(action, uri))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "열 수 있는 앱이 없어요.", Toast.LENGTH_SHORT).show()
    }
}
