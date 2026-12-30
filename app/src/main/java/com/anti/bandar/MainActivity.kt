package com.anti.bandar

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.text.Editable
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.switchmaterial.SwitchMaterial
import org.json.JSONArray
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val prefs by lazy { getSharedPreferences("anti_bandar_prefs", Context.MODE_PRIVATE) }
    private var timer: CountDownTimer? = null
    private var isFormattingAmount = false
    private var sheetTimerText: TextView? = null

    private val notifPermLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        val isDark = prefs.getBoolean("dark_mode", false)
        AppCompatDelegate.setDefaultNightMode(
            if (isDark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
        )
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        createNotificationChannel()
        requestNotificationPermissionIfNeeded()

        val swDarkMode = findViewById<SwitchMaterial>(R.id.swDarkMode)
        val tvBadge = findViewById<TextView>(R.id.tvBadge)
        val tvStreak = findViewById<TextView>(R.id.tvStreak)
        val tvSaved = findViewById<TextView>(R.id.tvSaved)
        val pbMilestone = findViewById<ProgressBar>(R.id.pbMilestone)
        val tvMilestoneHint = findViewById<TextView>(R.id.tvMilestoneHint)
        val btnPlusDay = findViewById<Button>(R.id.btnPlusDay)
        val btnReset = findViewById<Button>(R.id.btnReset)
        val chip25k = findViewById<TextView>(R.id.chip25k)
        val chip50k = findViewById<TextView>(R.id.chip50k)
        val chip100k = findViewById<TextView>(R.id.chip100k)
        val chip250k = findViewById<TextView>(R.id.chip250k)
        val etDailyDeposit = findViewById<EditText>(R.id.etDailyDeposit)
        val btnPanic = findViewById<Button>(R.id.btnPanic)
        val tvPanicTimer = findViewById<TextView>(R.id.tvPanicTimer)
        val btnOpenGuide = findViewById<TextView>(R.id.btnOpenGuide)
        val etNote = findViewById<EditText>(R.id.etNote)
        val btnSaveNote = findViewById<Button>(R.id.btnSaveNote)
        val btnCopyHistory = findViewById<Button>(R.id.btnCopyHistory)
        val containerHistory = findViewById<LinearLayout>(R.id.containerHistory)
        val tvHistoryList = findViewById<TextView>(R.id.tvHistoryList)

        swDarkMode.isChecked = isDark
        swDarkMode.setOnCheckedChangeListener { _, checked ->
            haptic(swDarkMode)
            prefs.edit().putBoolean("dark_mode", checked).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (checked) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }

        migrateLegacyHistoryIfNeeded()
        val initialDeposit = prefs.getLong("daily_deposit", 50000L)
        etDailyDeposit.setText(formatRupiahNumber(initialDeposit))

        fun refreshStats() {
            val streak = prefs.getInt("streak", 0)
            val deposit = parseDigits(etDailyDeposit.text.toString())
            val saved = streak * deposit
            tvStreak.text = "$streak Hari Bebas"
            tvSaved.text = "Uang terselamatkan: Rp${formatRupiahNumber(saved)}"

            val (badgeName, nextTarget, prevTarget) = when {
                streak >= 30 -> Triple("Legenda", 60, 30)
                streak >= 7 -> Triple("Konsisten", 30, 7)
                streak >= 3 -> Triple("On Track", 7, 3)
                streak >= 1 -> Triple("Starter", 3, 1)
                else -> Triple("Pemula", 1, 0)
            }
            tvBadge.text = "Badge: $badgeName ($streak Hari)"
            val span = (nextTarget - prevTarget).coerceAtLeast(1)
            val pct = (((streak - prevTarget).toFloat() / span) * 100f).toInt().coerceIn(0, 100)
            pbMilestone.progress = pct
            tvMilestoneHint.text = "Target berikutnya: $nextTarget Hari ($pct%) • tap badge"
        }

        fun refreshHistory() {
            val list = loadHistoryItems()
            containerHistory.removeAllViews()
            if (list.isEmpty()) {
                tvHistoryList.visibility = View.VISIBLE
                return
            }
            tvHistoryList.visibility = View.GONE
            val inflater = LayoutInflater.from(this)
            list.forEachIndexed { idx, entry ->
                val row = inflater.inflate(R.layout.item_note_history, containerHistory, false)
                val tvItem = row.findViewById<TextView>(R.id.tvItemNote)
                val btnDel = row.findViewById<TextView>(R.id.btnDeleteNote)
                tvItem.text = entry
                row.setOnClickListener {
                    haptic(row)
                    copyToClipboard("Catatan Anti Bandar", entry, "Catatan disalin")
                }
                btnDel.setOnClickListener {
                    haptic(btnDel)
                    val updated = list.toMutableList().apply { removeAt(idx) }
                    saveHistoryItems(updated)
                    refreshHistory()
                    Toast.makeText(this, "Catatan dihapus", Toast.LENGTH_SHORT).show()
                }
                containerHistory.addView(row)
            }
        }

        refreshStats()
        refreshHistory()

        tvBadge.setOnClickListener {
            haptic(tvBadge)
            val streak = prefs.getInt("streak", 0)
            val msg = buildString {
                appendLine(if (streak >= 1) "✅ 1 Hari — Starter" else "⬜ 1 Hari — Starter")
                appendLine(if (streak >= 3) "✅ 3 Hari — On Track" else "⬜ 3 Hari — On Track")
                appendLine(if (streak >= 7) "✅ 7 Hari — Konsisten" else "⬜ 7 Hari — Konsisten")
                appendLine(if (streak >= 30) "✅ 30 Hari — Legenda" else "⬜ 30 Hari — Legenda")
                appendLine()
                append("Pengingat: urge itu gelombang, lewat kalau dikasih jeda.")
            }
            AlertDialog.Builder(this)
                .setTitle("Milestone Streak")
                .setMessage(msg)
                .setPositiveButton("Mantap", null)
                .show()
        }

        fun bindPreset(view: View, amount: Long) {
            view.setOnClickListener {
                haptic(view)
                animateTap(view)
                etDailyDeposit.setText(formatRupiahNumber(amount))
                prefs.edit().putLong("daily_deposit", amount).apply()
                refreshStats()
            }
        }
        bindPreset(chip25k, 25000L)
        bindPreset(chip50k, 50000L)
        bindPreset(chip100k, 100000L)
        bindPreset(chip250k, 250000L)

        etDailyDeposit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isFormattingAmount) return
                isFormattingAmount = true
                val clean = parseDigits(s?.toString() ?: "")
                prefs.edit().putLong("daily_deposit", clean).apply()
                val formatted = if (clean == 0L) "" else formatRupiahNumber(clean)
                etDailyDeposit.setText(formatted)
                etDailyDeposit.setSelection(formatted.length)
                isFormattingAmount = false
                refreshStats()
            }
        })

        btnPlusDay.setOnClickListener {
            haptic(btnPlusDay)
            animateTap(btnPlusDay)
            val next = prefs.getInt("streak", 0) + 1
            prefs.edit().putInt("streak", next).apply()
            refreshStats()
        }

        btnReset.setOnClickListener {
            haptic(btnReset)
            AlertDialog.Builder(this)
                .setTitle("Reset Streak?")
                .setMessage("Streak hari bebas akan kembali ke 0. Riwayat catatan tetap aman.")
                .setNegativeButton("Batal", null)
                .setPositiveButton("Reset Streak") { _, _ ->
                    prefs.edit().putInt("streak", 0).apply()
                    refreshStats()
                }
                .show()
        }

        val savedEndTime = prefs.getLong("panic_end_ms", 0L)
        val remainingSaved = savedEndTime - System.currentTimeMillis()
        if (remainingSaved > 0L) {
            startPanicTimer(remainingSaved, btnPanic, tvPanicTimer)
        }

        btnPanic.setOnClickListener {
            haptic(btnPanic)
            animateTap(btnPanic)
            val durationMs = 5 * 60 * 1000L
            prefs.edit().putLong("panic_end_ms", System.currentTimeMillis() + durationMs).apply()
            startPanicTimer(durationMs, btnPanic, tvPanicTimer)
            showUrgeGuideSheet(btnPanic, tvPanicTimer)
        }

        btnOpenGuide.setOnClickListener {
            haptic(btnOpenGuide)
            showUrgeGuideSheet(btnPanic, tvPanicTimer)
        }

        btnSaveNote.setOnClickListener {
            haptic(btnSaveNote)
            animateTap(btnSaveNote)
            val note = etNote.text.toString().trim()
            if (note.isEmpty()) {
                Toast.makeText(this, "Tulis catatan dulu", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val stamp = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date())
            val entry = "[$stamp] $note"
            val updated = loadHistoryItems().toMutableList().apply { add(0, entry) }
            saveHistoryItems(updated)
            etNote.setText("")
            refreshHistory()
            Toast.makeText(this, "Catatan tersimpan", Toast.LENGTH_SHORT).show()
        }

        btnCopyHistory.setOnClickListener {
            haptic(btnCopyHistory)
            animateTap(btnCopyHistory)
            val list = loadHistoryItems()
            if (list.isEmpty()) {
                Toast.makeText(this, "Riwayat masih kosong", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val joined = list.joinToString("\n") { "• $it" }
            copyToClipboard("Riwayat Anti Bandar", joined, "Riwayat disalin")
        }
    }

    private fun showUrgeGuideSheet(btnPanic: Button, tvPanicTimer: TextView) {
        val dialog = BottomSheetDialog(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 44, 48, 56)
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.ios_card))
        }
        val title = TextView(this).apply {
            text = "Mode Jeda 4-7-8"
            textSize = 20f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ios_label))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        val countdown = TextView(this).apply {
            text = tvPanicTimer.text
            textSize = 15f
            setPadding(0, 12, 0, 20)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ios_blue))
        }
        sheetTimerText = countdown

        val steps = listOf(
            "Tarik napas 4 detik",
            "Tahan napas 7 detik",
            "Buang perlahan 8 detik",
            "Minum air / cuci muka",
            "Tutup tab & kunci HP sebentar"
        )
        val checks = steps.map { label ->
            CheckBox(this).apply {
                text = label
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ios_label))
                setOnCheckedChangeListener { v, _ -> haptic(v) }
            }
        }

        val btnCancelCooldown = Button(this).apply {
            text = "Batalkan Jeda"
            isAllCaps = false
            setBackgroundResource(R.drawable.bg_ios_btn_gray)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.ios_label))
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Batalkan jeda?")
                    .setMessage("Yakin mau buka kunci jeda lebih awal?")
                    .setNegativeButton("Lanjut Jeda", null)
                    .setPositiveButton("Batalkan") { _, _ ->
                        timer?.cancel()
                        prefs.edit().putLong("panic_end_ms", 0L).apply()
                        btnPanic.isEnabled = true
                        btnPanic.setTextColor(0xFFFFFFFF.toInt())
                        tvPanicTimer.text = "Dibatalkan — siap dipakai"
                        dialog.dismiss()
                    }
                    .show()
            }
        }

        box.addView(title)
        box.addView(countdown)
        checks.forEach { box.addView(it) }
        val spacer = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, 24) }
        box.addView(spacer)
        box.addView(btnCancelCooldown)

        dialog.setContentView(box)
        dialog.setOnDismissListener { sheetTimerText = null }
        dialog.show()
    }

    private fun startPanicTimer(durationMs: Long, btnPanic: Button, tvPanicTimer: TextView) {
        timer?.cancel()
        btnPanic.isEnabled = false
        btnPanic.setTextColor(ContextCompat.getColor(this, R.color.ios_secondary))

        timer = object : CountDownTimer(durationMs, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                val totalSec = millisUntilFinished / 1000L
                val min = totalSec / 60L
                val sec = totalSec % 60L
                val label = String.format(Locale.getDefault(), "Terkunci: %02d:%02d", min, sec)
                tvPanicTimer.text = label
                sheetTimerText?.text = label
            }

            override fun onFinish() {
                prefs.edit().putLong("panic_end_ms", 0L).apply()
                btnPanic.isEnabled = true
                btnPanic.setTextColor(0xFFFFFFFF.toInt())
                val done = "Jeda selesai — urge berhasil dilewati!"
                tvPanicTimer.text = done
                sheetTimerText?.text = done
                showCooldownDoneNotification()
            }
        }.start()
    }

    private fun migrateLegacyHistoryIfNeeded() {
        if (prefs.contains("history_items_json")) return
        val legacy = prefs.getString("history_list", "") ?: ""
        if (legacy.isBlank()) return
        val items = legacy.lines()
            .map { it.removePrefix("•").trim() }
            .filter { it.isNotEmpty() }
        saveHistoryItems(items)
    }

    private fun loadHistoryItems(): List<String> {
        val raw = prefs.getString("history_items_json", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveHistoryItems(items: List<String>) {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        prefs.edit().putString("history_items_json", arr.toString()).apply()
    }

    private fun copyToClipboard(label: String, text: String, toastMsg: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
    }

    private fun haptic(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun animateTap(view: View) {
        view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(75).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
        }.start()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "anti_bandar_urge",
                "Jeda Urge Anti Bandar",
                NotificationManager.IMPORTANCE_HIGH
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun showCooldownDoneNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder = NotificationCompat.Builder(this, "anti_bandar_urge")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Jeda 5 Menit Selesai")
            .setContentText("Mantap, urge berhasil ditahan. Tetap lanjutkan streak-mu!")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
        nm.notify(1001, builder.build())
    }

    private fun parseDigits(input: String): Long =
        input.filter { it.isDigit() }.toLongOrNull() ?: 0L

    private fun formatRupiahNumber(value: Long): String =
        NumberFormat.getNumberInstance(Locale("id", "ID")).format(value)

    override fun onDestroy() {
        timer?.cancel()
        sheetTimerText = null
        super.onDestroy()
    }
}
