package dev.tvcleaner

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast

class QuickCleanActivity : Activity() {
    companion object {
        private var lastCleanTimeMs: Long = 0L
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val now = SystemClock.elapsedRealtime()
        if (now - lastCleanTimeMs < 3000L) {
            lastCleanTimeMs = 0L
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }
        lastCleanTimeMs = now

        val app = applicationContext
        val main = Handler(Looper.getMainLooper())
        Thread {
            val res = RamCleaner.clean(app) {
                main.post {
                    Toast.makeText(
                        app,
                        "Hayate : acceptez « Autoriser le débogage » (cochez « Toujours autoriser »)",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            val text = if (res.error != null) {
                "Hayate : ${res.error}"
            } else {
                "Hayate : +${res.gainedMb} Mo libérés (${res.killedCount} apps)\n(Re-cliquez dans 3s pour les réglages)"
            }
            main.post {
                Toast.makeText(app, text, if (res.error != null) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
            }
        }.start()
        finish()
    }
}
