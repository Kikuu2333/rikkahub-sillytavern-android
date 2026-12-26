package me.rerere.rikkahub.service

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.finishReasoning
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.st.runtime.MessageChange
import me.rerere.rikkahub.data.st.runtime.MessageFlush
import me.rerere.rikkahub.data.st.runtime.TavernReceipts
import me.rerere.rikkahub.data.st.runtime.preserveMessageData
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.uuid.Uuid

private const val IDLE_TIMEOUT_MS = 5_000L

private const val TAG = "ConversationSession"

class ConversationSession(
    val id: Uuid,
    initial: Conversation,
    private val scope: CoroutineScope,
    private val onIdle: (Uuid) -> Unit,
    private val onGenerationFinished: (Uuid, Throwable?) -> Unit = { _, _ -> },
    /**
     * 初始内容是否可信：false 表示 session 由空 Conversation 兜底建起，
     * state 不代表数据库真实内容，任何保存都被拒绝，直到 rehydrate 恢复。
     */
    @Volatile
    var contentTrusted: Boolean = true,
) {
    // 会话状态
    private val _state = MutableStateFlow(initial)
    val state: StateFlow<Conversation> = _state.asStateFlow()
    private val initializationMutex = Mutex()
    private val metadataMutex = Mutex()
    @Volatile
    private var initialized = false
    val messageQueue = MessageQueue()

    // 会话保存互斥锁：后台触发源与用户操作并发"读-改-存"同一会话时序列化保存动作。
    val saveMutex = Mutex()
    // Only initialized loads, accepted background notifications, and successful local commits
    // advance this fence. Streaming and bridge changes may legitimately lead the durable state.
    @Volatile
    internal var committedStamp: String? = initial.loadedHistoryStamp
        private set

    @Synchronized
    internal fun recordCommit(expected: String?, stamp: String) {
        // A notification for a newer commit may already have advanced the session.
        if (committedStamp == expected) committedStamp = stamp
    }

    @Synchronized
    internal fun acceptAppend(saved: Conversation) {
        val current = state.value
        if (rescuing || !contentTrusted || current.historyOwner != id || saved.id != id || saved.historyOwner != id ||
            saved.loadedHistoryStamp == null || saved.rescueEpoch != current.rescueEpoch ||
            saved.messageNodes.size <= current.messageNodes.size ||
            saved.messageNodes.subList(0, current.messageNodes.size) != current.messageNodes
        ) return
        _state.value = current.copy(
            messageNodes = saved.messageNodes, updateAt = saved.updateAt,
            messageEpoch = current.messageEpoch + 1,
        )
        committedStamp = saved.loadedHistoryStamp
    }

    internal val pendingInjections = me.rerere.rikkahub.data.st.runtime.PendingInjections()
    internal val messageFlush = MessageFlush()
    internal val eventReceipts = TavernReceipts()
    // Index hints are never authoritative. Validate both node and message UUIDs on use.
    internal val variableNodes = mutableMapOf<Uuid, Int>()

    internal val pendingDeletes = mutableSetOf<Uuid>()

    @Synchronized
    internal fun publishMessageChange(change: MessageChange) {
        val current = state.value
        require(change.conversation.id == id && change.conversation.messageEpoch == current.messageEpoch)
        pendingDeletes += change.deleted
        change.nodes.forEach { variableNodes.putIfAbsent(it, -1) }
        val expanded = current.messageNodes.firstOrNull()?.currentMessage?.pendingGreetingNode != null &&
            change.conversation.messageNodes.firstOrNull()?.messages?.size != 1
        val next = change.conversation.preserveMessageData(current, variableNodes)
        _state.value = if (change.content || expanded) next.copy(messageEpoch = current.messageEpoch + 1) else next
        initialized = true
    }

    // 页面切换和 SSE 重连只加载一次；活跃 session 的内存状态始终优先。
    suspend fun initialize(load: suspend () -> Conversation) {
        initializationMutex.withLock {
            if (initialized) return
            val conversation = load()
            synchronized(this) {
                // 加载挂起期间可能已经通过保存或编辑写入了更新的状态。
                if (!initialized) {
                    updateConversation(conversation)
                    committedStamp = conversation.loadedHistoryStamp
                }
            }
        }
    }

    @Volatile
    internal var rescuing = false
        private set

    @Synchronized
    internal fun beginRescue(): Boolean {
        if (rescuing || activeJobs.isNotEmpty() || messageQueue.state.value.messages.isNotEmpty() ||
            messageFlush.hasWork() || pendingDeletes.isNotEmpty() || eventReceipts.snapshot().isNotEmpty()
        ) return false
        rescuing = true
        return true
    }

    @Synchronized
    internal fun finishRescue(saved: Conversation?) {
        try {
            if (saved != null) {
                require(saved.id == id && saved.historyOwner == id)
                rejectIncompleteHistory()
                rehydrate(saved)
                initialized = true
            }
        } finally {
            rescuing = false
        }
    }

    // Do not release receipts from a failed write on a later successful save.
    @Synchronized
    internal fun rejectIncompleteHistory() {
        contentTrusted = false
        eventReceipts.discardUncommitted()
        variableNodes.clear()
        pendingDeletes.clear()
    }

    /** 用数据库里的真实内容重新填充，并恢复可信标记。 */
    @Synchronized
    fun rehydrate(conversation: Conversation) {
        if (contentTrusted || conversation.id != id || conversation.historyOwner != id) return
        _state.value = conversation.copy(messageEpoch = state.value.messageEpoch + 1)
        committedStamp = conversation.loadedHistoryStamp
        contentTrusted = true
    }

    fun updateConversation(conversation: Conversation) {
        publishSavedConversation(conversation, allowShrink = false)
    }

    private fun materializeGreeting(conversation: Conversation): Conversation {
        val first = conversation.messageNodes.firstOrNull()
        return if (first != null && first.messages.size > 1 && first.messages.first().pendingGreetingNode != null) {
            val branches = first.messages.map { it.copy(pendingGreetingNode = null) }
            conversation.copy(messageNodes = listOf(first.copy(messages = branches)) + conversation.messageNodes.drop(1))
        } else conversation
    }

    // Called with saveMutex held. No state or variable hint is published while Room can still fail.
    internal fun prepareEdit(
        expected: Conversation,
        nodes: Set<Uuid>,
        checkpoints: List<MessageNode> = emptyList(),
        change: (Conversation) -> Conversation,
    ): NativeEdit {
        // Capture the receipt boundary with the immutable snapshot. Do not serialize HTML
        // or invoke the edit twice under the monitor. reserveCommit rechecks after Room I/O.
        val (before, receipts) = synchronized(this) {
            val live = state.value
            check(contentTrusted && !rescuing && expected.id == id && expected.rescueEpoch == live.rescueEpoch)
            live to eventReceipts.snapshot()
        }
        val saved = materializeGreeting(change(before))
        check(saved.id == id && saved.rescueEpoch == before.rescueEpoch && saved.messageEpoch == before.messageEpoch)
        val edit = NativeEdit(before, saved, nodes, receipts, checkpoints)
        synchronized(this) {
            check(contentTrusted && !rescuing && edit.compatible(state.value)) { "Concurrent edit during preparation" }
        }
        return edit
    }

    // GenerationMessageTargets mutates its slot map. Consume each chunk exactly once, against
    // the winning snapshot. Only the narrow commit → publication interval waits for saveMutex.
    internal suspend fun publishChunk(
        targets: GenerationMessageTargets,
        messages: List<UIMessage>,
        valid: (() -> Boolean)? = null,
    ) {
        fun publish() {
            // A queued preview may have lost its attachment while waiting for an edit.
            // Completed steps still use the separate cancellation handoff below.
            if (valid?.invoke() == false) throw CancellationException("Expired slash preview")
            updateConversation(targets.merge(state.value, messages))
        }
        synchronized(this) {
            if (committing == null) return publish()
        }
        saveMutex.withLock { synchronized(this) { publish() } }
    }

    // Called only after the flow producer and collector have stopped. Never replay
    // history, run transformations again, or synthesize a successful generation event.
    internal suspend fun recoverFinishedStep(
        targets: GenerationMessageTargets,
        owner: Job? = getJob(),
    ): Boolean = saveMutex.withLock {
        synchronized(this) {
            if (!canFinish(owner)) return@synchronized false
            val restored = targets.recover(state.value) ?: return@synchronized false
            publishSavedConversation(restored, allowShrink = false)
        }
    }

    // Guard the interval between the final validation inside Room and publication. A bridge
    // write to a disappearing UUID must not be accepted and subsequently acknowledged as saved.
    private var committing: NativeEdit? = null

    @Synchronized
    internal fun reserveCommit(edit: NativeEdit): Boolean {
        if (rescuing || committing != null || !edit.compatible(state.value)) return false
        committing = edit
        return true
    }

    @Synchronized
    internal fun acceptsDuringCommit(next: Conversation) = committing?.compatible(next) != false

    @Synchronized
    internal fun releaseCommit(edit: NativeEdit) {
        if (committing === edit) committing = null
    }

    @Synchronized
    internal fun publishEdit(edit: NativeEdit): Boolean {
        val live = state.value
        if (!contentTrusted || rescuing || live.id != edit.before.id || live.rescueEpoch != edit.before.rescueEpoch) return false
        val next = materializeGreeting(edit.merge(live)).preserveMessageData(live, variableNodes)
        _state.value = next.copy(messageEpoch = live.messageEpoch + 1)
        initialized = true
        return true
    }

    // Native edits are based on the active snapshot. Fence late completions after
    // a deliberate deletion so a pre-deletion list cannot resurrect its targets.
    @Synchronized
    internal fun publishSavedConversation(
        snapshot: Conversation,
        allowShrink: Boolean,
        change: ((Conversation) -> Conversation)? = null,
    ): Boolean {
        require(snapshot.id == id)
        val latest = state.value
        // Only a named local intent may be re-evaluated against a newer epoch.
        val conversation = change?.invoke(latest) ?: snapshot
        require(conversation.id == id)
        if (rescuing || conversation.rescueEpoch < latest.rescueEpoch ||
            conversation.messageEpoch != latest.messageEpoch
        ) return false
        val current = materializeGreeting(conversation)
        val merged = current.preserveMessageData(latest, variableNodes)
        _state.value = if (allowShrink && latest.messageNodes !== conversation.messageNodes) {
            merged.copy(messageEpoch = latest.messageEpoch + 1)
        } else merged
        initialized = true
        return true
    }

    // 未初始化时只改内存不置初始化标记，否则 initialize 整段跳过、开场白插不进来
    fun updateDraftState(transform: (Conversation) -> Conversation) {
        synchronized(this) {
            if (initialized) updateConversation(transform(_state.value))
            else _state.value = transform(_state.value)
        }
    }

    // 元数据先应用到最新内存状态；落库只更新对应列，不能用旧消息快照覆盖流式输出。
    internal suspend fun updateMetadata(
        update: (Conversation) -> Conversation,
        persist: suspend (Conversation) -> Unit,
    ) {
        metadataMutex.withLock {
            val updated = synchronized(this) {
                update(state.value).also(::updateConversation)
            }
            persist(updated)
        }
    }

    // 失败和取消也必须保存已收到的内容，且保存完成前不能释放生成任务。
    suspend fun finishGeneration(save: suspend (Conversation) -> Unit): Conversation =
        withContext(NonCancellable) {
            val current = state.value
            val conversation = current.copy(
                messageNodes = current.messageNodes.map { node ->
                    node.copy(messages = node.messages.map { it.finishReasoning() })
                },
                updateAt = Instant.now(),
            )
            updateConversation(conversation)
            save(conversation)
            conversation
        }

    // 从队列取出到写入会话历史之间，附件仍需作为有效引用保留。
    @Volatile
    var submittingMessage: QueuedMessage? = null
        internal set

    // 原子引用计数
    private val refCount = AtomicInteger(0)

    // 处理状态（如 OCR 识别中）
    val processingStatus = MutableStateFlow<String?>(null)

    // 生成任务（内聚在 session 中）
    private val _generationJob = MutableStateFlow<Job?>(null)
    private val activeJobs = mutableSetOf<Job>()
    val generationJob: StateFlow<Job?> = _generationJob.asStateFlow()
    val isGenerating: Boolean get() = _generationJob.value?.isActive == true
    val isInUse: Boolean
        get() = refCount.get() > 0 || _generationJob.value != null ||
                messageQueue.state.value.messages.isNotEmpty()

    // 空闲检查任务
    private var idleCheckJob: Job? = null

    fun acquire(): Int = refCount.incrementAndGet().also {
        cancelIdleCheck()
    }

    fun release(): Int = refCount.decrementAndGet().also {
        if (it <= 0) scheduleIdleCheck()
    }

    // Only an explicitly serialized replacement lends its predecessor the right
    // to finish. A normal setJob, cleanup, or completion revokes that grant.
    private var draining: Job? = null

    @Synchronized
    internal fun canFinish(owner: Job?): Boolean =
        !rescuing && contentTrusted && (owner === getJob() ||
            (owner != null && owner === draining && getJob() != null && owner in activeJobs))

    @Synchronized
    internal fun replaceGeneration(launchLazy: (suspend () -> Unit) -> Job, block: suspend () -> Unit) {
        val previous = getJob()
        val writer = draining ?: previous
        val next = launchLazy {
            // A queued replacement may be cancelled before its body runs. Its
            // completion alone then says nothing about the original writer.
            if (previous != null) withContext(NonCancellable) {
                previous.join()
                if (writer !== previous) writer?.join()
            }
            currentCoroutineContext().ensureActive()
            block()
        }
        check(!next.isActive) { "Replacement must start lazily" }
        installJob(next, cancelPrevious = true, predecessor = writer)
    }

    @Synchronized
    fun setJob(job: Job?, cancelPrevious: Boolean = true) {
        installJob(job, cancelPrevious, predecessor = null)
    }

    private fun installJob(job: Job?, cancelPrevious: Boolean, predecessor: Job?) {
        if (rescuing && job != null) {
            job.cancel()
            return
        }
        val previous = _generationJob.value
        draining = predecessor
        _generationJob.value = job
        if (cancelPrevious) previous?.cancel()
        if (job != null) activeJobs.add(job)
        job?.invokeOnCompletion { cause ->
            synchronized(this) {
                activeJobs.remove(job)
                if (draining === job) draining = null
                // Also propagate cancellation when a queued coroutine never entered its body.
                if (!cancelPrevious && cause is CancellationException) previous?.cancel()
                // A replaced job must not clear or advance its successor.
                if (_generationJob.compareAndSet(job, draining)) {
                    // A cancelled waiter never took over. Keep the session busy
                    // until the writer completes its own cancellation callback.
                    if (draining != null) {
                        draining = null
                        return@synchronized
                    }
                    onGenerationFinished(id, cause)
                    if (refCount.get() <= 0) scheduleIdleCheck()
                }
            }
        }
        job?.start()
    }

    @Synchronized
    internal fun startCommand(owner: CoroutineScope, block: suspend () -> Unit): Deferred<Unit> {
        check(!rescuing && getJob()?.isCompleted != false) { "Conversation busy" }
        val receipt = owner.async(start = CoroutineStart.LAZY) { block() }
        setJob(receipt, cancelPrevious = false)
        return receipt
    }

    fun getJob(): Job? = _generationJob.value

    @Synchronized
    fun cancelJobs(): List<Job> = activeJobs.toList().also { jobs ->
        // Cancel waiters first so a predecessor finishing cannot start the next approval.
        jobs.asReversed().forEach { it.cancel() }
    }

    private fun scheduleIdleCheck() {
        idleCheckJob?.cancel()
        idleCheckJob = scope.launch {
            delay(IDLE_TIMEOUT_MS)
            if (refCount.get() <= 0 && !isGenerating) {
                onIdle(id)
            }
        }
    }

    private fun cancelIdleCheck() {
        idleCheckJob?.cancel()
        idleCheckJob = null
    }

    @Synchronized
    fun cleanup() {
        pendingInjections.clear()
        draining = null
        _generationJob.value = null
        cancelJobs()
        idleCheckJob?.cancel()
        idleCheckJob = null
    }
}

