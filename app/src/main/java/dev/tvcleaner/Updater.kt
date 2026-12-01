package dev.tvcleaner

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Mise à jour via les releases GitHub : la dernière release doit porter un tag
 * de version ("v1.2.0") et contenir l'APK en pièce jointe.
 */
object Updater {
    private const val REPO = "riciofab/Hayate"
    private const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    private const val DOWNLOAD_PREFIX = "https://github.com/$REPO/releases/download/"
    private const val APK_NAME = "update.apk"

    data class Release(val version: String, val apkUrl: String)

    /**
     * Renvoie la dernière release si elle est plus récente que [currentVersion],
     * sinon null. Bloquant (réseau) : à appeler hors du thread principal.
     */
    fun findUpdate(context: Context, currentVersion: String): Release? {
        // Reste d'une mise à jour précédente
        context.getExternalFilesDir(null)?.let { File(it, APK_NAME).delete() }

        val conn = open(LATEST_URL)
        try {
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != 200) return null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val version = json.getString("tag_name").removePrefix("v")
            if (!isNewer(version, currentVersion)) return null

            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val url = asset.getString("browser_download_url")
                if (asset.getString("name").endsWith(".apk") && url.startsWith(DOWNLOAD_PREFIX)) {
                    return Release(version, url)
                }
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Télécharge l'APK puis l'installe via le démon adb local (installation
     * silencieuse, sans passer par "sources inconnues"). En cas de succès,
     * Android ferme l'appli pendant l'installation : cette fonction ne revient
     * alors pas. Sinon, renvoie le message d'erreur à afficher.
     */
    fun install(context: Context, release: Release, onAuthPrompt: () -> Unit = {}): String? {
        val dir = context.getExternalFilesDir(null) ?: return "Stockage indisponible pour le téléchargement."
        val apk = File(dir, APK_NAME)
        try {
            val conn = open(release.apkUrl)
            try {
                if (conn.responseCode != 200) return "Téléchargement impossible (HTTP ${conn.responseCode})."
                conn.inputStream.use { input -> apk.outputStream().use { input.copyTo(it) } }
            } finally {
                conn.disconnect()
            }
            if (apk.length() == 0L) return "Téléchargement vide."

            val output = AdbClient(context.filesDir).use { adb ->
                adb.connect(onAuthPrompt = onAuthPrompt)
                // Le shell adb peut lire le dossier externe de l'appli ; l'APK est
                // envoyé à pm par l'entrée standard, seule voie fiable depuis /sdcard.
                adb.shell("cat '${apk.absolutePath}' | pm install -r -S ${apk.length()}", 120_000)
            }
            // Si on arrive ici, l'installation a échoué (sinon l'appli aurait été fermée).
            return "Installation refusée : ${output.trim().ifEmpty { "raison inconnue" }}"
        } catch (_: ConnectException) {
            return "ADB local injoignable. Activez le débogage réseau (port 5555) sur la TV."
        } catch (_: SocketTimeoutException) {
            return "Délai dépassé pendant la mise à jour."
        } catch (e: Exception) {
            return "Erreur de mise à jour : ${e.message ?: e.javaClass.simpleName}"
        } finally {
            apk.delete()
        }
    }

    /** Compare deux versions numériques de type "1.2.0". */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = candidate.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    private fun open(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8000
        conn.readTimeout = 15000
        conn.setRequestProperty("User-Agent", "Hayate")
        return conn
    }
}
