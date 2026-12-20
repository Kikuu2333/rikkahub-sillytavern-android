package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.repository.HistoryRow

@Dao
interface MessageNodeDAO {
    // 使用与 messages 相同的 JSON 编码，保守保留所有分支中出现的 URL。
    @Query("SELECT EXISTS(SELECT 1 FROM message_node WHERE instr(messages, :encodedFileUrl) > 0)")
    suspend fun hasFileReference(encodedFileUrl: String): Boolean

    @Query("SELECT * FROM message_node WHERE conversation_id = :conversationId ORDER BY node_index ASC")
    suspend fun getNodesOfConversation(conversationId: String): List<MessageNodeEntity>

    @Query(
        "SELECT * FROM message_node WHERE conversation_id = :conversationId " +
            "ORDER BY node_index ASC LIMIT :limit OFFSET :offset"
    )
    suspend fun getNodesOfConversationPaged(
        conversationId: String,
        limit: Int,
        offset: Int
    ): List<MessageNodeEntity>

    @Query(
        "SELECT id, conversation_id AS owner, node_index AS position, select_index AS selected, " +
            "CAST(messages AS BLOB) AS payload, " +
            "(typeof(messages)='text' AND typeof(node_index)='integer' AND typeof(select_index)='integer' " +
            "AND typeof(id)='text' AND typeof(conversation_id)='text') AS validTypes " +
            "FROM message_node WHERE conversation_id=:chat ORDER BY node_index LIMIT :limit OFFSET :offset"
    )
    suspend fun historyPage(chat: String, limit: Int, offset: Int): List<HistoryRow>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(nodes: List<MessageNodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(node: MessageNodeEntity)

    @Update
    suspend fun update(node: MessageNodeEntity)

    @Query("UPDATE message_node SET messages = :messages WHERE conversation_id = :chat AND id = :node")
    suspend fun updateBranchData(chat: String, node: String, messages: String): Int

    @Query("DELETE FROM message_node WHERE conversation_id = :conversationId")
    suspend fun deleteByConversation(conversationId: String)

    @Query("UPDATE message_node SET node_index=:newIndex WHERE conversation_id=:chat AND id=:node AND node_index=:oldIndex")
    suspend fun moveRescueNode(chat: String, node: String, oldIndex: Int, newIndex: Int): Int

    @Query("DELETE FROM message_node WHERE conversation_id=:chat AND id=:node")
    suspend fun deleteRescueNode(chat: String, node: String): Int

    @Query("UPDATE message_node SET messages=:data, select_index=:selected WHERE conversation_id=:chat AND id=:node")
    suspend fun replaceRescueBranches(chat: String, node: String, data: String, selected: Int): Int

    @Query("DELETE FROM message_node WHERE id = :nodeId")
    suspend fun deleteById(nodeId: String)

    @Query("SELECT COUNT(*) FROM message_node WHERE conversation_id = :conversationId")
    suspend fun countNodesOfConversation(conversationId: String): Int

    // 消息节点数（重新生成的分支不另算）
    @Query("SELECT COUNT(*) FROM message_node")
    suspend fun countAll(): Int
}