/** Serialize approval saves without cancelling earlier decisions; stopping cancels the whole chain. */
internal suspend fun afterPreviousGeneration(previous: Job?, block: suspend () -> Unit) {
    try {
        previous?.join()
        block()
    } catch (e: CancellationException) {
        previous?.cancel()
        withContext(NonCancellable) { previous?.join() }
        throw e
    }
}

// Slot numbers belong to the generator's starting snapshot, not to the current list.
// Once a branch disappears, later chunks may not recreate it.
internal class GenerationMessageTargets(initial: Conversation) {
    private val slots = initial.messageNodes.map { it.id }.toMutableList()
    private val known = initial.messageNodes.flatMap { it.messages }.mapTo(mutableSetOf()) { it.id }

    private val source = initial.id
    private val epoch = initial.rescueEpoch
    private val history = initial.messageEpoch
    private val pendingStep = java.util.concurrent.atomic.AtomicReference<List<UIMessage>?>()
    private var accepted: UIMessage? = null
    private var acceptedFinish = false

    fun needsFlush(live: Conversation): Boolean {
        val last = accepted ?: return false
        return acceptedFinish && live.id == source && live.rescueEpoch == epoch &&
            live.messageNodes.any { node -> node.messages.any { it.id == last.id && it.parts == last.parts } }
    }

