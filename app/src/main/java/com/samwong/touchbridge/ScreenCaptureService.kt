package com.samwong.touchbridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var workerHandler: Handler? = null
    private val processing = AtomicBoolean(false)
    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }
    private val objectDetector by lazy {
        val options = ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .enableClassification()
            .build()
        ObjectDetection.getClient(options)
    }
    @Volatile private var lastFrameSaveAt = 0L

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        worker = HandlerThread("TouchBridge-OCR").also { it.start() }
        workerHandler = Handler(worker!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (data == null || code == 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification("正在讀取畫面；按通知或 App 按鈕停止"),
            if (Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else 0)
        startCapture(code, data)
        return START_NOT_STICKY
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader?.setOnImageAvailableListener({ reader ->
                val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
                if (!processing.compareAndSet(false, true)) {
                    image.close()
                    return@setOnImageAvailableListener
                }
                workerHandler?.post { processImage(image) } ?: run {
                    image.close()
                    processing.set(false)
                }
            }, workerHandler)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture()
                    stopSelf()
                }
            }, workerHandler)
            virtualDisplay = projection?.createVirtualDisplay(
                "TouchBridgeScreenReader", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface, null, workerHandler
            )
            active = true
            sendStatus("畫面讀取中")
        } catch (e: Exception) {
            sendStatus("畫面讀取啟動失敗：${e.message ?: "未知錯誤"}")
            stopCapture()
            stopSelf()
        }
    }

    private fun processImage(image: Image) {
        try {
            // Keep the last target-app OCR result when the user returns to Touch Bridge.
            if (TouchAccessibilityService.isTouchBridgeForeground()) {
                image.close()
                processing.set(false)
                return
            }
            val bitmap = imageToBitmap(image) ?: return
            // Run on a capped analysis frame to reduce latency on high-resolution phones.
            val analysisBitmap = if (bitmap.width > 960) {
                val ratio = 960f / bitmap.width.toFloat()
                Bitmap.createScaledBitmap(bitmap, 960, (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
            } else bitmap
            val input = InputImage.fromBitmap(analysisBitmap, 0)
            val textTask = recognizer.process(input)
                .addOnSuccessListener { result ->
                    val text = result.text.trim()
                    if (text.isNotBlank()) {
                        latestText = text
                        saveRecognizedText(text)
                        sendStatus("畫面讀取中，已辨識文字", text)
                    } else {
                        sendStatus("畫面讀取中，正在分析圖像")
                    }
                }
                .addOnFailureListener { sendStatus("畫面文字辨識失敗") }
            val objectTask = objectDetector.process(input)
                .addOnSuccessListener { detected ->
                    val descriptions = detected.mapIndexed { index, item ->
                        val box = item.boundingBox
                        val category = item.labels.maxByOrNull { it.confidence }
                        JSONObject().apply {
                            put("id", index)
                            put("bounds", JSONObject().apply {
                                put("left", box.left); put("top", box.top)
                                put("right", box.right); put("bottom", box.bottom)
                            })
                            put("label", category?.text ?: "unclassified")
                            put("confidence", category?.confidence ?: 0f)
                        }
                    }
                    saveVisionExample(analysisBitmap, descriptions)
                    val summary = if (descriptions.isEmpty()) "未找到通用物件" else
                        descriptions.take(5).joinToString("、") { it.optString("label") }
                    sendStatus("圖像分析：${descriptions.size} 個物件（${summary}）")
                }
                .addOnFailureListener { sendStatus("圖像分析失敗；文字辨識仍可使用") }
            com.google.android.gms.tasks.Tasks.whenAllComplete(textTask, objectTask)
                .addOnCompleteListener {
                    if (analysisBitmap !== bitmap) analysisBitmap.recycle()
                    bitmap.recycle()
                    processing.set(false)
                }
        } catch (_: Exception) {
            try { image.close() } catch (_: Exception) {}
            processing.set(false)
        }
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: run { image.close(); return null }
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * image.width
        val paddedWidth = image.width + rowPadding / pixelStride
        val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val result = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
        padded.recycle()
        image.close()
        return result
    }

    private fun saveRecognizedText(text: String) {
        try {
            val dir = File(getExternalFilesDir(null) ?: filesDir, "TouchBridge")
            dir.mkdirs()
            val file = File(dir, "screen_text_log.txt")
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
            file.appendText("[$stamp]\n$text\n\n")
            // Keep the local log bounded.
            if (file.length() > 1_000_000L) {
                val recent = file.readLines().takeLast(120).joinToString("\n")
                file.writeText(recent)
            }
        } catch (_: Exception) {}
    }

    private fun saveVisionExample(bitmap: Bitmap, objects: List<JSONObject>) {
        val now = System.currentTimeMillis()
        if (now - lastFrameSaveAt < 5000L) return
        lastFrameSaveAt = now
        try {
            val base = getExternalFilesDir(null) ?: filesDir
            val dir = File(base, "TouchBridge/training/images")
            if (!dir.exists() && !dir.mkdirs()) return
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(now))
            val imageFile = File(dir, "frame_$stamp.jpg")
            FileOutputStream(imageFile).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            val labelsDir = File(base, "TouchBridge/training/labels")
            labelsDir.mkdirs()
            val metadata = JSONObject().apply {
                put("image", imageFile.name)
                put("timestamp_ms", now)
                put("image_width", bitmap.width)
                put("image_height", bitmap.height)
                put("objects", JSONArray().apply { objects.forEach { put(it) } })
                put("note", "Generic on-device object detection; not game-specific training")
            }
            File(labelsDir, "frame_$stamp.json").writeText(metadata.toString(2))
        } catch (_: Exception) {}
    }

    private fun stopCapture() {
        active = false
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { imageReader?.close() } catch (_: Exception) {}
        imageReader = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        sendStatus("畫面讀取已停止")
    }

    private fun sendStatus(message: String, recognizedText: String? = null) {
        val update = Intent(ACTION_STATUS).setPackage(packageName).putExtra(EXTRA_STATUS, message)
        if (!recognizedText.isNullOrBlank()) update.putExtra(EXTRA_TEXT, recognizedText)
        sendBroadcast(update)
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Touch Bridge 畫面讀取", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val stopIntent = Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP)
        val stopPending = android.app.PendingIntent.getService(
            this, 9, stopIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 23) android.app.PendingIntent.FLAG_IMMUTABLE else 0)
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Touch Bridge 畫面讀取")
            .setContentText(message)
            .setOngoing(active)
            .addAction(android.R.drawable.ic_media_pause, "停止", stopPending)
            .build()
    }

    override fun onDestroy() {
        stopCapture()
        try { recognizer.close() } catch (_: Exception) {}
        try { objectDetector.close() } catch (_: Exception) {}
        worker?.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.samwong.touchbridge.STOP_SCREEN_CAPTURE"
        const val ACTION_STATUS = "com.samwong.touchbridge.SCREEN_CAPTURE_STATUS"
        const val EXTRA_STATUS = "status"
        const val EXTRA_TEXT = "recognized_text"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL_ID = "touch_bridge_screen"
        private const val NOTIFICATION_ID = 74
        @Volatile var active = false
            private set
        @Volatile var latestText = ""
            private set
    }
}
