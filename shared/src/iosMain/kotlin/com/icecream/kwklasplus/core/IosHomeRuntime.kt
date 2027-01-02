package com.icecream.kwklasplus.core

import com.icecream.kwklasplus.core.academic.AcademicSubject
import com.icecream.kwklasplus.core.academic.AcademicTermDisplay
import com.icecream.kwklasplus.core.academic.AcademicTermKey
import com.icecream.kwklasplus.core.academic.AcademicTermSelector
import com.icecream.kwklasplus.core.academic.AcademicTermsResult
import com.icecream.kwklasplus.core.academic.DeadlinesResult
import com.icecream.kwklasplus.core.academic.DeadlinesWebCodec
import com.icecream.kwklasplus.core.academic.IosAcademicWidgets
import com.icecream.kwklasplus.core.academic.TimetableResult
import com.icecream.kwklasplus.core.academic.TimetableWebCodec
import com.icecream.kwklasplus.core.legacy.LegacyPreferenceKeys
import com.icecream.kwklasplus.core.network.KlasUserAgent
import com.icecream.kwklasplus.core.security.SecretValue
import com.icecream.kwklasplus.core.session.SessionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUUID
import com.icecream.kwklasplus.core.search.SearchBatch
import com.icecream.kwklasplus.core.search.SearchSnapshot

sealed interface HomeBootstrapResult {
    class Ready(
        val sessionToken: SecretValue,
        val yearHakgi: String,
        val yearHakgiListJoined: String,
        val timetableJson: String,
        val deadlineJson: String,
        val promptYearHakgiChange: Boolean,
    ) : HomeBootstrapResult

    class EmptyTerms(val sessionToken: SecretValue) : HomeBootstrapResult
    class SessionExpired(val requestToken: SecretValue?) : HomeBootstrapResult
    class Failure(val message: String) : HomeBootstrapResult
}

