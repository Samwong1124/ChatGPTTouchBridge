package com.samwong.touchbridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Example-based local operation memory. Only user-confirmed successful clicks
 * are recorded. This is not neural-network training or an autonomous agent.
 */
object LocalLearningStore {
    private const val FOLDER = "TouchBridge"
    private const val EXAMPLES = "training_examples.jsonl"
    private const val INDEX = "learned_actions.json"

    @Synchronized
    fun recordConfirmedClick(context: Context, appPackage: String, label: String) {
        if (appPackage.isBlank() || label.isBlank()) return
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, FOLDER)
        if (!dir.exists() && !dir.mkdirs()) return
        val item = JSONObject().apply {
            put("timestamp", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date()))
            put("app_package", appPackage)
            put("screen_label", label)
            put("action", "confirmed_accessibility_click")
            put("result", "success")
            put("source", "user_confirmed")
        }
        File(dir, EXAMPLES).appendText(item.toString() + "\n")
        rebuildIndex(dir)
    }

    @Synchronized
    private fun rebuildIndex(dir: File) {
        val counts = LinkedHashMap<String, Int>()
        val file = File(dir, EXAMPLES)
        if (file.exists()) file.forEachLine { line ->
            try {
                val item = JSONObject(line)
                if (item.optString("result") == "success") {
                    val key = item.optString("app_package") + "\u001f" + item.optString("screen_label")
                    counts[key] = (counts[key] ?: 0) + 1
                }
            } catch (_: Exception) { }
        }
        val index = JSONArray()
        counts.forEach { (key, count) ->
            val parts = key.split("\u001f", limit = 2)
            index.put(JSONObject().apply {
                put("app_package", parts.getOrElse(0) { "" })
                put("screen_label", parts.getOrElse(1) { "" })
                put("confirmed_success_count", count)
                put("action", "confirmed_accessibility_click")
                put("requires_user_confirmation", true)
            })
        }
        File(dir, INDEX).writeText(index.toString(2))
    }
}
