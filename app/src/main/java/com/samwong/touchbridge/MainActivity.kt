package com.samwong.touchbridge

import android.Manifest
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit
import java.io.File

class MainActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var privilegeStatus: TextView
    private lateinit var listenButton: Button
    private lateinit var screenButton: Button
    private lateinit var recognizedInput: EditText
    private var receiverRegistered = false
    private val screenStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            setStatus(intent?.getStringExtra(ScreenCaptureService.EXTRA_STATUS) ?: "畫面讀取狀態已更新")
            val recognized = intent?.getStringExtra(ScreenCaptureService.EXTRA_TEXT).orEmpty()
            if (recognized.isNotBlank() && ::recognizedInput.isInitialized) recognizedInput.setText(recognized)
            updateScreenButton()
        }
    }
    private val screenCaptureLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
            }
            androidx.core.content.ContextCompat.startForegroundService(this, serviceIntent)
            setStatus("已獲螢幕分享授權，正在啟動畫面讀取")
        } else setStatus("你取消咗螢幕分享授權，畫面讀取未開始")
        updateScreenButton()
    }
    private var waitingForSpeech = false
    @Volatile private var rootStatus = "KernelSU Root：尚未檢查"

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
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(10, 15, 29), Color.rgb(27, 32, 53), Color.rgb(18, 25, 43)))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(18))
        }
        content.addView(TextView(this).apply {
            text = "TOUCH BRIDGE"
            textSize = 12f
            letterSpacing = 0.22f
            setTextColor(Color.rgb(133, 190, 255))
        })
        content.addView(TextView(this).apply {
            text = "手機語音控制"
            textSize = 29f
            setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, dp(5))
        })
        content.addView(TextView(this).apply {
            text = "講出畫面上的按鈕文字，或者直接輸入文字；確認後才會嘗試點擊。"
            textSize = 14f
            setTextColor(Color.rgb(183, 194, 215))
        })
        content.addView(space(20))

        val controlCard = glassCard()
        controlCard.addView(sectionTitle("操作控制"))
        controlCard.addView(space(10))
        listenButton = actionButton("開始廣東話語音辨識", true) { startListening() }
        controlCard.addView(listenButton, matchWrap())
        controlCard.addView(space(8))
        screenButton = actionButton("開始畫面讀取", false) { toggleScreenCapture() }
        controlCard.addView(screenButton, matchWrap())
        controlCard.addView(space(8))
        controlCard.addView(actionButton("文字輸入指令", false) { showTextInput() }, matchWrap())
        controlCard.addView(space(8))
        controlCard.addView(actionButton("停止辨識", false) {
            waitingForSpeech = false
            listenButton.isEnabled = true
            setStatus("已停止")
        }, matchWrap())
        controlCard.addView(space(12))
        status = TextView(this).apply {
            text = "●  等待開始"
            textSize = 14f
            setTextColor(Color.rgb(175, 205, 239))
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = rounded(Color.argb(45, 120, 170, 255), dp(13), Color.argb(45, 160, 195, 255))
        }
        controlCard.addView(status, matchWrap())
        controlCard.addView(space(10))
        controlCard.addView(TextView(this).apply {
            text = "最近一次辨識到的畫面文字"
            textSize = 13f
            setTextColor(Color.rgb(183, 194, 215))
        }, matchWrap())
        recognizedInput = EditText(this).apply {
            hint = "切換到目標 App 讀取後，文字會顯示在這裡"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            minLines = 2
            maxLines = 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            background = rounded(Color.argb(30, 255, 255, 255), dp(12), Color.argb(50, 220, 235, 255))
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        controlCard.addView(recognizedInput, matchWrap())
        controlCard.addView(space(8))
        controlCard.addView(actionButton("用辨識文字作為點擊目標", true) {
            val target = recognizedInput.text.toString().lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            if (target.isBlank()) setStatus("目前沒有可用的辨識文字")
            else confirmClick(target.take(40))
        }, matchWrap())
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
        permissionCard.addView(actionButton("檢查 KernelSU Root", false) { checkKernelSuRoot() }, matchWrap())
        permissionCard.addView(space(8))
        permissionCard.addView(actionButton("重新檢查權限狀態", false) { refreshPrivilegeStatus() }, matchWrap())
        content.addView(permissionCard, matchWrap())
        content.addView(TextView(this).apply {
            text = "本機視覺資料：每隔約 5 秒保存一張經你授權分享的畫面樣本，並記錄通用物件標籤及位置。資料只留在本機。這是通用物件偵測，不代表已能識別荒野亂鬥角色或理解遊戲策略。\n\n本機學習：只記錄你確認且成功的點擊例子。\n\n提示：Shizuku、KernelSU Root 與無障礙服務是三種不同權限。語音辨識由手機系統語音服務提供。"
            textSize = 12f
            setTextColor(Color.rgb(145, 158, 183))
            setPadding(dp(5), dp(16), dp(5), dp(8))
        })
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        ensureLocalDataFolder()

        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
        }
        refreshPrivilegeStatus()
    }

    private fun glassCard() = LinearLayout(this).apply {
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
        val fill = if (primary) Color.rgb(142, 196, 255) else Color.argb(48, 255, 255, 255)
        val stroke = if (primary) Color.rgb(174, 215, 255) else Color.argb(55, 220, 235, 255)
        background = RippleDrawable(ColorStateList.valueOf(Color.argb(75, 255, 255, 255)),
            rounded(fill, dp(14), stroke), null)
        minHeight = dp(49)
        setPadding(dp(12), dp(7), dp(12), dp(7))
        stateListAnimator = null
        setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            action()
        }
    }

    private fun rounded(fill: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius.toFloat()
        setStroke(dp(1), stroke)
    }
    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, height) }
    private fun matchWrap() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun setStatus(message: String) { if (::status.isInitialized) status.text = "●  $message" }

    private fun showTextInput() {
        val input = EditText(this).apply {
            hint = "例如：設定、返回、搜尋"
            setTextColor(Color.WHITE)
            setHintTextColor(Color.LTGRAY)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input, matchWrap())
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("輸入要尋找的按鈕文字")
            .setView(panel)
            .setNegativeButton("取消", null)
            .setPositiveButton("下一步", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().trim()
                if (value.isBlank()) {
                    input.error = "請輸入按鈕文字"
                } else {
                    dialog.dismiss()
                    confirmClick(value)
                }
            }
        }
        dialog.show()
        input.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        refreshPrivilegeStatus()
        updateScreenButton()
    }

    override fun onStart() {
        super.onStart()
        if (!receiverRegistered) {
            androidx.core.content.ContextCompat.registerReceiver(this, screenStatusReceiver, IntentFilter(ScreenCaptureService.ACTION_STATUS), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        updateScreenButton()
    }

    override fun onStop() {
        if (receiverRegistered) { unregisterReceiver(screenStatusReceiver); receiverRegistered = false }
        super.onStop()
    }

    private fun toggleScreenCapture() {
        if (ScreenCaptureService.active) {
            startService(Intent(this, ScreenCaptureService::class.java).setAction(ScreenCaptureService.ACTION_STOP))
            setStatus("正在停止畫面讀取…")
        } else {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as android.media.projection.MediaProjectionManager
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        }
        updateScreenButton()
    }

    private fun updateScreenButton() {
        if (!::screenButton.isInitialized) return
        screenButton.text = if (ScreenCaptureService.active) "停止畫面讀取" else "開始畫面讀取"
    }

    private fun ensureLocalDataFolder() {
        try {
            val dir = File(getExternalFilesDir(null) ?: filesDir, "TouchBridge")
            dir.mkdirs()
            val learned = File(dir, "learned_actions.json")
            if (!learned.exists()) learned.writeText("[]")
            val examples = File(dir, "training_examples.jsonl")
            if (!examples.exists()) examples.writeText("")
            setStatus("本機學習資料夾已建立；成功且經你確認的點擊會記錄為例子")
        } catch (_: Exception) { setStatus("無法建立本機資料夾") }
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
            privilegeStatus.text = "無障礙服務：${if (TouchAccessibilityService.isConnected()) "已啟用" else "未啟用"}\nShizuku：未連接／未啟動\n$rootStatus"
            return
        }
        try {
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                privilegeStatus.text = "無障礙服務：${if (TouchAccessibilityService.isConnected()) "已啟用" else "未啟用"}\nShizuku：已啟動，Touch Bridge 未獲授權\n$rootStatus"
                return
            }
            val uid = Shizuku.getUid()
            val backend = when (uid) {
                0 -> "Root 後端（UID 0）"
                2000 -> "ADB／Shell 後端（UID 2000）"
                else -> "其他後端（UID $uid）"
            }
            privilegeStatus.text = "無障礙服務：${if (TouchAccessibilityService.isConnected()) "已啟用" else "未啟用"}\nShizuku：已連接並已授權\nShizuku 後端：$backend\n$rootStatus"
        } catch (_: Exception) {
            privilegeStatus.text = "Shizuku：狀態檢查失敗\n$rootStatus"
        }
    }

    private fun checkKernelSuRoot() {
        rootStatus = "KernelSU Root：正在要求管理器進行唯讀檢查…"
        refreshPrivilegeStatus()
        Thread {
            var process: Process? = null
            val result = try {
                process = ProcessBuilder("su", "-c", "id -u")
                    .redirectErrorStream(true)
                    .start()
                val capturedOutput = java.util.concurrent.atomic.AtomicReference("")
                val outputThread = Thread {
                    capturedOutput.set(process.inputStream.bufferedReader().use { it.readText() }.trim())
                }
                outputThread.start()
                val finished = process.waitFor(8, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    "KernelSU Root：等待授權逾時；請檢查 KernelSU 管理器的拒絕／允許紀錄"
                } else {
                    outputThread.join(1000)
                    val output = capturedOutput.get()
                    when {
                        process.exitValue() == 0 && output.lineSequence().lastOrNull()?.trim() == "0" ->
                            "KernelSU Root：su 已成功（UID 0）"
                        output.contains("denied", true) || output.contains("permission", true) ->
                            "KernelSU Root：KernelSU 拒絕授權；請檢查此 App 的管理器規則"
                        output.isBlank() ->
                            "KernelSU Root：su 沒有輸出（exit ${process.exitValue()}）"
                        else ->
                            "KernelSU Root：檢查失敗（exit ${process.exitValue()}）：${output.take(120)}"
                    }
                }
            } catch (e: Exception) {
                "KernelSU Root：無法啟動 su（${e.javaClass.simpleName}: ${e.message ?: "未知錯誤"}）"
            } finally {
                process?.destroy()
            }
            runOnUiThread {
                rootStatus = result
                refreshPrivilegeStatus()
                setStatus(result)
            }
        }.start()
    }
    private fun startListening() {
        if (waitingForSpeech) {
            setStatus("語音視窗已開啟，請講出按鈕文字")
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 10)
            setStatus("請先允許麥克風權限")
            return
        }
        val intent = Intent("android.speech.action.RECOGNIZE_SPEECH").apply {
            putExtra("android.speech.extra.LANGUAGE_MODEL", "free_form")
            putExtra("android.speech.extra.LANGUAGE", "yue-Hant-HK")
            putExtra("android.speech.extra.LANGUAGE_PREFERENCE", "yue-Hant-HK")
            putExtra("android.speech.extra.PROMPT", "請講出畫面上按鈕文字")
            putExtra("android.speech.extra.MAX_RESULTS", 3)
        }
        try {
            waitingForSpeech = true
            listenButton.isEnabled = false
            setStatus("正在開啟手機系統語音辨識…")
            startActivityForResult(intent, SPEECH_REQUEST_CODE)
        } catch (_: Exception) {
            waitingForSpeech = false
            listenButton.isEnabled = true
            setStatus("手機未提供可啟動的語音辨識畫面；請使用文字輸入功能")
        }
    }

    @Deprecated("Deprecated in Android API; retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SPEECH_REQUEST_CODE) return
        waitingForSpeech = false
        listenButton.isEnabled = true
        if (resultCode == RESULT_OK) {
            val phrase = data?.getStringArrayListExtra("android.speech.extra.RESULTS")?.firstOrNull().orEmpty()
            if (phrase.isBlank()) setStatus("未辨識到內容，請再試一次") else confirmClick(phrase)
        } else {
            setStatus("語音辨識已取消或未完成；可以改用文字輸入")
        }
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
            .setMessage("輸入／辨識內容：$cleaned\n\n只會嘗試點擊畫面上文字相符的可點擊項目。是否繼續？")
            .setNegativeButton("取消") { _, _ -> setStatus("已取消") }
            .setPositiveButton("確認點擊") { _, _ ->
                val accepted = TouchAccessibilityService.requestClick(cleaned)
                setStatus(if (accepted) "正在返回上一個應用，準備尋找：$cleaned" else "無障礙服務未啟用，請先開啟 Touch Bridge 點擊服務")
            }.show()
    }

    override fun onDestroy() {
        waitingForSpeech = false
        Shizuku.removeBinderReceivedListener(binderListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        if (receiverRegistered) { unregisterReceiver(screenStatusReceiver); receiverRegistered = false }
        super.onDestroy()
    }

    companion object {
        private const val SHIZUKU_REQUEST_CODE = 2026
        private const val SPEECH_REQUEST_CODE = 2027
    }
}
