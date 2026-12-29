package com.icecream.kwklasplus.core.platform

object DownloadMetadata {
    fun resolvedFileName(request: FileTransferRequest): String {
        val guessed = request.suggestedFileName
            ?: parseContentDispositionFileName(request.contentDisposition)
            ?: fileNameFromUrl(request.url)
            ?: "download"
        return sanitizeDownloadFileName(ensureExtension(guessed, request.mimeType)) ?: "download"
    }

    fun looksLikePdf(mimeType: String?, contentDisposition: String?, url: String?): Boolean {
        val mime = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (mime == "application/pdf") return true
        val name = parseContentDispositionFileName(contentDisposition) ?: url?.let(::fileNameFromUrl)
        return name != null && extensionOf(name) == "pdf"
    }

    fun resolvedMimeType(fileNameOrUrl: String, mimeType: String?): String {
        val trimmed = mimeType?.substringBefore(';')?.trim()?.lowercase()
        if (!trimmed.isNullOrEmpty() && trimmed != "application/octet-stream") {
            return trimmed
        }
        val extension = extensionOf(fileNameOrUrl)
        return MIME_BY_EXTENSION[extension] ?: "application/octet-stream"
    }

    fun resolvedContentDispositionFileName(header: String?, mimeType: String?): String? {
        val name = sanitizeDownloadFileName(parseContentDispositionFileName(header, decodeLegacy = true))
            ?: return null
        return sanitizeDownloadFileName(ensureExtension(name, mimeType))
    }

    fun parseContentDispositionFileName(header: String?): String? =
        parseContentDispositionFileName(header, decodeLegacy = false)

    private fun parseContentDispositionFileName(header: String?, decodeLegacy: Boolean): String? {
        if (header.isNullOrBlank() || header.any(Char::isISOControl)) return null
        RFC5987_FILE_NAME.find(header)?.let { match ->
            return percentDecodeUtf8(match.groupValues[1].trim().trim('"'))
                .takeIf { it.isNotBlank() }
        }
        val name = QUOTED_FILE_NAME.find(header)?.groupValues?.get(1)
            ?: BARE_FILE_NAME.find(header)?.groupValues?.get(1)?.trim()?.trim('"')
            ?: return null
        if (name.isBlank()) return null
        return if (decodeLegacy) percentDecodeUtf8(name) else name
    }

    internal fun fileNameFromUrl(url: String): String? {
        val source = url.substringBefore('?').substringBefore('#')
        val path = source.substringAfter("://", missingDelimiterValue = source)
            .substringAfter('/', missingDelimiterValue = "")
        val last = path.substringAfterLast('/').trim()
        return last.takeIf { it.isNotEmpty() }
    }

    private fun ensureExtension(fileName: String, mimeType: String?): String {
        if (extensionOf(fileName).isNotEmpty()) return fileName
        val extension = EXTENSION_BY_MIME[mimeType?.substringBefore(';')?.trim()?.lowercase()] ?: return fileName
        return "$fileName.$extension"
    }

    private fun extensionOf(fileNameOrUrl: String): String {
        val last = fileNameOrUrl.substringBefore('?').substringBefore('#').substringAfterLast('/')
        if ('.' !in last) return ""
        return last.substringAfterLast('.').lowercase()
    }

    private fun percentDecodeUtf8(value: String): String {
        val input = value.encodeToByteArray()
        val bytes = ByteArray(input.size)
        var count = 0
        var index = 0
        while (index < input.size) {
            if (input[index] == '%'.code.toByte() && index + 2 < input.size) {
                val high = input[index + 1].toInt().toChar().digitToIntOrNull(16)
                val low = input[index + 2].toInt().toChar().digitToIntOrNull(16)
                if (high != null && low != null) {
                    bytes[count++] = (high * 16 + low).toByte()
                    index += 3
                    continue
                }
            }
            bytes[count++] = input[index++]
        }
        return bytes.decodeToString(endIndex = count)
    }

    private val RFC5987_FILE_NAME =
        Regex("""filename\*\s*=\s*UTF-8''([^;]+)""", RegexOption.IGNORE_CASE)
    private val QUOTED_FILE_NAME =
        Regex("""filename\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
    private val BARE_FILE_NAME =
        Regex("""filename\s*=\s*([^;]+)""", RegexOption.IGNORE_CASE)

    private val MIME_BY_EXTENSION = mapOf(
        "pdf" to "application/pdf",
        "hwp" to "application/x-hwp",
        "hwpx" to "application/haansoft-hwpx",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "txt" to "text/plain",
        "csv" to "text/csv",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "zip" to "application/zip",
    )

    private val EXTENSION_BY_MIME = MIME_BY_EXTENSION.entries
        .groupBy({ it.value }, { it.key })
        .mapValues { (_, extensions) -> extensions.first() }
}
