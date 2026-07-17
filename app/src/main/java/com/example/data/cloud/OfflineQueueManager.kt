package com.example.data.cloud

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class QueuedMutation(
    val id: String,
    val table: String,
    val operation: String,
    val payload: String,
    val createdAt: Long,
    val retryCount: Int
)

class OfflineQueueManager(
    private val context: Context,
    private val onAutoFlush: (suspend () -> Unit)? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = context.getSharedPreferences("offline_queue", Context.MODE_PRIVATE)

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _queueSize = MutableStateFlow(0)
    val queueSize: StateFlow<Int> = _queueSize.asStateFlow()

    init {
        _queueSize.value = loadQueue().size
        startAutoFlush()
    }

    fun enqueue(table: String, operation: String, payload: String) {
        val queue = loadQueue().toMutableList()
        queue.add(
            QueuedMutation(
                id = UUID.randomUUID().toString(),
                table = table,
                operation = operation,
                payload = payload,
                createdAt = System.currentTimeMillis(),
                retryCount = 0
            )
        )
        saveQueue(queue)
        _queueSize.value = queue.size
    }

    private fun dequeue(id: String) {
        val queue = loadQueue().toMutableList()
        queue.removeAll { it.id == id }
        saveQueue(queue)
        _queueSize.value = queue.size
    }

    suspend fun processQueue(processor: suspend (QueuedMutation) -> Boolean) {
        if (_isSyncing.value) return
        _isSyncing.value = true
        try {
            val queue = loadQueue()
            for (mutation in queue) {
                val success = processor(mutation)
                if (success) {
                    dequeue(mutation.id)
                } else {
                    val newRetryCount = mutation.retryCount + 1
                    val updated = loadQueue().map {
                        if (it.id == mutation.id) it.copy(retryCount = newRetryCount) else it
                    }
                    saveQueue(updated)
                    if (newRetryCount >= 3) {
                        dequeue(mutation.id)
                    }
                }
            }
        } finally {
            _isSyncing.value = false
        }
    }

    private fun startAutoFlush() {
        scope.launch {
            while (true) {
                delay(30_000)
                if (loadQueue().isNotEmpty() && !_isSyncing.value) {
                    onAutoFlush?.invoke()
                }
            }
        }
    }

    private fun loadQueue(): List<QueuedMutation> {
        val raw = prefs.getString("mutations", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                QueuedMutation(
                    id = obj.getString("id"),
                    table = obj.getString("table"),
                    operation = obj.getString("operation"),
                    payload = obj.getString("payload"),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    retryCount = obj.optInt("retryCount", 0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveQueue(queue: List<QueuedMutation>) {
        val arr = JSONArray()
        queue.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id)
                put("table", m.table)
                put("operation", m.operation)
                put("payload", m.payload)
                put("createdAt", m.createdAt)
                put("retryCount", m.retryCount)
            })
        }
        prefs.edit().putString("mutations", arr.toString()).apply()
    }
}
