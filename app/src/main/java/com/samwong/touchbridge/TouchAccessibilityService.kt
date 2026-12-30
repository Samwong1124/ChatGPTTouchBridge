package com.samwong.touchbridge

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class TouchAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        performPendingClick()
    }

    fun performPendingClick() {
        val target = BridgeState.pendingText ?: return
        BridgeState.pendingText = null
        if (isBlocked(target)) return
        val root = rootInActiveWindow ?: return
        val nodes = root.findAccessibilityNodeInfosByText(target)
        for (node in nodes) {
            val label = node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()
            if (!label.contains(target, ignoreCase = true)) continue
            var clickable: AccessibilityNodeInfo? = node
            var depth = 0
            while (clickable != null && depth < 6 && !clickable.isClickable) {
                clickable = clickable.parent
                depth++
            }
            if (clickable?.isClickable == true && clickable.isEnabled) {
                clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                return
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun isBlocked(value: String): Boolean {
        val blocked = listOf("付款", "支付", "購買", "下單", "刪除", "移除", "轉帳", "轉賬", "發送", "傳送", "確認訂單", "立即付款")
        return blocked.any { value.contains(it, ignoreCase = true) }
    }

    companion object {
        @Volatile private var instance: TouchAccessibilityService? = null
        fun requestClick(text: String) {
            BridgeState.pendingText = text
            instance?.performPendingClick()
        }
    }
}
