package com.icecream.kwklasplus.core.academic

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDataWritingAtomic
import platform.Foundation.NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosDdayWidgetStore(
    private val fileManager: NSFileManager = NSFileManager.defaultManager,
    private val containerPath: String? = null,
) {
    fun read(): DdayWidgetStoreState {
        val path = filePath() ?: return DdayWidgetStoreState()
        val raw = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null) ?: return DdayWidgetStoreState()
        return DdayWidgetStoreCodec.decode(raw) ?: DdayWidgetStoreState()
    }

    fun write(state: DdayWidgetStoreState) {
        val path = filePath() ?: return
        val payload = DdayWidgetStoreCodec.encode(state)
        val data = NSString.create(string = payload).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val options = NSDataWritingAtomic or NSDataWritingFileProtectionCompleteUntilFirstUserAuthentication
        data.writeToFile(path, options = options, error = null)
    }

    fun clearAccountBound(nextOwner: String) {
        val current = read()
        val updated = DdayPolicy.clearAccountBound(current, nextOwner)
        if (updated != current) write(updated)
    }

    private fun filePath(): String? {
        val root = containerPath
            ?: IosAcademicWidgetDisplayStore.APP_GROUP?.let {
                fileManager.containerURLForSecurityApplicationGroupIdentifier(it)?.path
            }
            ?: return null
        return "$root/$DDAY_CONFIG_FILE"
    }

    companion object {
        const val DDAY_CONFIG_FILE = "dday_widget_config_v1.json"
    }
}
