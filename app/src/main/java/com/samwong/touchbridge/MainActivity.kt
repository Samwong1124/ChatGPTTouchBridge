package com.samwong.touchbridge

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private lateinit var privilegeStatus: TextView
    private lateinit var listenButton: Button

    private val binderListener = Shizuku.OnBinderReceivedListener { refreshPrivilegeStatus() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshPrivilegeStatus() }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQUEST_CODE) {
            refreshPrivilegeStatus()
            setStatus(if (grantResult == PackageManager.PERMISSION_GRANTED) "Shizuku 權限已授權" else "Shizuku 權限未獲授權")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(13, 17, 30)
        window.navigationBarColor = Color.rgb(13, 17, 30)
        window.decorView.systemUiVisibility = 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(10, 15, 29), Color.rgb(27, 32, 53), Color.rgb(18, 25, 43))
            )
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(18))
        }

        val brand = TextView(this).apply {
            text = "TOUCH BRIDGE"
            textSize = 12f
            letterSpacing = 0.22f
            setTextColor(Color.rgb(133, 190, 255))
        }
        val heading = TextView(this).apply {
            text = "手機語音控制"
            textSize = 29f
            setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, dp(5))
        }
        val subtitle = TextView(this).apply {
            text = "講出畫面上的按鈕文字，確認後才會嘗試點擊。"
            textSize = 14f
            setTextColor(Color.rgb(183, 194, 215))
        }
        content.addView(brand)
        content.addView(heading)
        content.addView(subtitle)
        content.addView(space(20))

        val controlCard = glassCard()
        controlCard.addView(sectionTitle("語音控制"))
        controlCard.addView(space(10))
        listenButton = actionButton("開始廣東話語音辨識", true) { startListening() }
        controlCard.addView(listenButton, matchWrap())
        controlCard.addView(space(8))
        controlCard.addView(actionButton("停止辨識", false) { stopListening("已停止辨識") }, matchWrap())
        controlCard.addView(space(12))
        status = TextView(this).apply {
            text = "●  等待開始"
            textSize = 14f
            setTextColor(Color.rgb(175, 205, 239))
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(Color.argb(45, 120, 170, 255), dp(13), Color.argb(45, 160, 195, 255))
        }
        controlCard.addView(status, matchWrap())
        content.addView(controlCard, matchWrap())
        content.addView(space(14))

        val permissionCard = glassCard()
        permissionCard.addView(sectionTitle("權限狀態"))
        permissionCard.addView(space(10))
        privilegeStatus = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.rgb(205, 216, 235))
            setLineSpacing(dp(4).toFloat(), 1f)
            text = "Shizuku：檢查中\nKernelSU Root：尚未檢查"
        }
        permissionCard.addView(privilegeStatus, matchWrap())
        permissionCard.addView(space(12))
        permissionCard.addView(actionButton("開啟無障礙設定", true) {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }, matchWrap())
        permissionCard.addView(space(8))
        permissionCard.addView(actionButton("申請 Shizuku 權限", false) { requestShizukuPermission() }, matchWrap())
        permissionCard.addView(space(8))
        permissionCard.addView(actionButton("開啟 Shizuku 官方頁面", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")))
        }, matchWrap())
        permissionCard.addView(space(8))
        permissionCard.addView(actionButton("重新檢查權限狀態", false) { refreshPrivilegeStatus() }, matchWrap())
        content.addView(permissionCard, matchWrap())

        val note = TextView(this).apply {
            text = "提示：Shizuku、KernelSU Root 與無障礙服務是三種不同權限。語音辨識亦需要裝置內有可用的語音服務。"
            textSize = 12f
            setTextColor(Color.rgb(145, 158, 183))
            setPadding(dp(5), dp(16), dp(5), dp(8))
        }
        content.addView(note)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        }
        refreshPrivilegeStatus()
    }

    private fun glassCard(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(Color.argb(38, 255, 255, 255), dp(22), Color.argb(48, 220, 235, 255))
        elevation = dp(5).toFloat()
    }

    private fun sectionTitle(value: String) = TextView(this).apply {
        text = value
        textSize = 18f
        setTextColor(Color.WHITE)
    }

    private fun actionButton(label: String, primary: Boolean, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        setTextColor(if (primary) Color.rgb(10, 22, 42) else Color.rgb(225, 235, 250))
        background = rounded(
            if (primary) Color.rgb(142, 196, 255) else Color.argb(48, 255, 255, 255),
            dp(14),
            if (primary) Color.rgb(174, 215, 255) else Color.argb(55, 220, 235, 255)
        )
        minHeight = dp(49)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        stateListAnimator = null
        setOnClickListener { action() }
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.toFloat()
        setStroke(dp(1), stroke)
    }

    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, height) }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun setStatus(message: String) {
        if (::status.isInitialized) status.text = "●  $message"
    }

    override fun onResume() {
        super.onResume()
        refreshPrivilegeStatus()
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            setStatus("Shizuku 服務未啟動，請先啟動 Shizuku")
            return
        }
        try {
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                setStatus("Shizuku 權限已經授權")
                refreshPrivilegeStatus()
            } else Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
        } catch (e: Exception) {
            setStatus("Shizuku 申請失敗：${e.message ?: "請檢查服務"}")
        }
    }

    private fun refreshPrivilegeStatus() {
        if (!::privilegeStatus.isInitialized) return
        if (!Shizuku.pingBinder()) {
            privilegeStatus.text = "無障礙服務：請在系統設定確認\nShizuku：未連接／未啟動\nKernelSU Root：尚未獨立檢查"
            return
        }
        try {
            val granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                privilegeStatus.text = "無障礙服務：請在系統設定確認\nShizuku：已啟動，Touch Bridge 未獲授權\nKernelSU Root：尚未獨立檢查"
                return
            }
            val uid = Shizuku.getUid()
            val backend = when (uid) {
                0 -> "Root 後端（UID 0）"
                2000 -> "ADB／Shell 後端（UID 2000）"
                else -> "其他後端（UID $uid）"
            }
            privilegeStatus.text = "無障礙服務：請在系統設定確認\nShizuku：已連接並已授權\nShizuku 後端：$backend\nKernelSU Root：需獨立檢查"
        } catch (_: Exception) {
            privilegeStatus.text = "Shizuku：狀態檢查失敗\nKernelSU Root：需獨立檢查"
        }
    }

    private fun startListening() {
        if (listening) {
            setStatus("正在聆聽，請直接講出按鈕文字")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            setStatus("請先允許麥克風權限")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("找不到語音辨識服務；請檢查系統語音服務")
            return
        }
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { listening = true; setStatus("正在聆聽，請開始說話") }
                override fun onBeginningOfSpeech() { setStatus("聽到聲音，正在辨識…") }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { setStatus("收到語音，處理中…") }
                override fun onError(error: Int) {
                    listening = false
                    listenButton.isEnabled = true
                    val message = when (error) {
                        SpeechRecognizer.ERROR_CLIENT -> "語音服務回報客戶端錯誤（5）。已重置，請再按開始"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "麥克風權限不足，請檢查權限"
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "語音服務不支援廣東話語言設定"
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "廣東話語音包未可用"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "網絡連線有問題，請檢查網絡"
                        SpeechRecognizer.ERROR_NO_MATCH -> "未辨識到內容，請再試一次"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "未聽到語音，請按開始後再講"
                        else -> "辨識失敗（錯誤 $error），請重新開始"
                    }
                    setStatus(message)
                    recognizer?.destroy()
                    recognizer = null
                }
                override fun onResults(results: Bundle?) {
                    listening = false
                    listenButton.isEnabled = true
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    if (phrase.isBlank()) setStatus("未辨識到內容") else confirmClick(phrase)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            listenButton.isEnabled = false
            setStatus("正在準備語音服務…")
            handler.postDelayed({
                if (!isFinishing && recognizer != null) {
                    try {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "yue-Hant-HK")
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "yue-Hant-HK")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "請講出畫面上按鈕文字")
                            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                        }
                        recognizer?.startListening(intent)
                    } catch (e: Exception) {
                        listening = false
                        listenButton.isEnabled = true
                        setStatus("無法啟動語音服務：${e.message ?: "請重試"}")
                        recognizer?.destroy()
                        recognizer = null
                    }
                }
            }, 450)
        } catch (e: Exception) {
            listening = false
            listenButton.isEnabled = true
            setStatus("建立語音服務失敗：${e.message ?: "請檢查系統語音服務"}")
        }
    }

    private fun stopListening(message: String) {
        handler.removeCallbacksAndMessages(null)
        listening = false
        try { recognizer?.cancel() } catch (_: Exception) {}
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
        if (::listenButton.isInitialized) listenButton.isEnabled = true
        setStatus(message)
    }

    private fun confirmClick(phrase: String) {
        val cleaned = phrase.trim().removePrefix("點擊").removePrefix("按下").trim()
        val blocked = listOf("付款", "支付", "購買", "下單", "刪除", "移除", "轉帳", "轉賬", "發送", "傳送", "確認訂單", "立即付款")
        if (cleaned.isBlank() || cleaned.length > 40 || blocked.any { cleaned.contains(it, true) }) {
            setStatus("已拒絕：指令不符合安全限制")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("確認點擊")
            .setMessage("辨識內容：$cleaned\n\n只會嘗試點擊畫面上文字相符的可點擊項目。是否繼續？")
            .setNegativeButton("取消") { _, _ -> setStatus("已取消") }
            .setPositiveButton("確認點擊") { _, _ ->
                TouchAccessibilityService.requestClick(cleaned)
                setStatus("已送出點擊要求：$cleaned")
            }
            .show()
    }

    override fun onDestroy() {
        stopListening("已停止")
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    companion object { private const val SHIZUKU_REQUEST_CODE = 2026 }
}
