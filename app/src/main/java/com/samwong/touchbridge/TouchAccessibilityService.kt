package com.samwong.touchbridge

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class TouchAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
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
    private fun isBlocked(value: String): Boolean {
        val blocked = listOf("付款", "支付", "購買", "下單", "刪除", "移除", "轉帳", "轉賬", "發送", "傳送", "確認訂單", "立即付款")
        return blocked.any { value.contains(it, ignoreCase = true) }
    }
}