    // Producer records completion, collector acknowledges by list identity. A later tool step contains
    // all earlier completed parts, so there is at most one outstanding snapshot.
    fun finishedStep(messages: List<UIMessage>) { pendingStep.set(messages) }

    fun recover(live: Conversation): Conversation? {
        val step = pendingStep.get() ?: return null
        if (live.id != source || live.rescueEpoch != epoch) return null
        val tail = step.last()
        val last = accepted
        if (last?.id == tail.id) {
            val target = slots.getOrNull(step.lastIndex) ?: return null
            val branch = live.messageNodes.firstOrNull { it.id == target }?.messages?.firstOrNull { it.id == last.id }
            if (branch?.parts != last.parts) return null
        } else if (live.messageEpoch != history || live.messageNodes.map { it.id } != slots) return null
        return merge(live, step, tailOnly = true)
    }

    fun merge(latest: Conversation, chunk: List<UIMessage>): Conversation =
        merge(latest, chunk, tailOnly = false)

    private fun merge(latest: Conversation, chunk: List<UIMessage>, tailOnly: Boolean): Conversation {
        val nodes = latest.messageNodes.toMutableList()
        val positions by lazy { nodes.indices.associateBy { nodes[it].id } }
        chunk.forEachIndexed { slot, incoming ->
            if (tailOnly && slot != chunk.lastIndex) return@forEachIndexed
            val newBranch = known.add(incoming.id)
            if (slot == slots.size) {
                val node = MessageNode(messages = listOf(incoming))
                slots.add(node.id)
                if (newBranch) nodes.add(node)
                return@forEachIndexed
            }
            val id = slots[slot]
            val index = if (nodes.getOrNull(slot)?.id == id) slot else positions[id] ?: return@forEachIndexed
            val node = nodes[index]
            val branch = node.messages.indexOfFirst { it.id == incoming.id }
            if (branch >= 0) {
                val old = node.messages[branch]
                if (old === incoming) return@forEachIndexed
                val updated = incoming.copy(
                    mvuData = old.mvuData,
                    mvuRevision = old.mvuRevision,
                    pendingGreetingNode = old.pendingGreetingNode,
                )
                if (updated != old) nodes[index] = node.copy(messages = node.messages.toMutableList().apply {
                    this[branch] = updated
                })
            } else if (newBranch) {
                nodes[index] = node.copy(messages = node.messages + incoming, selectIndex = node.messages.size)
            }
        }
        // A tool-progress frame can follow a completed model step. It still
        // contains that step and must be flushed on cancellation.
        val tail = chunk.lastOrNull()
        acceptedFinish = pendingStep.compareAndSet(chunk, null) ||
            (acceptedFinish && tail?.id == accepted?.id)
        accepted = tail
        return latest.copy(messageNodes = nodes)
    }
}

