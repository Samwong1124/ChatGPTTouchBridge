package com.samwong.touchbridge

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class TouchAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (BridgeState.pendingText != null) {
            handler.removeCallbacks(pendingClickRunnable)
            handler.postDelayed(pendingClickRunnable, 500)
        }
    }

    private val pendingClickRunnable = Runnable { performPendingClick() }

    private fun performPendingClick() {
        val target = BridgeState.pendingText ?: return
        if (isBlocked(target)) {
            BridgeState.pendingText = null
            return
        }
        val root = rootInActiveWindow ?: return
        // Never search Touch Bridge's own screen; wait until the previous app is active again.
        if (root.packageName?.toString() == packageName) return

        val nodes = root.findAccessibilityNodeInfosByText(target)
        for (node in nodes) {
            val label = node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()
            if (!label.contains(target, ignoreCase = true)) continue
            var clickable: AccessibilityNodeInfo? = node
            var depth = 0
            while (clickable != null && depth < 8 && !clickable.isClickable) {
                clickable = clickable.parent
                depth++
            }
            if (clickable?.isClickable == true && clickable.isEnabled) {
                val clicked = clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                BridgeState.pendingText = null
                lastResult = if (clicked) "已點擊：$target" else "找到「$target」，但系統拒絕點擊"
                if (clicked) {
                    LocalLearningStore.recordConfirmedClick(this, root.packageName?.toString().orEmpty(), target)
                }
                return
            }
        }
        BridgeState.pendingText = null
        lastResult = "目前畫面找不到可點擊的「$target」"
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun isBlocked(value: String): Boolean {
        val blocked = listOf("付款", "支付", "購買", "下單", "刪除", "移除", "轉帳", "轉賬", "發送", "傳送", "確認訂單", "立即付款")
        return blocked.any { value.contains(it, ignoreCase = true) }
    }

    companion object {
        @Volatile private var instance: TouchAccessibilityService? = null
        @Volatile var lastResult: String = "尚未執行"
            private set

        fun isConnected(): Boolean = instance != null

        fun isTouchBridgeForeground(): Boolean {
            val service = instance ?: return false
            return service.rootInActiveWindow?.packageName?.toString() == service.packageName
        }

        fun requestClick(text: String): Boolean {
            val service = instance ?: return false
            BridgeState.pendingText = text
            lastResult = "返回上一個應用後搜尋：$text"
            // Return to the app the user wants to control, then search its active window.
            val movedBack = service.performGlobalAction(GLOBAL_ACTION_BACK)
            if (!movedBack) {
                BridgeState.pendingText = null
                lastResult = "無法返回上一個應用"
                return false
            }
            service.handler.removeCallbacks(service.pendingClickRunnable)
            service.handler.postDelayed(service.pendingClickRunnable, 900)
            return true
        }
    }
}
