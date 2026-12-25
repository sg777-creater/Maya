package com.example.data

import android.graphics.Bitmap
import com.example.data.ai.DeviceTelemetry
import com.example.data.ai.MayaAiService
import com.example.data.ai.ParsedMayaResponse
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryDao
import com.example.data.local.MemoryEntity
import com.example.data.local.TaskDao
import com.example.data.local.TaskEntity
import com.example.data.preferences.MayaSettings
import kotlinx.coroutines.flow.Flow

class MayaRepository(
    private val chatDao: ChatMessageDao,
    private val memoryDao: MemoryDao,
    private val taskDao: TaskDao,
    private val aiService: MayaAiService = MayaAiService()
) {
    val messages: Flow<List<ChatMessageEntity>> = chatDao.observeAll()
    val memories: Flow<List<MemoryEntity>> = memoryDao.observeAll()
    val tasks: Flow<List<TaskEntity>> = taskDao.observeAll()

    suspend fun getRecentMessages(limit: Int = 14): List<ChatMessageEntity> =
        chatDao.getRecent(limit).reversed()

    suspend fun getMemoriesSnapshot(): List<MemoryEntity> = memoryDao.getAllSnapshot()

    suspend fun getPendingTasksSnapshot(): List<TaskEntity> = taskDao.getPendingSnapshot()

    suspend fun saveMessage(message: ChatMessageEntity): Long = chatDao.insert(message)

    suspend fun markActionExecuted(id: Long, executed: Boolean = true) =
        chatDao.markActionExecuted(id, executed)

    suspend fun clearChat() = chatDao.clearAll()

    suspend fun addMemory(category: String, content: String): Long =
        memoryDao.insert(MemoryEntity(category = category, content = content.trim()))

    suspend fun deleteMemory(id: Long) = memoryDao.deleteById(id)

    suspend fun addTask(title: String, detail: String = ""): Long =
        taskDao.insert(TaskEntity(title = title.trim(), detail = detail.trim()))

    suspend fun toggleTaskDone(id: Long, isDone: Boolean) = taskDao.setDone(id, isDone)

    suspend fun deleteTask(id: Long) = taskDao.deleteById(id)

    suspend fun askMayaStreaming(
        userText: String,
        attachedImage: Bitmap?,
        settings: MayaSettings,
        telemetry: DeviceTelemetry,
        onPartialDisplay: (String) -> Unit
    ): ParsedMayaResponse {
        val recent = getRecentMessages(14)
        val memSnapshot = getMemoriesSnapshot()
        val taskSnapshot = getPendingTasksSnapshot()
        return aiService.streamChatReply(
            history = recent,
            userText = userText,
            attachedImage = attachedImage,
            settings = settings,
            memories = memSnapshot,
            pendingTasks = taskSnapshot,
            telemetry = telemetry,
            onPartialDisplay = onPartialDisplay
        )
    }

    suspend fun analyzeVisionStreaming(
        bitmap: Bitmap,
        prompt: String,
        settings: MayaSettings,
        telemetry: DeviceTelemetry,
        onPartialText: (String) -> Unit
    ): String {
        val memSnapshot = getMemoriesSnapshot()
        return aiService.streamVisionAnalysis(
            bitmap = bitmap,
            prompt = prompt,
            settings = settings,
            memories = memSnapshot,
            telemetry = telemetry,
            onPartialText = onPartialText
        )
    }
}