/** One native delete, selection or edit. Editing creates a UUID exactly once, before I/O. */
internal class NativeEdit(
    val before: Conversation,
    val saved: Conversation,
    targets: Set<Uuid>,
    val receipts: List<() -> Unit>,
    private val checkpoints: List<MessageNode>,
) {
    private val old = before.messageNodes.filter { it.id in targets }.associateBy { it.id }
    private val byId = saved.messageNodes.filter { it.id in targets }.associateBy { it.id }

    private val inserts = saved.messageNodes.withIndex().filter { it.value.id in byId && it.value.id !in old }

    // Conflicting structural edits or changes to a branch being removed abort the open transaction.
    fun compatible(live: Conversation): Boolean {
        if (live.id != before.id || live.rescueEpoch != before.rescueEpoch) return false
        if (live === before) return true
        if (inserts.isNotEmpty() && live.messageNodes.map { it.id } != before.messageNodes.map { it.id }) return false
        val current = live.messageNodes.filter { it.id in old }.associateBy { it.id }
        return old.all { (id, prior) ->
            val node = current[id] ?: return@all false
            val kept = byId[id]?.messages.orEmpty().mapTo(hashSetOf()) { it.id }
            prior.messages.map { it.id } == node.messages.map { it.id } &&
                prior.selectIndex == node.selectIndex && prior.messages.zip(node.messages).all { (a, b) ->
                    a == b || (a.id in kept && a.parts == b.parts)
                }
        }
    }

    // After COMMIT the renderer or F03 may already have published a newer revision.
    // Apply only the committed UUID delta, retaining unrelated nodes, fields and live order.
    fun merge(live: Conversation): Conversation {
        if (live === before) return saved
        val nodes = live.messageNodes.mapNotNull { node ->
            val prior = old[node.id] ?: return@mapNotNull node
            val next = byId[node.id]
            val original = prior.messages.associateBy { it.id }
            val committed = next?.messages.orEmpty().associateBy { it.id }
            val messages = node.messages.mapNotNull branch@{ message ->
                val was = original[message.id] ?: return@branch message
                val now = committed[message.id] ?: return@branch null
                when {
                    message == was -> now
                    now.parts != was.parts && message.parts == was.parts -> message.copy(parts = now.parts)
                    else -> message
                }
            } + committed.values.filter { it.id !in original && node.messages.none { m -> m.id == it.id } }
            if (messages.isEmpty()) return@mapNotNull null
            val selected = if (node.currentMessage.id == prior.currentMessage.id) next?.currentMessage?.id
                else node.currentMessage.id
            node.copy(messages = messages, selectIndex = messages.indexOfFirst { it.id == selected }
                .takeIf { it >= 0 } ?: node.selectIndex.coerceAtMost(messages.lastIndex))
        }
        return live.copy(
            messageNodes = checkpoints + if (inserts.isEmpty()) nodes else nodes.toMutableList().apply {
                for ((index, node) in inserts) add(index, node)
            },
            chatSuggestions = if (live.chatSuggestions == before.chatSuggestions) saved.chatSuggestions else live.chatSuggestions,
            config = live.config ?: saved.config,
            historyOwner = saved.historyOwner,
            speakerMap = live.speakerMap - (old.keys - nodes.map { it.id }.toSet()),
        )
    }
}

