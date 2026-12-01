package dev.fisilti.keyboard

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Entry(val id: Long, val text: String?, val ok: Boolean)

private val lock = Any()

val historyVersion = MutableStateFlow(0)

class History(context: Context) {
    private val dir = File(context.filesDir, "history")
    private val index = File(dir, "index.json")

    fun audio(id: Long) = File(dir, "$id.m4a")

    fun list(): List<Entry> = synchronized(lock) { read().sortedByDescending { it.id } }

    fun add(file: File, id: Long, text: String?, ok: Boolean, limit: Int) {
        synchronized(lock) {
            dir.mkdirs()
            if (!file.renameTo(audio(id))) {
                file.delete()
                return
            }
            write(read() + Entry(id, text, ok))
            trimLocked(limit)
        }
    }

    fun update(id: Long, text: String?, ok: Boolean) = synchronized(lock) {
        write(read().map { if (it.id == id) it.copy(text = text ?: it.text, ok = ok) else it })
    }

    fun remove(id: Long) = synchronized(lock) {
        audio(id).delete()
        write(read().filter { it.id != id })
    }

    fun trim(limit: Int) = synchronized(lock) { trimLocked(limit) }

    fun clear() = trim(0)

    private fun trimLocked(limit: Int) {
        if (limit <= 0) {
            dir.deleteRecursively()
            historyVersion.value++
            return
        }
        val all = read().sortedBy { it.id }
        if (all.size <= limit) return
        val removed = all.dropLast(limit)
        removed.forEach { audio(it.id).delete() }
        write(all.takeLast(limit))
    }

    private fun read(): List<Entry> {
        if (!index.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(index.readText())
            List(array.length()) { i ->
                val o = array.getJSONObject(i)
                Entry(o.getLong("id"), if (o.has("text")) o.getString("text") else null, o.getBoolean("ok"))
            }
        }.getOrDefault(emptyList())
    }

    private fun write(entries: List<Entry>) {
        dir.mkdirs()
        val array = JSONArray()
        entries.forEach { array.put(JSONObject().put("id", it.id).put("text", it.text).put("ok", it.ok)) }
        index.writeText(array.toString())
        historyVersion.value++
    }
}
