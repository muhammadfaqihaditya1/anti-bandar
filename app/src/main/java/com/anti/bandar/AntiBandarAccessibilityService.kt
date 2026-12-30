package com.anti.bandar

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class AntiBandarAccessibilityService : AccessibilityService() {

    private var lastTriggerMs = 0L

    private val defaultKeywords = listOf(
        "slot", "gacor", "maxwin", "zeus", "scatter",
        "judi", "judol", "togel", "sbobet", "deposit",
        "pragmatic", "pgsoft", "bandar", "rtp", "wd"
    )

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val pkg = event?.packageName?.toString() ?: root.packageName?.toString() ?: return
        if (pkg != "com.android.chrome") return

        val now = System.currentTimeMillis()
        if (now - lastTriggerMs < 3500L) return

        val sb = StringBuilder()
        collectText(root, sb)
        val hay = sb.toString().lowercase(Locale.ROOT)
        if (hay.isBlank()) return

        val prefs = getSharedPreferences("anti_bandar_prefs", Context.MODE_PRIVATE)
        val customRaw = prefs.getString("blocked_keywords", "") ?: ""
        val customList = customRaw.split(",", "\n")
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
        val keywords = if (customList.isNotEmpty()) customList else defaultKeywords

        if (keywords.any { hay.contains(it) }) {
            lastTriggerMs = now
            performGlobalAction(GLOBAL_ACTION_HOME)

            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("blocked_alert", true)
            }
            startActivity(intent)
        }
    }

    private fun collectText(node: AccessibilityNodeInfo?, out: StringBuilder) {
        if (node == null) return
        node.text?.let { out.append(' ').append(it) }
        node.contentDescription?.let { out.append(' ').append(it) }
        for (i in 0 until node.childCount) {
            collectText(node.getChild(i), out)
        }
    }

    override fun onInterrupt() {}
}
