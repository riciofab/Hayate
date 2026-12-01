package dev.tvcleaner

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var ramValueView: TextView
    private lateinit var storageValueView: TextView
    private lateinit var resultView: TextView
    private lateinit var whitelistCountView: TextView
    private lateinit var updateBtn: Button
    private var cleaning = false
    private var updateChecked = false

    private val coreProtected = setOf(
        "dev.tvcleaner",
        "com.android.systemui",
        "com.google.android.gms",
        "com.google.android.inputmethod.latin"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshStats()
        checkForUpdate()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun makeFocusDrawable(normalColor: Int, focusedColor: Int, radiusDp: Int = 10): StateListDrawable {
        val focused = GradientDrawable().apply {
            setColor(focusedColor)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(2), Color.parseColor("#4ECCA3"))
        }
        val normal = GradientDrawable().apply {
            setColor(normalColor)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), Color.parseColor("#2A3A5E"))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), focused)
            addState(intArrayOf(), normal)
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0D1321"))
            setPadding(dp(42), dp(28), dp(42), dp(24))
        }

        val title = TextView(this).apply {
            text = "Hayate 疾風"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val subtitle = TextView(this).apply {
            text = "Nettoyage rapide de la RAM en arrière-plan"
            textSize = 13f
            setTextColor(Color.parseColor("#9DB2CE"))
            setPadding(0, dp(2), 0, dp(20))
        }
        root.addView(title)
        root.addView(subtitle)

        // Stats cards
        val statsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(20))
        }

        val ramCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16213E"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#2A3A5E"))
            }
            setPadding(dp(20), dp(16), dp(20), dp(16))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = dp(12)
            }
        }
        val ramLabel = TextView(this).apply {
            text = "MÉMOIRE RAM"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#8CA0BF"))
        }
        ramValueView = TextView(this).apply {
            text = "..."
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#4ECCA3"))
            setPadding(0, dp(6), 0, 0)
        }
        ramCard.addView(ramLabel)
        ramCard.addView(ramValueView)

        val storageCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#16213E"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor("#2A3A5E"))
            }
            setPadding(dp(20), dp(16), dp(20), dp(16))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val storageLabel = TextView(this).apply {
            text = "STOCKAGE INTERNE"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#8CA0BF"))
        }
        storageValueView = TextView(this).apply {
            text = "..."
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(6), 0, 0)
        }
        storageCard.addView(storageLabel)
        storageCard.addView(storageValueView)

        statsRow.addView(ramCard)
        statsRow.addView(storageCard)
        root.addView(statsRow)

        // Primary clean button
        val cleanBtn = Button(this).apply {
            text = "Nettoyer la RAM maintenant"
            isAllCaps = false
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#0D1321"))
            background = makeFocusDrawable(Color.parseColor("#4ECCA3"), Color.parseColor("#6EE7B7"))
            setPadding(dp(24), dp(16), dp(24), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(14) }
            setOnClickListener { cleanNow() }
        }
        root.addView(cleanBtn)

        // Secondary buttons row
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }

        val whitelistBtn = Button(this).apply {
            text = "Applications protégées"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = makeFocusDrawable(Color.parseColor("#1D3557"), Color.parseColor("#2A4E80"))
            setPadding(dp(18), dp(12), dp(18), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(12) }
            setOnClickListener { showWhitelistDialog() }
        }

        val storageSettingsBtn = Button(this).apply {
            text = "Paramètres Stockage"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = makeFocusDrawable(Color.parseColor("#16213E"), Color.parseColor("#2A4E80"))
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setOnClickListener {
                try {
                    startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
                } catch (_: Exception) {
                }
            }
        }

        btnRow.addView(whitelistBtn)
        btnRow.addView(storageSettingsBtn)

        val aboutBtn = Button(this).apply {
            text = "À propos"
            isAllCaps = false
            textSize = 14f
            setTextColor(Color.WHITE)
            background = makeFocusDrawable(Color.parseColor("#16213E"), Color.parseColor("#2A4E80"))
            setPadding(dp(18), dp(12), dp(18), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(12) }
            setOnClickListener { showAboutDialog() }
        }
        btnRow.addView(aboutBtn)
        root.addView(btnRow)

        // Visible uniquement quand une release GitHub plus récente existe
        updateBtn = Button(this).apply {
            visibility = View.GONE
            isAllCaps = false
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#0D1321"))
            background = makeFocusDrawable(Color.parseColor("#F4C95D"), Color.parseColor("#FFE08A"))
            setPadding(dp(18), dp(12), dp(18), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        root.addView(updateBtn)

        whitelistCountView = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.parseColor("#8CA0BF"))
            setPadding(0, 0, 0, dp(8))
        }
        root.addView(whitelistCountView)

        resultView = TextView(this).apply {
            text = "Prêt."
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#9DB2CE"))
        }
        root.addView(resultView)

        setContentView(root)
    }

    private fun getUserWhitelist(): MutableSet<String> {
        val prefs = getSharedPreferences("tvcleaner_prefs", Context.MODE_PRIVATE)
        return prefs.getStringSet("whitelist", emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun saveUserWhitelist(set: Set<String>) {
        getSharedPreferences("tvcleaner_prefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("whitelist", set)
            .apply()
    }

    private fun getMemoryInfo(): ActivityManager.MemoryInfo {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    private fun refreshStats() {
        val mem = getMemoryInfo()
        val availMb = mem.availMem / (1024 * 1024)
        val totalMb = mem.totalMem / (1024 * 1024)
        val usedPct = if (totalMb > 0) ((totalMb - availMb) * 100 / totalMb) else 0
        ramValueView.text = "$availMb Mo libres / $totalMb Mo ($usedPct% utilisé)"

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeMb = stat.availableBytes / (1024 * 1024)
        val totalDiskMb = stat.totalBytes / (1024 * 1024)
        storageValueView.text = String.format("%.1f Go libres / %.1f Go", freeMb / 1024f, totalDiskMb / 1024f)

        val protectedSet = getUserWhitelist()
        if (protectedSet.isEmpty()) {
            whitelistCountView.text = "Applications protégées : aucune"
        } else {
            val pm = packageManager
            val names = protectedSet.map { pkg ->
                try {
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                } catch (_: Exception) {
                    pkg
                }
            }.sortedBy { it.lowercase() }
            whitelistCountView.text = "Applications protégées : ${names.joinToString(", ")}"
        }
    }

    private fun cleanNow() {
        if (cleaning) return
        cleaning = true
        resultView.setTextColor(Color.parseColor("#9DB2CE"))
        resultView.text = "Nettoyage en cours…"

        Thread {
            val res = RamCleaner.clean(applicationContext) {
                runOnUiThread {
                    resultView.text =
                        "Acceptez « Autoriser le débogage » sur la TV (cochez « Toujours autoriser »)…"
                }
            }
            runOnUiThread {
                cleaning = false
                refreshStats()
                if (res.error != null) {
                    resultView.setTextColor(Color.parseColor("#FF6B6B"))
                    resultView.text = res.error
                } else {
                    resultView.setTextColor(Color.parseColor("#4ECCA3"))
                    resultView.text =
                        "Nettoyage terminé : ${res.killedCount} app(s) fermée(s), +${res.gainedMb} Mo de RAM libérés."
                }
            }
        }.start()
    }

    private fun checkForUpdate() {
        if (updateChecked) return
        updateChecked = true
        val current = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: return
        } catch (_: Exception) {
            return
        }
        Thread {
            val release = try {
                Updater.findUpdate(applicationContext, current)
            } catch (_: Exception) {
                null // pas de réseau : on réessaiera à la prochaine ouverture
            } ?: return@Thread
            runOnUiThread {
                updateBtn.text = "Mettre à jour vers la v${release.version}"
                updateBtn.visibility = View.VISIBLE
                updateBtn.setOnClickListener { installUpdate(release) }
            }
        }.start()
    }

    private fun installUpdate(release: Updater.Release) {
        if (cleaning) return
        cleaning = true
        resultView.setTextColor(Color.parseColor("#9DB2CE"))
        resultView.text = "Installation de la v${release.version}… L'appli se fermera à la fin."

        Thread {
            val error = Updater.install(applicationContext, release) {
                runOnUiThread {
                    resultView.text =
                        "Acceptez « Autoriser le débogage » sur la TV (cochez « Toujours autoriser »)…"
                }
            }
            // Atteint seulement en cas d'échec : une installation réussie ferme l'appli.
            runOnUiThread {
                cleaning = false
                resultView.setTextColor(Color.parseColor("#FF6B6B"))
                resultView.text = error
            }
        }.start()
    }

    private fun showWhitelistDialog() {
        val pm = packageManager
        val current = getUserWhitelist()
        val userApps = pm.getInstalledApplications(PackageManager.MATCH_ALL)
            .filter {
                val pkg = it.packageName
                pkg !in coreProtected &&
                    ((it.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                        (it.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
            }
            .map { it.loadLabel(pm).toString() to it.packageName }
            .sortedBy { it.first.lowercase() }

        if (userApps.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Applications protégées")
                .setMessage("Aucune autre application utilisateur trouvée.")
                .setPositiveButton("Fermer", null)
                .show()
            return
        }

        val labels = userApps.map { "${it.first} (${it.second})" }.toTypedArray()
        val checked = BooleanArray(userApps.size) { i -> userApps[i].second in current }

        AlertDialog.Builder(this)
            .setTitle("Protéger du nettoyage")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("Enregistrer") { _, _ ->
                val updated = mutableSetOf<String>()
                for (i in userApps.indices) {
                    if (checked[i]) updated.add(userApps[i].second)
                }
                saveUserWhitelist(updated)
                refreshStats()
            }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun showAboutDialog() {
        val version = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) {
            "1.0.0"
        }

        val message = """
            Hayate 疾風 v$version
            Auteur : Riciofab

            Utilitaire ultra-léger pour Android TV permettant de libérer rapidement la RAM en arrière-plan.
            • 0 dépendance, sans publicité ni télémétrie
            • Nettoyage instantané en 1 clic depuis l'écran d'accueil
            • Re-cliquer dans les 3 secondes ouvre les réglages
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("À propos")
            .setMessage(message)
            .setPositiveButton("Fermer", null)
            .show()
    }
}
