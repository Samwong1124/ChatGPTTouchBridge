package com.samwong.touchbridge

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private var recognizer: SpeechRecognizer? = null
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(36, 48, 36, 36) }
        val heading = TextView(this).apply {
            text = "ChatGPT Touch Bridge\n\n先啟用點擊服務，再按語音辨識。每次操作都會先顯示確認。"
            textSize = 20f
        }
        status = TextView(this).apply { text = "狀態：等待設定"; textSize = 16f }
        val settings = Button(this).apply {
            text = "開啟無障礙設定"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val listen = Button(this).apply { text = "開始廣東話語音辨識"; setOnClickListener { startListening() } }
        val stop = Button(this).apply { text = "停止辨識"; setOnClickListener { recognizer?.cancel(); status.text = "狀態：已停止" } }
        layout.addView(heading); layout.addView(settings); layout.addView(listen); layout.addView(stop); layout.addView(status)
        setContentView(layout)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "此裝置暫時沒有可用的語音辨識服務"; return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "請講出要尋找的按鈕文字" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { status.text = "辨識未成功，請再試一次（錯誤 $error）" }
                override fun onResults(results: Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (phrase.isBlank()) { status.text = "未辨識到內容"; return }
                    confirmClick(phrase)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "yue-Hant-HK")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "yue-Hant-HK")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "講出畫面上按鈕的文字")
            }
            sr.startListening(intent)
        }
    }

    private fun confirmClick(phrase: String) {
        val cleaned = phrase.trim().removePrefix("點擊").removePrefix("按下").trim()
        val blocked = listOf("付款", "支付", "購買", "下單", "刪除", "移除", "轉帳", "轉賬", "發送", "傳送", "確認訂單", "立即付款")
        if (cleaned.isBlank() || cleaned.length > 40 || blocked.any { cleaned.contains(it, true) }) {
            status.text = "已拒絕：指令不符合安全限制"; return
        }
        AlertDialog.Builder(this)
            .setTitle("確認點擊")
            .setMessage("辨識內容：$cleaned\n\n只會嘗試點擊畫面上文字相符的可點擊項目。是否繼續？")
            .setNegativeButton("取消") { _, _ -> status.text = "已取消" }
            .setPositiveButton("確認點擊") { _, _ ->
                TouchAccessibilityService.requestClick(cleaned)
                status.text = "已送出點擊要求：$cleaned"
            }.show()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }
}
