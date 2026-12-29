package com.icecream.kwklasplus.core.bridge

import com.icecream.kwklasplus.core.network.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import com.icecream.kwklasplus.core.security.SecretValue
import kotlin.time.TimeSource
import kotlin.time.Duration.Companion.seconds

class KlasApiBridgeHandler(
    private val api: KlasApiCore,
    private val fallback: BridgeCommandHandler,
    private val markNow: () -> kotlin.time.TimeMark = { TimeSource.Monotonic.markNow() },
) : ResettableBridgeCommandHandler {
    private data class BufferedResponse(
        val chunks: List<String>, val session: SecretValue, val context: String?, val created: kotlin.time.TimeMark,
    )

    private class State(
        val jobs: Map<String, Job> = emptyMap(),
        val mutations: Map<String, kotlin.time.TimeMark> = emptyMap(),
        val responses: Map<String, BufferedResponse> = emptyMap(),
    )

    private val state = kotlinx.coroutines.flow.MutableStateFlow(State())

    override fun reset() {
        val active = state.getAndUpdate { State() }
        active.jobs.values.forEach { it.cancel() }
    }

    override suspend fun handle(command: ValidatedBridgeCommand): BridgeHandlerResult {
        if (command.method.name !in KlasApiContract.methods) return fallback.handle(command)
        state.update { current ->
            State(
                current.jobs,
                current.mutations.filterValues { it.elapsedNow() <= 120.seconds },
                current.responses.filterValues { it.created.elapsedNow() <= 30.seconds },
            )
        }
        val args = command.arguments.map { (it as BridgeValue.Text).value }
        val id = args[0]
        if (!id.matches(Regex("[A-Za-z0-9_-]{1,128}"))) return failure("INVALID_REQUEST_ID")
        when (command.method.name) {
            "cancelKlasApi" -> {
                val previous = state.getAndUpdate { State(it.jobs - id, it.mutations, it.responses - id) }
                previous.jobs[id]?.cancel()
                return BridgeHandlerResult.Success()
            }
            "readKlasApiChunk" -> {
                val response = state.value.responses[id] ?: return failure("RESPONSE_EXPIRED")
                val error = when {
                    api.currentSession() != response.session -> "STALE_SESSION"
                    api.currentContext() != response.context -> "STALE_CONTEXT"
                    else -> null
                }
                val index = args[1].toIntOrNull() ?: return failure("INVALID_CHUNK")
                val chunk = response.chunks.getOrNull(index) ?: return failure("INVALID_CHUNK")
                val previous = state.getAndUpdate {
                    if (it.responses[id] === response && (error != null || index == response.chunks.lastIndex)) {
                        State(it.jobs, it.mutations, it.responses - id)
                    } else it
                }
                if (previous.responses[id] !== response) return failure("RESPONSE_EXPIRED")
                if (error != null) return failure(error)
                return BridgeHandlerResult.Success(BridgeValue.Text(chunk))
            }
        }
        val job = currentCoroutineContext().job
        val mutation = KlasApiContract.isMutation(args[1])
        while (true) {
            val current = state.value
            if (id in current.mutations) return failure("DUPLICATE_REQUEST")
            if (current.jobs.size + current.responses.size >= 16 || id in current.jobs || id in current.responses) return failure("BUSY")
            if (mutation && current.mutations.size >= 128) return failure("BUSY")
            val next = State(current.jobs + (id to job),
                if (mutation) current.mutations + (id to markNow()) else current.mutations, current.responses)
            if (state.compareAndSet(current, next)) break
        }
        try {
            return when (val result = api.request(args[1], args[2])) {
                is KlasApiResult.Failure -> failure(result.code, result.status)
                is KlasApiResult.Success -> {
                    job.ensureActive()
                    // JSON 에스케이프와 UTF-8 확장 뒤에도 메시지 크기를 제한한다.
                    val chunks = mutableListOf<String>()
                    var start = 0
                    while (start < result.body.length) {
                        var end = minOf(start + 6 * 1024, result.body.length)
                        if (end < result.body.length && result.body[end - 1].isHighSurrogate() && result.body[end].isLowSurrogate()) end--
                        chunks.add(result.body.substring(start, end))
                        start = end
                    }
                    val response = BufferedResponse(chunks, result.session, result.context, markNow())
                    while (true) {
                        val current = state.value
                        if (current.jobs[id] !== job) return failure("RESPONSE_EXPIRED")
                        val buffered = current.responses.values.sumOf { it.chunks.sumOf { chunk -> chunk.length.toLong() } }
                        if (buffered + result.body.length > 8 * 1024 * 1024) return failure("BUSY")
                        val next = State(current.jobs - id, current.mutations, current.responses + (id to response))
                        if (state.compareAndSet(current, next)) break
                    }
                    BridgeHandlerResult.Success(BridgeValue.ObjectValue(mapOf(
                        "responseId" to BridgeValue.Text(id),
                        "chunkCount" to BridgeValue.NumberValue(chunks.size.toDouble()),
                    )))
                }
            }
        } finally {
            state.update { if (it.jobs[id] === job) State(it.jobs - id, it.mutations, it.responses) else it }
        }
    }

    private fun failure(code: String, status: Int? = null) = BridgeHandlerResult.Success(
        BridgeValue.ObjectValue(mapOf(
            "error" to BridgeValue.Text(code),
            "status" to (status?.let { BridgeValue.NumberValue(it.toDouble()) } ?: BridgeValue.Null),
        )),
    )
}
