package com.icecream.kwklasplus

import android.content.Intent
import android.content.ContentValues
import android.content.Context
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.icecream.kwklasplus.core.web.NativeHomeTabScripts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal fun HomeActivity.shareTimetablePng() {
    val page = webView.url ?: return
    if (!page.isTrustedAppWebUrl() || currentTab != "timetable") return
    webView.evaluateJavascript(NativeHomeTabScripts.takeTimetableImage().reveal()) { json ->
        if (isFinishing || isDestroyed || webView.url != page) return@evaluateJavascript
        lifecycleScope.launch {
            try {
                val preview = withContext(Dispatchers.IO) {
                    require(json != null && json.length in 3..4194306)
                    val bytes = Base64.decode(json.removeSurrounding("\""), Base64.NO_WRAP)
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    require(bounds.outMimeType == "image/png" && bounds.outWidth in 1..2048 && bounds.outHeight in 1..4096)
                    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
                    val dir = File(cacheDir, "timetable-share").apply { mkdirs() }
                    dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000L }?.forEach { it.delete() }
                    val output = File.createTempFile("KLAS-", ".png", dir)
                    output.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    TimetablePreview(output, bitmap)
                }
                if (isFinishing || isDestroyed || webView.url != page || currentTab != "timetable") return@launch
                timetablePreview = preview
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Toast.makeText(this@shareTimetablePng, "시간표 이미지를 공유하지 못했어요.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

internal data class TimetablePreview(val file: File, val bitmap: Bitmap)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetablePreviewSheet(preview: TimetablePreview, dismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember(preview) { mutableStateOf(false) }
    var saved by remember(preview) { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            val previewHeightLimit = (maxHeight - 80.dp).coerceAtLeast(80.dp)
            val aspect = preview.bitmap.width.toFloat() / preview.bitmap.height
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.heightIn(max = previewHeightLimit).verticalScroll(rememberScrollState())) {
                    Image(
                        bitmap = preview.bitmap.asImageBitmap(),
                        contentDescription = "시간표 미리보기",
                        modifier = Modifier.fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(14.dp)),
                    )
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = {
                        try {
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.timetable", preview.file)
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "image/png"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "시간표 공유"))
                        } catch (_: Exception) {
                            Toast.makeText(context, "시간표 이미지를 공유하지 못했어요.", Toast.LENGTH_SHORT).show()
                        }
                    }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("공유") }
                    FilledTonalButton(onClick = {
                        saving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { saveTimetable(context, preview.file) }
                                saved = true
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                Toast.makeText(context, "이미지를 저장하지 못했어요.", Toast.LENGTH_SHORT).show()
                            } finally { saving = false }
                        }
                    }, enabled = !saving && !saved, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        if (saving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Text(if (saved) "저장 완료" else "이미지 저장")
                    }
                }
            }
        }
    }
}

private fun saveTimetable(context: Context, file: File) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "KLAS-${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/KLAS+")
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use { output -> file.inputStream().use { it.copyTo(output) } }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        check(resolver.update(uri, values, null, null) == 1)
    } catch (error: Exception) {
        resolver.delete(uri, null, null)
        throw error
    }
}
