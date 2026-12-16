package io.github.romanvht.byedpi.utility

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Куда вести пользователя за YouTube после подбора стратегии: в оригинальное приложение или в Tube Player
 * (отдельное приложение DenHaIz/Tube_player с собственным обходом; работает в мобильной сети).
 */
object YoutubeRouter {

    const val ORIGINAL_PACKAGE = "com.google.android.youtube"
    const val PLAYER_PACKAGE = "com.tube.player"
    const val PLAYER_RELEASES_URL = "https://github.com/DenHaIz/Tube_player/releases"

    /** Ручной выбор: auto, original, player. */
    const val PREF_ROUTE = "youtube_route"

    enum class Target { ORIGINAL, PLAYER, NOTHING }

    enum class Reason {
        MANUAL,
        WHITELIST,
        GOOD_STRATEGY,
        MOBILE_PLAYER,
        WEAK_STRATEGY,
        NO_STRATEGY,
    }

    data class Decision(val target: Target, val reason: Reason)

    /**
     * @param bestPercent доля успешных запросов у лучшей найденной стратегии, 0 если рабочих нет.
     */
    fun decide(context: Context, network: NetworkAdvisor.Diagnosis, bestPercent: Int): Decision {
        when (context.getPreferences().getString(PREF_ROUTE, "auto")) {
            "original" -> return Decision(Target.ORIGINAL, Reason.MANUAL)
            "player" -> return Decision(Target.PLAYER, Reason.MANUAL)
        }
        if (network.whitelisted) return Decision(Target.NOTHING, Reason.WHITELIST)
        if (bestPercent >= StrategyPicker.GOOD_SUCCESS_PERCENT) return Decision(Target.ORIGINAL, Reason.GOOD_STRATEGY)
        if (network.networkType == NetworkType.MOBILE) return Decision(Target.PLAYER, Reason.MOBILE_PLAYER)
        if (bestPercent >= StrategyPicker.MIN_SUCCESS_PERCENT) return Decision(Target.ORIGINAL, Reason.WEAK_STRATEGY)
        return Decision(Target.NOTHING, Reason.NO_STRATEGY)
    }

    fun isInstalled(context: Context, packageName: String): Boolean =
        try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    /** Открывает приложение. Возвращает false, если его нет на устройстве. */
    fun open(context: Context, target: Target): Boolean {
        val packageName = when (target) {
            Target.ORIGINAL -> ORIGINAL_PACKAGE
            Target.PLAYER -> PLAYER_PACKAGE
            Target.NOTHING -> return false
        }
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    fun openPlayerDownloadPage(context: Context) {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(PLAYER_RELEASES_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
