package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.map
import androidx.room.withTransaction
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import me.rerere.rikkahub.data.datastore.ConversationSortOrder
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.db.fts.MessageSearchSort
import me.rerere.rikkahub.data.db.dao.ConversationDAO
import me.rerere.rikkahub.data.db.dao.FavoriteDAO
import me.rerere.rikkahub.data.db.dao.MessageNodeDAO
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.replaceLoneSurrogates
import java.time.Instant
import kotlin.uuid.Uuid


class ConversationRepository(
    private val conversationDAO: ConversationDAO,
    private val messageNodeDAO: MessageNodeDAO,
    private val favoriteDAO: FavoriteDAO,
    private val database: AppDatabase,
    private val filesManager: FilesManager,
    private val messageFtsManager: MessageFtsManager,
) {
    companion object {
        private const val PAGE_SIZE = 20
        private const val INITIAL_LOAD_SIZE = 40
    }

    suspend fun hasFileReference(fileUrl: String): Boolean =
        messageNodeDAO.hasFileReference(JsonInstant.encodeToString(fileUrl))

    suspend fun getRecentConversations(assistantId: Uuid, limit: Int = 10): List<Conversation> {
        return conversationDAO.getRecentConversationsOfAssistant(
            assistantId = assistantId.toString(),
            limit = limit
        ).mapNotNull { entity -> getConversationById(Uuid.parse(entity.id)) }
    }

    /**
     * 轻量版：只取 id/title/update_at，不加载消息节点（Recent Chats 注入只要这两个字段，
     * 完整反序列化 10 个会话的全部消息是纯浪费）。
     */
    suspend fun getRecentConversationTitles(
        assistantId: Uuid,
        limit: Int = 10,
        excludeConversationId: Uuid? = null,
    ): List<LightConversationEntity> {
        return conversationDAO.getRecentConversationTitles(
            assistantId = assistantId.toString(),
            limit = if (excludeConversationId != null) limit + 1 else limit,
        ).filter { Uuid.parse(it.id) != excludeConversationId }.take(limit)
    }

    fun getConversationsOfAssistant(assistantId: Uuid): Flow<List<Conversation>> {
        return conversationDAO
            .getConversationsOfAssistant(assistantId.toString())
            .map { flow ->
                flow.map { entity ->
                    // 列表视图不需要完整的 nodes，使用空列表
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun getConversationsOfAssistantPaging(assistantId: Uuid): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.getConversationsOfAssistantPaging(assistantId.toString()) }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    fun getUnfiledConversationsOfAssistantPaging(
        assistantId: Uuid,
        sortOrder: ConversationSortOrder = ConversationSortOrder.UPDATE_TIME,
    ): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = {
            conversationDAO.getUnfiledConversationsOfAssistantPaging(
                assistantId = assistantId.toString(),
                sortByCreateTime = sortOrder == ConversationSortOrder.CREATE_TIME,
            )
        }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    fun getConversationsOfFolderPaging(
        folderId: Uuid,
        sortOrder: ConversationSortOrder = ConversationSortOrder.UPDATE_TIME,
    ): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = {
            conversationDAO.getConversationsOfFolderPaging(
                folderId = folderId.toString(),
                sortByCreateTime = sortOrder == ConversationSortOrder.CREATE_TIME,
            )
        }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    suspend fun getConversationsOfAssistantPage(
        assistantId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        val pagingSource = conversationDAO.getConversationsOfAssistantPaging(assistantId.toString())
        return loadConversationPage(pagingSource, offset, limit)
    }
    suspend fun searchConversationsOfAssistantPage(
        assistantId: Uuid,
        titleKeyword: String,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        val pagingSource = conversationDAO.searchConversationsOfAssistantPaging(
            assistantId = assistantId.toString(),
            searchText = titleKeyword
        )
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.map { entity ->
                        conversationSummaryToConversation(entity)
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    suspend fun getUnfiledConversationsOfAssistantPage(
        assistantId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult = loadConversationPage(
        conversationDAO.getUnfiledConversationsOfAssistantPaging(assistantId.toString(), sortByCreateTime = false),
        offset,
        limit,
    )

    suspend fun getConversationsOfFolderPage(
        folderId: Uuid,
        offset: Int,
        limit: Int,
    ): ConversationPageResult = loadConversationPage(
        conversationDAO.getConversationsOfFolderPaging(folderId.toString(), sortByCreateTime = false),
        offset,
        limit,
    )

    private suspend fun loadConversationPage(
        pagingSource: PagingSource<Int, LightConversationEntity>,
        offset: Int,
        limit: Int,
    ): ConversationPageResult {
        return try {
            when (
                val result = pagingSource.load(
                    PagingSource.LoadParams.Refresh(
                        key = if (offset == 0) null else offset,
                        loadSize = limit,
                        placeholdersEnabled = false
                    )
                )
            ) {
                is PagingSource.LoadResult.Page -> ConversationPageResult(
                    items = result.data.map { entity ->
                        conversationSummaryToConversation(entity)
                    },
                    nextOffset = result.nextKey
                )

                is PagingSource.LoadResult.Error -> throw result.throwable
                is PagingSource.LoadResult.Invalid -> ConversationPageResult(emptyList(), null)
            }
        } finally {
            pagingSource.invalidate()
        }
    }

    fun searchConversations(titleKeyword: String): Flow<List<Conversation>> {
        return conversationDAO
            .searchConversations(titleKeyword)
            .map { flow ->
                flow.map { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun searchConversationsPaging(titleKeyword: String): Flow<PagingData<Conversation>> = Pager(
        config = PagingConfig(
            pageSize = PAGE_SIZE,
            initialLoadSize = INITIAL_LOAD_SIZE,
            enablePlaceholders = false
        ),
        pagingSourceFactory = { conversationDAO.searchConversationsPaging(titleKeyword) }
    ).flow.map { pagingData ->
        pagingData.map { entity ->
            conversationSummaryToConversation(entity)
        }
    }

    fun searchConversationsOfAssistant(assistantId: Uuid, titleKeyword: String): Flow<List<Conversation>> {
        return conversationDAO
            .searchConversationsOfAssistant(assistantId.toString(), titleKeyword)
            .map { flow ->
                flow.map { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    fun searchConversationsOfAssistantPaging(assistantId: Uuid, titleKeyword: String): Flow<PagingData<Conversation>> =
        Pager(
            config = PagingConfig(
                pageSize = PAGE_SIZE,
                initialLoadSize = INITIAL_LOAD_SIZE,
                enablePlaceholders = false
            ),
            pagingSourceFactory = {
                conversationDAO.searchConversationsOfAssistantPaging(
                    assistantId.toString(),
                    titleKeyword
                )
            }
        ).flow.map { pagingData ->
            pagingData.map { entity ->
                conversationSummaryToConversation(entity)
            }
        }

    suspend fun getConversationById(uuid: Uuid, captureStamp: Boolean = false): Conversation? {
        val nested = database.isOpen && database.inTransaction()
        var verified: HistoryProof? = null
        val result = database.withTransaction {
            val entity = conversationDAO.getConversationById(uuid.toString()) ?: return@withTransaction null
            val generation = epoch(uuid)
            val nodes = if (nested && !captureStamp) {
                // Rescue and background transactions cannot publish a proof before their commit.
                loadMessageNodes(entity.id)
            } else {
                val favorites = favoriteDAO.getFavoriteNodeIdsOfConversation(entity.id)
                    .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }.toSet()
                val result = mutableListOf<MessageNode>()
                val scan = HistoryScan(uuid, generation, null) { node ->
                    result.add(node.copy(isFavorite = node.id in favorites))
                }
                verified = verifyRows(uuid, generation, scan)
                result
            }
            conversationEntityToConversation(entity, nodes).copy(
                historyOwner = uuid, rescueEpoch = generation, loadedHistoryStamp = verified?.stamp(),
            )
        }
        if (!nested) verified?.let { if (epoch(uuid) == it.epoch) proof = it.bounded() }
        return result
    }

    suspend fun existsConversationById(uuid: Uuid): Boolean {
        return conversationDAO.existsById(uuid.toString())
    }

    suspend fun getMessageNodeCount(conversationId: Uuid): Int {
        return messageNodeDAO.countNodesOfConversation(conversationId.toString())
    }

    suspend fun countConversations(): Int {
        return conversationDAO.countAll()
    }

    suspend fun countConversationsByAssistant(): Map<Uuid, Int> {
        return conversationDAO.countByAssistant().mapNotNull { row ->
            runCatching { Uuid.parse(row.assistantId) }.getOrNull()?.let { it to row.count }
        }.toMap()
    }

    suspend fun insertConversation(conversation: Conversation) {
        insertSession(conversation)
    }

    internal suspend fun insertSession(conversation: Conversation): String =
        database.withTransaction {
            checkEpoch(conversation.id, conversation.rescueEpoch)
            conversationDAO.insert(
                conversationToConversationEntity(conversation)
            )
            val stamp = saveMessageNodes(conversation.id.toString(), conversation.messageNodes)
            messageFtsManager.indexOnCurrentThread(conversation)
            stamp
        }

    // Singleton repository. Only rescued chats need entries. Room serializes writes.
    private val rescueEpochs = java.util.concurrent.ConcurrentHashMap<Uuid, Long>()
    private fun epoch(id: Uuid) = rescueEpochs[id] ?: 0L
    internal fun checkEpoch(id: Uuid, expected: Long) {
        if (expected != epoch(id)) throw IncompleteHistory(id.toString(), -1, null)
    }

    // One bounded pre-write snapshot per repository. Never used as authority for what is on disk.
    @Volatile private var proof: HistoryProof? = null
    internal val lastScan get() = proof?.stats

    private suspend fun verifyRows(chat: Uuid, expectedEpoch: Long, scan: HistoryScan): HistoryProof = coroutineScope {
        checkEpoch(chat, expectedEpoch)
        val key = chat.toString()
        val count = checkedHistory(key, 0, null) { messageNodeDAO.countNodesOfConversation(key) }
        var limit = 64
        var start = 0
        var worker: Deferred<Unit>? = null
        while (start < count) {
            val size = minOf(limit, count - start)
            val page = checkedHistory(key, start, null) {
                messageNodeDAO.historyPage(key, size, start).also { require(it.size == size) }
            }
            // At most one CPU task and one incoming page. Only this coroutine may touch Room.
            // Always join the previous validator before touching the digest or UUID sets again.
            worker?.await()
            start += size
            if (page.first().payload.size > 24 * 1024) limit = 8
            if (limit == 8 && start < count) {
                worker = async(Dispatchers.Default) { for (row in page) scan.read(row) }
            } else {
                for (row in page) scan.read(row)
            }
        }
        scan.finish(count)
    }

    // Caller holds the session save mutex. Never reinsert a deleted node by index.
    internal suspend fun saveBranchData(
        chat: Uuid, nodes: List<MessageNode>, expectedEpoch: Long, expectedStamp: String? = null,
    ): String {
        val nested = database.isOpen && database.inTransaction()
        val (verified, committed) = database.withTransaction {
            val scan = HistoryScan(chat, expectedEpoch, proof)
            val snapshot = verifyRows(chat, expectedEpoch, scan)
            if (expectedStamp != null) snapshot.requireSource(expectedStamp)
            val replacements = mutableMapOf<Uuid, Pair<Int, String>>()
            val targets = nodes.mapTo(hashSetOf()) { it.id }
            val stored = snapshot.rows.filter { it.id in targets }.associateBy { it.id }
            val sequence = NodeSequence(chat.toString())
            for (node in nodes) {
                sequence.accept(node)
                val prior = stored[node.id] ?: throw IncompleteHistory(chat.toString(), -1, node.id.toString())
                val ids = node.messages.map { it.id }
                val pending = prior === snapshot.rows.first() && prior.greeting &&
                    ids.drop(1).none { scan.containsMessage(it) }
                if (prior.branches != ids &&
                    !(pending && ids.first() == prior.branches.first() && node.messages.first().pendingGreetingNode == null)
                ) throw IncompleteHistory(chat.toString(), -1, node.id.toString())
                val encoded = encodeBranches(node.messages)
                replacements[node.id] = prior.selected to encoded
                check(messageNodeDAO.updateBranchData(
                    chat.toString(), node.id.toString(), encoded,
                ) == 1) { "Missing message node ${node.id}" }
            }
            snapshot to snapshot.stamp(replacements)
        }
        // A changed target will miss on the next scan. Never attest a value inferred from a write.
        if (!nested && epoch(chat) == expectedEpoch) proof = verified.bounded()
        return committed
    }

    internal suspend fun editBaseline(id: Uuid, expectedEpoch: Long): EditBaseline {
        val nested = database.isOpen && database.inTransaction()
        val baseline = database.withTransaction {
            val key = id.toString()
            val entity = checkNotNull(conversationDAO.getConversationById(key))
            EditBaseline(conversationEntityToConversation(entity, emptyList()),
                favoriteDAO.getFavoriteNodeIdsOfConversation(key).toSet(),
                verifyRows(id, expectedEpoch, HistoryScan(id, expectedEpoch, proof)))
        }
        if (!nested && epoch(id) == expectedEpoch) proof = baseline.proof.bounded()
        return baseline
    }

    // Called inside the native edit transaction. This scan is both the precondition and the
    // repository's strict check. Do not issue another full read between it and replacement.
    internal suspend fun updateNativeEdit(value: Conversation, baseline: EditBaseline, allowShrink: Boolean): String {
        check(database.inTransaction())
        val id = value.id
        val key = id.toString()
        check(value.historyOwner == id && baseline.proof.chat == id && baseline.proof.epoch == value.rescueEpoch)
        val entity = checkNotNull(conversationDAO.getConversationById(key))
        check(conversationEntityToConversation(entity, emptyList()) == baseline.metadata &&
            favoriteDAO.getFavoriteNodeIdsOfConversation(key).toSet() == baseline.favorites)
        val disk = verifyRows(id, value.rescueEpoch, HistoryScan(id, value.rescueEpoch, baseline.proof))
        // RowProof uses reference equality. A single missed digest or structural change refuses the write.
        check(disk.rows == baseline.proof.rows) { "History changed before native edit" }
        check(allowShrink || value.messageNodes.size >= disk.rows.size)
        val patches = baseline.changesFor(value.messageNodes)
        val stamp = if (patches == null) {
            replaceRows(value)
        } else {
            val sequence = NodeSequence(key)
            value.messageNodes.forEach(sequence::accept)
            conversationDAO.update(conversationToConversationEntity(value))
            for ((index, encoded) in patches) {
                val node = value.messageNodes[index]
                check(messageNodeDAO.replaceRescueBranches(key, node.id.toString(), encoded, node.selectIndex) == 1)
            }
            disk.stamp(patches.entries.associate { (index, encoded) ->
                val node = value.messageNodes[index]
                node.id to (node.selectIndex to encoded)
            })
        }
        messageFtsManager.indexOnCurrentThread(value)
        return stamp
    }

    internal suspend fun inspectRescue(chat: Uuid): RescuePreview = database.withTransaction {
        inspectRows(chat).first
    }

    private suspend fun inspectRows(chat: Uuid): Pair<RescuePreview, List<MessageNode>> {
        checkNotNull(conversationDAO.getConversationById(chat.toString()))
        val inspection = RescueInspection()
        val nodes = loadMessageNodes(chat.toString(), inspection)
        return RescuePreview(chat, epoch(chat), inspection.rows) to nodes
    }

    // Recheck the exact confirmed snapshot inside the transaction. Only a gap repair
    // can consume sparse history. Raw messages never get rewritten by that operation.
    internal suspend fun applyRescue(
        preview: RescuePreview,
        action: RescueAction,
        live: Conversation? = null,
    ): Conversation? =
        database.withTransaction {
            val chat = preview.chat
            val key = chat.toString()
            val (fresh, disk) = inspectRows(chat)
            if (fresh.sparse && action != RescueAction.Reindex) throw IncompleteHistory(key, -1, null)
            if (fresh != preview || fresh.rows.isEmpty() || (!fresh.sparse && action == RescueAction.Reindex)) {
                return@withTransaction null
            }
            // Never replace unpublished edits in an open conversation.
            if (live != null) {
                if (live.id != chat || live.rescueEpoch != fresh.epoch) return@withTransaction null
                if (live.messageNodes != disk) return@withTransaction null
            }
            var removed: String? = null
            when (action) {
                RescueAction.Reindex -> Unit
                RescueAction.Clear -> {
                    messageNodeDAO.deleteByConversation(key)
                    conversationDAO.resetConversationNodes(key)
                }
                is RescueAction.Delete -> {
                    val node = disk.singleOrNull { it.id == action.node } ?: return@withTransaction null
                    val remaining = node.messages.filterNot { it.id == action.branch }
                    if (remaining.size == node.messages.size) return@withTransaction null
                    val id = node.id.toString()
                    if (remaining.isEmpty()) {
                        check(messageNodeDAO.deleteRescueNode(key, id) == 1)
                        removed = id
                    } else {
                        val selected = remaining.indexOfFirst { it.id == node.currentMessage.id }
                        check(messageNodeDAO.replaceRescueBranches(
                            key, id, encodeBranches(remaining),
                            if (selected >= 0) selected else node.selectIndex.coerceAtMost(remaining.lastIndex),
                        ) == 1)
                    }
                }
            }
            val kept = if (action == RescueAction.Clear) emptyList() else fresh.rows.filterNot { it.id == removed }
            kept.forEachIndexed { index, row ->
                if (index != row.index) check(messageNodeDAO.moveRescueNode(key, row.id, row.index, index) == 1)
            }
            favoriteDAO.removeOrphanNodeFavorites(key)
            val saved = checkNotNull(getConversationById(chat, captureStamp = true))
            check(saved.messageNodes.map { it.id.toString() } == kept.map { it.id })
            if (action is RescueAction.Delete) check(saved.getMessageNodeByMessageId(action.branch) == null)
            messageFtsManager.indexOnCurrentThread(saved)
            // Invalidate detached snapshots before releasing the transaction, even on a late commit error.
            val next = fresh.epoch + 1
            proof = null
            rescueEpochs[chat] = next
            saved.copy(rescueEpoch = next)
        }

    private suspend fun replaceRows(conversation: Conversation): String {
        conversationDAO.update(conversationToConversationEntity(conversation))
        messageNodeDAO.deleteByConversation(conversation.id.toString())
        return saveMessageNodes(conversation.id.toString(), conversation.messageNodes)
    }

    suspend fun updateConversation(
        conversation: Conversation, allowShrink: Boolean = false, expectedStamp: String? = null,
    ): String {
        return database.withTransaction {
            checkEpoch(conversation.id, conversation.rescueEpoch)
            if (conversation.historyOwner != conversation.id) {
                throw IncompleteHistory(conversation.id.toString(), -1, null)
            }
            val size = if (expectedStamp == null) {
                loadMessageNodes(conversation.id.toString()).size
            } else {
                val id = conversation.id
                val epoch = conversation.rescueEpoch
                val actual = verifyRows(id, epoch, HistoryScan(id, epoch, proof))
                actual.requireSource(expectedStamp)
                actual.rows.size
            }
            check(allowShrink || conversation.messageNodes.size >= size)
            val stamp = replaceRows(conversation)
            messageFtsManager.indexOnCurrentThread(conversation)
            stamp
        }
    }

    // The background writer uses a detached baseline. Branch-only writes do not bump
    // updateAt, so check the actual rows in the same transaction as the replacement.
    internal suspend fun updateIfUnchanged(base: Conversation, nodes: List<MessageNode>): Conversation? {
        return database.withTransaction {
            val latest = getConversationById(base.id) ?: return@withTransaction null
            if (base.historyOwner != base.id || base.rescueEpoch != latest.rescueEpoch || latest.assistantId != base.assistantId ||
                latest.updateAt != base.updateAt || latest.messageNodes != base.messageNodes ||
                nodes.size < base.messageNodes.size || base.messageNodes.indices.any { i ->
                    val prior = base.messageNodes[i]
                    val next = nodes[i]
                    prior.id != next.id || prior.selectIndex != next.selectIndex ||
                        prior.messages.map { it.id } != next.messages.map { it.id }
                }
            ) {
                return@withTransaction null
            }
            val saved = latest.copy(messageNodes = nodes, updateAt = Instant.now()).normalizeBranches()
            val stamp = replaceRows(saved)
            messageFtsManager.indexOnCurrentThread(saved)
            saved.copy(loadedHistoryStamp = stamp)
        }
    }

    suspend fun deleteConversation(conversation: Conversation, valid: (() -> Boolean)? = null) {
        // 获取完整的 Conversation（包含 messageNodes）以正确清理文件
        val fullConversation = if (conversation.messageNodes.isEmpty()) {
            getConversationById(conversation.id) ?: conversation
        } else {
            conversation
        }
        val conversationId = conversation.id.toString()
        if (valid == null) messageFtsManager.deleteConversation(conversationId)
        database.withTransaction {
            if (valid?.invoke() == false) throw kotlinx.coroutines.CancellationException("Expired delete")
            // 收藏表和会话没有外键，要单独删
            favoriteDAO.deleteNodeFavoritesOfConversation(conversationId)
            // message_node 会通过 CASCADE 自动删除
            conversationDAO.delete(
                conversationToConversationEntity(conversation)
            )
            if (valid?.invoke() == false) throw kotlinx.coroutines.CancellationException("Expired delete")
        }
        // The search index uses a separate connection. A rejected slash delete must leave it intact.
        if (valid != null) messageFtsManager.deleteConversation(conversationId)
        TavernVariableStore.removeChat(conversationId)
        filesManager.deleteChatFiles(fullConversation.files)
    }

    /** 删除这些节点的收藏，节点从会话里移除后调用 */
    suspend fun deleteNodeFavorites(conversationId: Uuid, nodeIds: Collection<Uuid>) {
        nodeIds
            .map { NodeFavoriteAdapter.buildRefKey(conversationId.toString(), it.toString()) }
            .chunked(500)
            .forEach { favoriteDAO.deleteByRefKeys(it) }
    }

    suspend fun searchMessages(
        keyword: String,
        sort: MessageSearchSort = MessageSearchSort.RELEVANCE,
        assistantId: Uuid? = null,
    ) = messageFtsManager.search(keyword, sort, assistantId?.let { listOf(it.toString()) })

    /** 只在 [assistantIds] 这些助手的对话里搜索 */
    suspend fun searchMessagesOfAssistants(keyword: String, assistantIds: Set<Uuid>) =
        messageFtsManager.search(keyword, MessageSearchSort.RELEVANCE, assistantIds.map { it.toString() })

    suspend fun rebuildAllIndexes(onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }) {
        messageFtsManager.deleteAll()
        val allIds = conversationDAO.getAllIds()
        val total = allIds.size
        allIds.forEachIndexed { index, id ->
            val entity = conversationDAO.getConversationById(id) ?: return@forEachIndexed
            val nodes = loadMessageNodes(entity.id)
            val conversation = conversationEntityToConversation(entity, nodes).copy(historyOwner = Uuid.parse(entity.id))
            messageFtsManager.indexConversation(conversation)
            onProgress(index + 1, total)
        }
    }

    suspend fun deleteConversationOfAssistant(assistantId: Uuid) {
        getConversationsOfAssistant(assistantId).first().forEach { conversation ->
            deleteConversation(conversation)
        }
    }

    fun conversationToConversationEntity(conversation: Conversation): ConversationEntity {
        require(conversation.messageNodes.none { it.messages.any { message -> message.hasBase64Part() } })
        return ConversationEntity(
            id = conversation.id.toString(),
            title = conversation.title,
            nodes = "[]",  // nodes 现在存储在单独的表中
            createAt = conversation.createAt.toEpochMilli(),
            updateAt = conversation.updateAt.toEpochMilli(),
            assistantId = conversation.assistantId.toString(),
            chatSuggestions = JsonInstant.encodeToString(conversation.chatSuggestions).replaceLoneSurrogates(),
            isPinned = conversation.isPinned,
            customSystemPrompt = conversation.customSystemPrompt ?: "",
            modeInjectionIds = JsonInstant.encodeToString(conversation.modeInjectionIds),
            lorebookIds = JsonInstant.encodeToString(conversation.lorebookIds),
            workspaceCwd = conversation.workspaceCwd ?: "",
            folderId = conversation.folderId?.toString() ?: "",
            rollingContextSummary = conversation.rollingContextSummary
                ?.let { JsonInstant.encodeToString(it) } ?: "",
            config = conversation.config?.let { JsonInstant.encodeToString(it).replaceLoneSurrogates() } ?: "",
        )
    }

    fun conversationEntityToConversation(
        conversationEntity: ConversationEntity,
        messageNodes: List<MessageNode>
    ): Conversation {
        return Conversation(
            id = Uuid.parse(conversationEntity.id),
            title = conversationEntity.title,
            messageNodes = messageNodes,
            createAt = Instant.ofEpochMilli(conversationEntity.createAt),
            updateAt = Instant.ofEpochMilli(conversationEntity.updateAt),
            assistantId = Uuid.parse(conversationEntity.assistantId),
            chatSuggestions = JsonInstant.decodeFromString(conversationEntity.chatSuggestions),
            isPinned = conversationEntity.isPinned,
            customSystemPrompt = conversationEntity.customSystemPrompt.ifEmpty { null },
            modeInjectionIds = JsonInstant.decodeFromString(conversationEntity.modeInjectionIds),
            lorebookIds = JsonInstant.decodeFromString(conversationEntity.lorebookIds),
            workspaceCwd = conversationEntity.workspaceCwd.ifEmpty { null },
            folderId = conversationEntity.folderId.toFolderUuidOrNull(),
            rollingContextSummary = conversationEntity.rollingContextSummary
                .takeIf(String::isNotEmpty)
                ?.let { runCatching { JsonInstant.decodeFromString<me.rerere.rikkahub.data.ai.context.RollingContextSummary>(it) }.getOrNull() },
            config = conversationEntity.config.ifEmpty { null }?.let { JsonInstant.decodeFromString(it) },
        )
    }

    fun getPinnedConversations(): Flow<List<Conversation>> {
        return conversationDAO
            .getPinnedConversations()
            .map { flow ->
                flow.map { entity ->
                    conversationEntityToConversation(entity, emptyList())
                }
            }
    }

    suspend fun togglePinStatus(conversationId: Uuid) {
        conversationDAO.updatePinStatus(
            id = conversationId.toString(),
            isPinned = !(getConversationById(conversationId)?.isPinned ?: false)
        )
    }

    suspend fun updatePinStatus(conversationId: Uuid, isPinned: Boolean) {
        conversationDAO.updatePinStatus(
            id = conversationId.toString(),
            isPinned = isPinned,
        )
    }

    suspend fun updateConversationAssistant(conversationId: Uuid, assistantId: Uuid) {
        conversationDAO.updateAssistantId(conversationId.toString(), assistantId.toString())
    }

    /**
     * 只更新会话持有的配置（含注入绑定和工作目录），不重写消息节点。
     */
    suspend fun updateConversationConfig(conversation: Conversation) {
        conversationDAO.updateConfig(
            id = conversation.id.toString(),
            config = conversation.config?.let { JsonInstant.encodeToString(it).replaceLoneSurrogates() } ?: "",
            modeInjectionIds = JsonInstant.encodeToString(conversation.modeInjectionIds),
            lorebookIds = JsonInstant.encodeToString(conversation.lorebookIds),
            workspaceCwd = conversation.workspaceCwd ?: "",
        )
    }

    suspend fun updateTitle(conversationId: Uuid, title: String) {
        conversationDAO.updateTitle(conversationId.toString(), title)
        messageFtsManager.updateTitle(conversationId.toString(), title)
    }

    suspend fun updateCustomSystemPrompt(conversationId: Uuid, customSystemPrompt: String?) {
        conversationDAO.updateCustomSystemPrompt(conversationId.toString(), customSystemPrompt ?: "")
    }

    suspend fun updateChatSuggestions(conversationId: Uuid, chatSuggestions: List<String>) {
        conversationDAO.updateChatSuggestions(
            id = conversationId.toString(),
            chatSuggestions = JsonInstant.encodeToString(chatSuggestions).replaceLoneSurrogates(),
        )
    }

    /**
     * 单列更新会话的文件夹归属，folderId 为 null 表示移出文件夹（未归类）。
     */
    suspend fun updateConversationFolderId(conversationId: Uuid, folderId: Uuid?) {
        conversationDAO.updateFolderId(
            id = conversationId.toString(),
            folderId = folderId?.toString() ?: ""
        )
    }

    /**
     * 单列更新会话的滚动压缩摘要，summary 为 null 表示清除。
     */
    suspend fun updateRollingContextSummary(
        conversationId: Uuid,
        summary: me.rerere.rikkahub.data.ai.context.RollingContextSummary?,
    ) {
        conversationDAO.updateRollingContextSummary(
            id = conversationId.toString(),
            summary = summary?.let { JsonInstant.encodeToString(it) } ?: ""
        )
    }

    private fun conversationSummaryToConversation(entity: LightConversationEntity): Conversation {
        return Conversation(
            id = Uuid.parse(entity.id),
            assistantId = Uuid.parse(entity.assistantId),
            title = entity.title,
            isPinned = entity.isPinned,
            createAt = Instant.ofEpochMilli(entity.createAt),
            updateAt = Instant.ofEpochMilli(entity.updateAt),
            messageNodes = emptyList(),
            folderId = entity.folderId.toFolderUuidOrNull(),
        )
    }

    private suspend fun loadMessageNodes(
        conversationId: String,
        inspection: RescueInspection? = null,
    ): List<MessageNode> {
        val favoriteNodeIds = favoriteDAO
            .getFavoriteNodeIdsOfConversation(conversationId)
            .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }
            .toSet()

        return database.withTransaction {
            val sequence = NodeSequence(conversationId)
            val nodes = mutableListOf<MessageNode>()
            val count = checkedHistory(conversationId, 0, null) {
                messageNodeDAO.countNodesOfConversation(conversationId)
            }
            while (sequence.position < count) {
                val offset = sequence.position
                val limit = minOf(64, count - offset)
                val page = checkedHistory(conversationId, offset, null) {
                    messageNodeDAO.getNodesOfConversationPaged(conversationId, limit, offset)
                        .also { require(it.size == limit) }
                }
                for (row in page) {
                    if (row.conversationId != conversationId) throw IncompleteHistory(conversationId, offset, row.id)
                    val node = if (inspection == null) {
                        sequence.read(row.id, row.nodeIndex, row.messages, row.selectIndex)
                    } else checkedHistory(conversationId, sequence.position, row.id) {
                        inspection.inspect(sequence, row.id, row.nodeIndex, row.messages, row.selectIndex)
                    }
                    nodes.add(node.copy(isFavorite = node.id in favoriteNodeIds))
                }
            }
            sequence.finish(count)
            nodes
        }
    }

    private suspend fun saveMessageNodes(conversationId: String, nodes: List<MessageNode>): String {
        val stamp = HistoryStamp()
        val sequence = NodeSequence(conversationId)
        val entities = nodes.mapIndexed { index, node ->
            sequence.accept(node)
            MessageNodeEntity(
                id = node.id.toString(),
                conversationId = conversationId,
                nodeIndex = index,
                messages = encodeBranches(node.messages),
                selectIndex = node.selectIndex
            ).also { stamp.add(it.id, it.selectIndex, it.messages) }
        }
        messageNodeDAO.insertAll(entities)
        return stamp.finish()
    }
}

/**
 * 轻量级的会话查询结果，不包含 nodes 和 suggestions 字段
 */
data class LightConversationEntity(
    val id: String,
    val assistantId: String,
    val title: String,
    val isPinned: Boolean,
    val createAt: Long,
    val updateAt: Long,
    val folderId: String = "",
)

data class ConversationPageResult(
    val items: List<Conversation>,
    val nextOffset: Int?,
)
