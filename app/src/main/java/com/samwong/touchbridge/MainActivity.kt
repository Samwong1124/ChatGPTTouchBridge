package com.samwong.touchbridge

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {
    private var recognizer: SpeechRecognizer? = null
    private lateinit var status: TextView
    private lateinit var privilegeStatus: TextView

    private val binderListener = Shizuku.OnBinderReceivedListener { refreshPrivilegeStatus() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshPrivilegeStatus() }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQUEST_CODE) {
            refreshPrivilegeStatus()
            status.text = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                "Shizuku 權限已授權"
            } else {
                "Shizuku 權限未獲授權"
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 36)
        }
        val heading = TextView(this).apply {
            text = "ChatGPT Touch Bridge\n\n先啟用點擊服務，再按語音辨識。每次操作都會先顯示確認。"
            textSize = 20f
        }
        status = TextView(this).apply { text = "狀態：等待設定"; textSize = 16f }
        privilegeStatus = TextView(this).apply {
            textSize = 15f
            text = "Shizuku：檢查中\nRoot：未確認"
        }
        val settings = Button(this).apply {
            text = "開啟無障礙設定"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val listen = Button(this).apply {
            text = "開始廣東話語音辨識"
            setOnClickListener { startListening() }
        }
        val stop = Button(this).apply {
            text = "停止辨識"
            setOnClickListener { recognizer?.cancel(); status.text = "狀態：已停止" }
        }
        val shizukuPermission = Button(this).apply {
            text = "申請 Shizuku 權限"
            setOnClickListener { requestShizukuPermission() }
        }
        val openShizuku = Button(this).apply {
            text = "開啟 Shizuku 官方頁面"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
            }
        }
        val refresh = Button(this).apply {
            text = "重新檢查 Root／Shizuku 狀態"
            setOnClickListener { refreshPrivilegeStatus() }
        }

        layout.addView(heading)
        layout.addView(settings)
        layout.addView(listen)
        layout.addView(stop)
        layout.addView(TextView(this).apply { text = "\n權限管理"; textSize = 18f })
        layout.addView(privilegeStatus)
        layout.addView(shizukuPermission)
        layout.addView(openShizuku)
        layout.addView(refresh)
        layout.addView(status)
        setContentView(layout)

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        }
        refreshPrivilegeStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshPrivilegeStatus()
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            status.text = "Shizuku 服務未啟動。請先開啟 Shizuku 並啟動服務。"
            return
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                status.text = "Shizuku 權限已經授權"
                refreshPrivilegeStatus()
            } else {
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
            }
        } catch (e: Exception) {
            status.text = "無法申請 Shizuku 權限：${e.message ?: "請檢查 Shizuku 服務"}"
        }
    }

    private fun refreshPrivilegeStatus() {
        if (!::privilegeStatus.isInitialized) return
        if (!Shizuku.pingBinder()) {
            privilegeStatus.text = "Shizuku：未連接／服務未啟動\nRoot：未能透過 Shizuku 確認"
            return
        }
        try {
            val permissionGranted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            if (!permissionGranted) {
                privilegeStatus.text = "Shizuku：服務已啟動，但 Touch Bridge 尚未獲授權\nRoot：授權後才可檢查後端身份"
                return
            }
            val uid = Shizuku.getUid()
            val backend = when (uid) {
                0 -> "Root 後端（UID 0）"
                2000 -> "ADB／Shell 後端（UID 2000）"
                else -> "其他後端（UID $uid）"
            }
            privilegeStatus.text = "Shizuku：已連接並已授權\n權限來源：$backend\nRoot：${if (uid == 0) "已確認" else "未確認／目前不是 Root"}"
        } catch (e: Exception) {
            privilegeStatus.text = "Shizuku：已連接，但狀態檢查失敗\nRoot：未能確認"
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "此裝置暫時沒有可用的語音辨識服務"
            return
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
            status.text = "已拒絕：指令不符合安全限制"
            return
        }
        AlertDialog.Builder(this)
            .setTitle("確認點擊")
            .setMessage("辨識內容：$cleaned\n\n只會嘗試點擊畫面上文字相符的可點擊項目。是否繼續？")
            .setNegativeButton("取消") { _, _ -> status.text = "已取消" }
            .setPositiveButton("確認點擊") { _, _ ->
                TouchAccessibilityService.requestClick(cleaned)
                status.text = "已送出點擊要求：$cleaned"
            }
            .show()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    companion object {
        private const val SHIZUKU_REQUEST_CODE = 2026
    }
}
