package com.gamblinglock

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.*
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
    }

    override fun onResume() {
        super.onResume()
        Lock.checkExpiry(this)
        Lock.enforce(this)
        render()
    }

    private fun label(s: String, size: Float = 16f) = TextView(this).apply {
        text = s; textSize = size; setPadding(0, 0, 0, 28)
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 110, 48, 48)
        }
        root.addView(label("Gambling Lock", 30f))

        when {
            Lock.isActive(this) -> {
                val end = Instant.ofEpochMilli(Lock.endMillis(this))
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm"))
                val days = (Lock.endMillis(this) - System.currentTimeMillis()) / 86_400_000L
                root.addView(label("Protection is ON.", 22f))
                root.addView(label("Gambling sites are blocked until $end ($days days left)."))
                root.addView(label("This app cannot be removed, reset or changed until then. That was your decision, and it is working."))
            }
            !Lock.isOwner(this) -> {
                root.addView(label("Setup needed", 22f))
                root.addView(label(
                    "This app is not Device Owner yet, so it is not protected. " +
                    "Follow README.md: remove accounts, connect to a computer, then run:\n\n" +
                    "adb shell dpm set-device-owner com.gamblinglock/.AdminReceiver\n\n" +
                    "Then reopen this app."))
            }
            else -> {
                root.addView(label("Choose how long. Once you confirm, it cannot be undone.", 18f))
                val choices = mutableListOf<Triple<String, Long, String>>()
                fun months(n: Long) = ZonedDateTime.now().plusMonths(n).toInstant().toEpochMilli()
                choices += Triple("1 month", months(1), "1 month")
                choices += Triple("6 months", months(6), "6 months")
                choices += Triple("1 year", months(12), "1 year")
                choices += Triple("5 years", months(60), "5 years")
                if (BuildConfig.DEBUG) {
                    choices += Triple("TEST: 5 minutes", System.currentTimeMillis() + 5 * 60_000L, "5 minutes (test)")
                }
                for ((text, end, name) in choices) {
                    root.addView(Button(this).apply {
                        this.text = text
                        setOnClickListener { confirm(name, end) }
                    })
                }
            }
        }
        setContentView(ScrollView(this).apply { addView(root) })
    }

    private fun confirm(name: String, end: Long) {
        val until = Instant.ofEpochMilli(end).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm"))
        val input = EditText(this).apply { hint = "Type LOCK to confirm" }
        AlertDialog.Builder(this)
            .setTitle("Lock for $name?")
            .setMessage("Gambling sites will be blocked until $until. You will NOT be able to remove or change this before then.")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Lock me in") { _, _ ->
                if (input.text.toString().trim() == "LOCK") {
                    Lock.start(this, end)
                    render()
                } else {
                    Toast.makeText(this, "You did not type LOCK. Nothing was changed.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }
}
