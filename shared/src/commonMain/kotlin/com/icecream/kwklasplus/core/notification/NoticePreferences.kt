package com.icecream.kwklasplus.core.notification

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
data class NoticeCategory(val name: String, val topic: String, val updatedTopic: String, val defaultSubscribed: Boolean)

@Serializable
data class NoticeBoard(
    val boardId: String, val name: String, val kind: String, val topic: String? = null,
    val college: String? = null, val departments: List<String> = emptyList(),
    val categories: List<NoticeCategory> = emptyList(),
)

@Serializable
data class MissingDepartment(val name: String, val college: String? = null)

@Serializable
data class NoticeCatalog(val boards: List<NoticeBoard>, val departmentsWithoutBoard: List<MissingDepartment> = emptyList()) {
    val categories get() = boards.single { it.boardId == "kw" }.categories

    fun department(name: String): Set<String> {
        val first = name.trim().substringBefore(' ')
        val board = boards.firstOrNull { first in it.departments }
        val college = board?.college ?: departmentsWithoutBoard.find { it.name == first }?.college
        return setOfNotNull(board?.boardId, college)
    }

    internal fun checked() = apply {
        require(boards.size in 1..150 && boards.distinctBy { it.boardId }.size == boards.size)
        require(boards.all { it.boardId.matches(Regex("[a-z0-9-]{1,48}")) && (it.boardId == "kw" || it.topic == "notice-${it.boardId}") })
        require(categories.size in 1..100 && categories.all {
            it.topic.matches(Regex("notice-kw-[a-z0-9-]+")) && it.updatedTopic == it.topic + "-updated"
        })
    }
}

@Serializable
data class NoticeKeyword(val keyword: String, val topicPrefix: String)

@Serializable
data class NoticePreferences(
    val initialized: Boolean = false,
    val enabled: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault
    val updates: Boolean = false,
    val selected: Set<String> = emptySet(),
    val mine: Set<String> = emptySet(),
    val keywords: List<NoticeKeyword> = emptyList(),
    val customScope: Set<String>? = null,
    val renewed: Long = 0,
) {
    fun withDepartment(catalog: NoticeCatalog, ids: Set<String>): NoticePreferences {
        if (!initialized) return copy(
            initialized = true, mine = ids,
            selected = ids + catalog.categories.filter { it.defaultSubscribed }.map { it.topic },
        )
        if (mine == ids) return this
        val removed = mine - ids
        return copy(mine = ids, selected = selected - removed + (ids - mine),
            customScope = customScope?.let { scope ->
                if (scope.any { it in removed }) scope - removed + ids else scope
            })
    }

    fun scopeIds() = customScope ?: (selected.filterNot { it.startsWith("notice-kw-") }.toSet() + "kw")
    fun topics(catalog: NoticeCatalog): Set<String> = buildSet {
        if (!enabled) return@buildSet
        for (category in catalog.categories) if (category.topic in selected) {
            add(category.topic)
            if (updates) add(category.updatedTopic)
        }
        val scope = scopeIds()
        for (board in catalog.boards) {
            if (board.boardId in selected) board.topic?.let { add(it) }
            if (board.boardId in scope) keywords.forEach { add(it.topicPrefix + "-" + board.boardId) }
        }
    }
}

object NoticeLink {
    private val allowed = Regex("""https://(?:[a-zA-Z0-9-]+\.)*(?:kw\.ac\.kr|kwmedia\.info|kwuarchitecture\.com)/[^\s\\]*""")
    fun isArticle(url: String, fromNoticeList: Boolean): Boolean {
        if (!inApp(url, external = false)) return false
        val path = url.substringBefore('?').substringBefore('#')
        return fromNoticeList || path.endsWith("/notice.jsp")
    }

    fun inApp(url: String, external: Boolean): Boolean {
        if (external || !isAllowed(url)) return false
        val host = url.substringAfter("https://").substringBefore('/').lowercase()
        return (host == "kw.ac.kr" || host.endsWith(".kw.ac.kr")) && host != "klas.kw.ac.kr"
    }

    private fun isAllowed(url: String) =
        url.length <= 4096 && allowed.matches(url) && url.none(Char::isISOControl)

    fun validate(data: Map<String, String>): String? {
        if (data["v"] != "1" || data["event"] !in setOf("new", "updated") ||
            data["external"] !in setOf("true", "false") || "category" !in data ||
            listOf("title", "boardId", "noticeId").any { data[it].isNullOrBlank() }) return null
        return data["url"]?.takeIf(::isAllowed)
    }
}