// Local intents are applied under the session monitor after any suspending work.
// Never interpret a captured index in a newer snapshot.
internal fun Conversation.editBranch(nodeId: Uuid, original: UIMessage, parts: List<UIMessagePart>): Conversation {
    val node = checkNotNull(messageNodes.find { it.id == nodeId }) { "Edited node was deleted" }
    val branch = checkNotNull(node.messages.find { it.id == original.id }) { "Edited branch was deleted" }
    check(branch.parts == original.parts) { "Message changed during edit" }
    val updated = if (branch.isContextCheckpoint) {
        node.copy(messages = node.messages.map { if (it.id == branch.id) it.copy(parts = parts) else it })
    } else {
        val edit = UIMessage(
            role = node.role, parts = parts, modelId = branch.modelId, modelSnapshot = branch.modelSnapshot,
        )
        node.copy(messages = node.messages + edit, selectIndex = node.messages.size)
    }
    return copy(messageNodes = messageNodes.map { if (it.id == nodeId) updated else it })
}

internal fun Conversation.selectBranch(nodeId: Uuid, branchId: Uuid): Conversation {
    val node = checkNotNull(messageNodes.find { it.id == nodeId }) { "Selected node was deleted" }
    val index = node.messages.indexOfFirst { it.id == branchId }
    check(index >= 0) { "Selected branch was deleted" }
    return copy(messageNodes = messageNodes.map { if (it.id == nodeId) it.copy(selectIndex = index) else it })
}

internal fun Conversation.deleteBranches(targets: Map<Uuid, Set<Uuid>>): Conversation {
    val missing = targets.keys.toMutableSet()
    val removed = mutableSetOf<Uuid>()
    val nodes = messageNodes.mapNotNull { node ->
        val ids = targets[node.id] ?: return@mapNotNull node
        missing.remove(node.id)
        val keep = node.messages.filterNot { it.id in ids }
        check(node.messages.size - keep.size == ids.size) { "Deleted branch no longer exists" }
        if (keep.isEmpty()) {
            removed += node.id
            return@mapNotNull null
        }
        val selected = keep.indexOfFirst { it.id == node.currentMessage.id }
        node.copy(messages = keep, selectIndex = if (selected >= 0) selected else node.selectIndex.coerceAtMost(keep.lastIndex))
    }
    check(missing.isEmpty()) { "Deleted node no longer exists" }
    return copy(messageNodes = nodes, speakerMap = speakerMap - removed)
}
