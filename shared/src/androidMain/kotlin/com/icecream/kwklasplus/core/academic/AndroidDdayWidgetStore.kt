package com.icecream.kwklasplus.core.academic

import android.content.Context
import android.util.AtomicFile
import java.io.File

class AndroidDdayWidgetStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "dday_widget_config_v1.json"))

    @Synchronized
    fun read(): DdayWidgetStoreState = try {
        val raw = file.openRead().use { it.readBytes().toString(Charsets.UTF_8) }
        DdayWidgetStoreCodec.decode(raw) ?: DdayWidgetStoreState()
    } catch (_: Exception) {
        DdayWidgetStoreState()
    }

    @Synchronized
    fun write(state: DdayWidgetStoreState) {
        val stream = file.startWrite()
        try {
            stream.write(DdayWidgetStoreCodec.encode(state).toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
        } catch (cause: Exception) {
            file.failWrite(stream)
            throw cause
        }
    }

    @Synchronized
    fun bindWidget(widgetId: Int, item: DdayItem, owner: String): DdayWidgetStoreState {
        val current = DdayPolicy.clearAccountBound(read(), owner)
        val updated = current.copy(
            owner = owner,
            primarySelection = item,
            androidBindings = current.androidBindings + (widgetId to item),
        )
        write(updated)
        return updated
    }

    @Synchronized
    fun unbindWidgets(widgetIds: IntArray) {
        if (widgetIds.isEmpty()) return
        val current = read()
        val removed = current.androidBindings - widgetIds.toSet()
        if (removed.size != current.androidBindings.size) {
            write(current.copy(androidBindings = removed))
        }
    }

    @Synchronized
    fun saveCustomItem(item: DdayItem, owner: String): DdayWidgetStoreState {
        val current = DdayPolicy.clearAccountBound(read(), owner)
        val nextList = (current.customItems.filterNot { it.id == item.id } + item)
            .sortedWith(compareBy({ it.targetDate }, { it.title }))
        val updated = current.copy(owner = owner, customItems = nextList)
        write(updated)
        return updated
    }

    @Synchronized
    fun deleteCustomItem(id: String): DdayWidgetStoreState {
        val current = read()
        val updated = current.copy(
            customItems = current.customItems.filterNot { it.id == id },
            primarySelection = current.primarySelection?.takeUnless { it.id == id },
            androidBindings = current.androidBindings.filterValues { it.id != id },
        )
        write(updated)
        return updated
    }

    @Synchronized
    fun clearAccountBound(nextOwner: String = "") {
        val current = read()
        val updated = DdayPolicy.clearAccountBound(current, nextOwner)
        if (updated != current) write(updated)
    }
}