class IosHomeRuntime(
    private val dependencies: IosSharedDependencies,
    private val academicWidgets: IosAcademicWidgets? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
) {
    private var bootstrapRequestVersion=0L
    private var searchScope = NSUUID().UUIDString
    private var searchGeneration = 0L
    private var searchSnapshot: SearchSnapshot? = null
    fun searchDataJson(): String = (searchSnapshot?.takeIf { it.term == currentYearHakgi() }
        ?: SearchSnapshot(searchScope, currentYearHakgi(), searchGeneration, emptyList())).encode()
    fun canOpenSearchCourse(term: String, courseId: String): Boolean = term == currentYearHakgi() &&
        searchSnapshot?.let { it.term == term && it.batches.any { batch -> batch.courseId == courseId } } == true
    fun bootstrapHome(userAgent: String, onResult: (HomeBootstrapResult) -> Unit) {
        val request=++bootstrapRequestVersion
        scope.launch {
            val result=runBootstrap(userAgent,requestVersion=request)
            if(request==bootstrapRequestVersion)onResult(result)
        }
    }

    fun refreshHome(yearHakgi: String, userAgent: String, onResult: (HomeBootstrapResult) -> Unit) {
        val request=++bootstrapRequestVersion
        scope.launch {
            if(request!=bootstrapRequestVersion)return@launch
            dependencies.writeStringPreference(LegacyPreferenceKeys.YEAR_HAKGI, yearHakgi)
            val result=runBootstrap(userAgent, selectedYearHakgi = yearHakgi,requestVersion=request)
            if(request==bootstrapRequestVersion)onResult(result)
        }
    }

    fun saveYearHakgi(value: String) {
        dependencies.writeStringPreference(LegacyPreferenceKeys.YEAR_HAKGI, value)
    }

    fun currentTheme(): String =
        dependencies.stringPreference(LegacyPreferenceKeys.APP_THEME) ?: "system"

    fun saveTheme(value: String) {
        dependencies.writeStringPreference(LegacyPreferenceKeys.APP_THEME, value)
    }

    fun currentYearHakgi(): String =
        dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI).orEmpty()

    fun currentYearHakgiListJoined(): String =
        dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI_LIST).orEmpty()

    fun defaultAppLockSettingsJson(): String =
        dependencies.appLockStore.currentSettings().toLegacyJson()

    fun yearHakgiButtonText(value: String): String = AcademicTermDisplay.buttonText(value)

    private var foregroundVersion = 0L

    fun onForeground(userAgent: String, onSession: (SessionResult) -> Unit) {
        val version = ++foregroundVersion
        val request = bootstrapRequestVersion
        fun current() = version == foregroundVersion && request == bootstrapRequestVersion
        val demo = com.icecream.kwklasplus.core.demo.DemoSession.active
        if (!demo) com.icecream.kwklasplus.core.notification.IosReminderRuntime.foreground()
        scope.launch {
            val restored = dependencies.sessionCoordinator.restore()
            if (!current()) return@launch
            onSession(restored)
            academicWidgets?.refreshIdentity()
            if (demo || academicWidgets == null || restored !is SessionResult.Active) return@launch
            academicWidgets.syncCalendar(userAgent)
            if (!current()) return@launch
            val latest = dependencies.sessionCoordinator.restore()
            if (current() && latest is SessionResult.Active && latest.session.token != restored.session.token) {
                onSession(latest)
            }
        }
    }

    fun resolveHomeExpiry(requestToken: SecretValue?, confirmed: Boolean, onResult: (SessionResult) -> Unit) {
        val version = bootstrapRequestVersion
        scope.launch {
            val result = dependencies.sessionCoordinator.resolveHomeExpiry(requestToken, confirmed)
            if (version == bootstrapRequestVersion) onResult(result)
        }
    }

    fun requestCalendarSync(userAgent: String) {
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) return
        scope.launch { academicWidgets?.syncCalendar(userAgent) }
    }

    fun logout(onDone: () -> Unit) {
        feedRefreshJob?.cancel()
        searchSnapshot = null
        searchScope = NSUUID().UUIDString
        ++searchGeneration
        ++bootstrapRequestVersion
        ++feedRequestVersion
        if (com.icecream.kwklasplus.core.demo.DemoSession.active) {
            scope.launch {
                try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                        runCatching { com.icecream.kwklasplus.core.search.SearchAgentHandoff.clear() }
                    }
                } finally {
                    onDone()
                }
            }
            return
        }
        scope.launch {
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    runCatching { com.icecream.kwklasplus.core.search.SearchAgentHandoff.clear() }
                    runCatching { com.icecream.kwklasplus.core.notification.IosReminderRuntime.clear() }
                    runCatching { academicWidgets?.clear() }
                    runCatching { dependencies.sessionCoordinator.expire() }
                    runCatching { dependencies.credentialStore.clear() }
                    runCatching { dependencies.libraryService.clearAll() }
                    runCatching { dependencies.clearNonSecretPreferences() }
                }
            } finally {
                onDone()
            }
        }
    }

    private suspend fun runBootstrap(
        userAgent: String,
        selectedYearHakgi: String? = null,
        requestVersion: Long,
    ): HomeBootstrapResult {
        val selectedAccount=dependencies.stringPreference(LegacyPreferenceKeys.KW_ID)
        val session = when (val restored = dependencies.sessionCoordinator.restore()) {
            is SessionResult.Active -> restored.session.token
            SessionResult.Expired, SessionResult.Missing -> return HomeBootstrapResult.SessionExpired(null)
            is SessionResult.Failed -> return HomeBootstrapResult.Failure("세션을 확인하지 못했습니다.")
        }
        val agent = runCatching { KlasUserAgent.fromPlatform(userAgent) }.getOrElse {
            return HomeBootstrapResult.Failure("수강과목 정보를 불러오지 못했습니다. 잠시 후 다시 시도해주세요.")
        }
        val savedYearHakgi = selectedYearHakgi ?: dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI)
        return when (val termsResult = dependencies.academicRepository.fetchSelectedTerm(session, agent, savedYearHakgi)) {
            is AcademicTermsResult.Selected -> {
                if(requestVersion!=bootstrapRequestVersion || selectedAccount!=dependencies.stringPreference(LegacyPreferenceKeys.KW_ID))return HomeBootstrapResult.Failure("새 요청으로 대체되었습니다.")
                val savedList = dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI_LIST)
                val joined = termsResult.availableTerms.joinToString("&")
                val selection = termsResult.selection ?: return HomeBootstrapResult.EmptyTerms(session)
                val yearHakgi = selection.term.value
                dependencies.writeStringPreference(LegacyPreferenceKeys.YEAR_HAKGI_LIST, joined)
                dependencies.writeStringPreference(LegacyPreferenceKeys.YEAR_HAKGI, yearHakgi)
                academicWidgets?.refreshIdentity()
                val promptChange = AcademicTermSelector.hasNewTerm(savedList, termsResult.availableTerms)
                val (timetableJson, deadlineJson) = coroutineScope {
                    val timetable = async {
                        fetchTimetable(session, agent, yearHakgi) {
                            requestVersion == bootstrapRequestVersion &&
                                selectedAccount == dependencies.stringPreference(LegacyPreferenceKeys.KW_ID)
                        }
                    }
                    val deadlines = async {
                        fetchDeadlines(session, agent, yearHakgi, selection.term.subjects) {
                            requestVersion == bootstrapRequestVersion
                        }
                    }
                    timetable.await() to deadlines.await()
                }
                if(requestVersion!=bootstrapRequestVersion || selectedAccount!=dependencies.stringPreference(LegacyPreferenceKeys.KW_ID) || yearHakgi!=dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI))return HomeBootstrapResult.Failure("새 요청으로 대체되었습니다.")
                if (timetableJson == SESSION_EXPIRED || deadlineJson.first == "SESSION_EXPIRED") {
                    return HomeBootstrapResult.SessionExpired(session)
                }
                scope.launch { academicWidgets?.syncCalendar(userAgent) }
                HomeBootstrapResult.Ready(
                    sessionToken = session,
                    yearHakgi = yearHakgi,
                    yearHakgiListJoined = joined,
                    timetableJson = timetableJson,
                    deadlineJson = deadlineJson.second,
                    promptYearHakgiChange = promptChange,
                )
            }
            AcademicTermsResult.SessionExpired -> HomeBootstrapResult.SessionExpired(session)
            else -> HomeBootstrapResult.Failure("수강과목 정보를 불러오지 못했습니다. 잠시 후 다시 시도해주세요.")
        }
    }

    private suspend fun fetchTimetable(
        session: SecretValue,
        userAgent: KlasUserAgent,
        yearHakgi: String,
        isCurrent: () -> Boolean,
    ): String {
        val term = AcademicTermKey.parse(yearHakgi) ?: return ""
        return when (
            val result = dependencies.timetableRepository.fetch(
                session,
                userAgent,
                term.year,
                term.semester,
            )
        ) {
            is TimetableResult.Success -> {
                if (isCurrent()) academicWidgets?.recordTimetable(yearHakgi, result.entriesBySubject.values.flatten())
                TimetableWebCodec().encode(result.entriesBySubject)
            }
            TimetableResult.SessionExpired -> SESSION_EXPIRED
            else -> ""
        }
    }

    private suspend fun fetchDeadlines(
        session: SecretValue,
        userAgent: KlasUserAgent,
        yearHakgi: String,
        subjects: List<AcademicSubject>,
        isCurrent: () -> Boolean,
    ): Pair<String, String> {
        val account=dependencies.stringPreference(LegacyPreferenceKeys.KW_ID)
        val ticket=runCatching { com.icecream.kwklasplus.core.notification.IosReminderRuntime.beginDeadlineRefresh() }.getOrNull()
        val generation = ++searchGeneration
        val batches = mutableListOf<SearchBatch>()
        val workTicket = dependencies.academicQueries?.beginWork()
        val result=dependencies.deadlineRepository.fetch(session,userAgent,yearHakgi,subjects) { batches.add(it) }
        if (!isCurrent() || generation != searchGeneration || account != dependencies.stringPreference(LegacyPreferenceKeys.KW_ID) || yearHakgi != dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI)) return "FAILED" to ""
        if (generation == searchGeneration) searchSnapshot = SearchSnapshot(searchScope, yearHakgi, generation, batches)
        runCatching { com.icecream.kwklasplus.core.notification.IosReminderRuntime.acceptHomeDeadlines(ticket,result) }
        dependencies.academicQueries?.recordWork(workTicket, result, yearHakgi, subjects.size)
        when (result) {
            is DeadlinesResult.Success -> academicWidgets?.recordDeadlines(yearHakgi, result.widgetDeadlines)
            is DeadlinesResult.PartialSuccess -> if (result.widgetDeadlines.isNotEmpty()) {
                academicWidgets?.recordDeadlines(yearHakgi, result.widgetDeadlines)
            }
            else -> Unit
        }
        val codec = DeadlinesWebCodec()
        return when(result) {
            is DeadlinesResult.Success -> "READY" to codec.encode(result.subjects)
            is DeadlinesResult.PartialSuccess -> "PARTIAL" to codec.encodePartial(result.subjects)
            DeadlinesResult.SessionExpired -> "SESSION_EXPIRED" to ""
            else -> "FAILED" to ""
        }
    }
    private var feedRequestVersion=0L
    private var feedRefreshJob: Job? = null
    fun refreshFeed(
        yearHakgi: String,
        userAgent: String,
        onSession: (SecretValue) -> Unit,
        onResult: (String, String, SecretValue?) -> Unit,
    ) {
        val version=++feedRequestVersion
        val account=dependencies.stringPreference(LegacyPreferenceKeys.KW_ID)
        fun isCurrent() = version == feedRequestVersion &&
            account == dependencies.stringPreference(LegacyPreferenceKeys.KW_ID) &&
            yearHakgi == dependencies.stringPreference(LegacyPreferenceKeys.YEAR_HAKGI)
        feedRefreshJob?.cancel()
        feedRefreshJob = scope.launch {
            val restored = dependencies.sessionCoordinator.restore()
            if (!isCurrent()) return@launch
            if (restored !is SessionResult.Active) {
                onResult(if (restored is SessionResult.Failed) "FAILED" else "SESSION_EXPIRED", "", null)
                return@launch
            }
            onSession(restored.session.token)
            val agent = runCatching { KlasUserAgent.fromPlatform(userAgent) }.getOrElse {
                onResult("FAILED", "", restored.session.token)
                return@launch
            }
            val terms = dependencies.academicRepository.fetchSelectedTerm(restored.session.token, agent, yearHakgi, allowFallback = false)
            if (!isCurrent()) return@launch
            val subjects = (terms as? AcademicTermsResult.Selected)?.selection?.term?.subjects
            val (status, json) = when {
                terms == AcademicTermsResult.SessionExpired -> "SESSION_EXPIRED" to ""
                subjects == null -> "FAILED" to ""
                else -> fetchDeadlines(restored.session.token, agent, yearHakgi, subjects, ::isCurrent)
            }
            if (isCurrent()) onResult(status, json, restored.session.token)
        }
    }

    companion object {
        private const val SESSION_EXPIRED = "__SESSION_EXPIRED__"

        fun createDefault(): IosHomeRuntime = IosHomeRuntime(IosSharedDependencies())

        fun create(defaults: NSUserDefaults): IosHomeRuntime =
            IosHomeRuntime(IosSharedDependencies.create(defaults = defaults))

        fun create(dependencies: IosSharedDependencies): IosHomeRuntime =
            IosHomeRuntime(dependencies)

        fun create(
            dependencies: IosSharedDependencies,
            academicWidgets: IosAcademicWidgets,
        ): IosHomeRuntime = IosHomeRuntime(dependencies, academicWidgets)
    }
}
