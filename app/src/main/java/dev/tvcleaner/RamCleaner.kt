package dev.tvcleaner

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import java.net.ConnectException
import java.net.SocketTimeoutException

/** @param error message à afficher si le nettoyage n'a pas pu se faire, sinon null. */
data class CleanResult(val killedCount: Int, val gainedMb: Long, val error: String? = null)

object RamCleaner {
    val coreProtected = setOf(
        "dev.tvcleaner",
        "com.android.systemui",
        "com.google.android.gms",
        "com.google.android.inputmethod.latin"
    )

    private val safePackageName = Regex("^[A-Za-z0-9._]+$")

    fun getUserWhitelist(context: Context): MutableSet<String> {
        val prefs = context.getSharedPreferences("tvcleaner_prefs", Context.MODE_PRIVATE)
        return prefs.getStringSet("whitelist", emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    fun saveUserWhitelist(context: Context, set: Set<String>) {
        context.getSharedPreferences("tvcleaner_prefs", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("whitelist", set)
            .apply()
    }

    fun getMemoryInfo(context: Context): ActivityManager.MemoryInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
    }

    /**
     * Tue les processus en arrière-plan des applis non protégées.
     *
     * Passe par le démon adb local : depuis les correctifs de sécurité Android,
     * ActivityManager.killBackgroundProcesses() est refusé aux applis normales.
     * Bloquant (réseau) : à appeler hors du thread principal.
     *
     * @param onAuthPrompt appelé (hors thread principal) quand la TV demande
     *        d'autoriser le débogage pour cette appli.
     */
    @Synchronized
    fun clean(context: Context, onAuthPrompt: () -> Unit = {}): CleanResult {
        val protected = coreProtected + getUserWhitelist(context)
        val targets = context.packageManager.getInstalledApplications(PackageManager.MATCH_ALL)
            .filter { app ->
                val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isUpdatedSystem = (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
                app.packageName !in protected && (!isSystem || isUpdatedSystem)
            }
            .map { it.packageName }
            .filter { safePackageName.matches(it) }

        var authPrompted = false
        try {
            AdbClient(context.filesDir).use { adb ->
                adb.connect(onAuthPrompt = {
                    authPrompted = true
                    onAuthPrompt()
                })

                val beforeMb = getMemoryInfo(context).availMem / (1024 * 1024)
                val running = runningPackages(adb, targets)
                if (running.isEmpty()) return CleanResult(0, 0)

                // "kill" ne touche que les processus en arrière-plan : l'appli
                // au premier plan et les services actifs sont épargnés.
                adb.shell(running.joinToString("; ") { "cmd activity kill $it" })
                Thread.sleep(700)

                val killed = running.size - runningPackages(adb, running).size
                val afterMb = getMemoryInfo(context).availMem / (1024 * 1024)
                return CleanResult(killed, (afterMb - beforeMb).coerceAtLeast(0))
            }
        } catch (_: ConnectException) {
            return CleanResult(0, 0, "ADB local injoignable. Activez le débogage réseau (port 5555) sur la TV.")
        } catch (_: SocketTimeoutException) {
            val msg = if (authPrompted) "Autorisation de débogage non accordée sur la TV."
            else "ADB local ne répond pas."
            return CleanResult(0, 0, msg)
        } catch (e: Exception) {
            return CleanResult(0, 0, "Erreur ADB : ${e.message ?: e.javaClass.simpleName}")
        }
    }

    /** Parmi [candidates], les paquets ayant au moins un processus vivant. */
    private fun runningPackages(adb: AdbClient, candidates: List<String>): List<String> {
        val alive = adb.shell("ps -A -o NAME").lineSequence()
            .map { it.trim().substringBefore(':') }
            .toSet()
        return candidates.filter { it in alive }
    }
}
