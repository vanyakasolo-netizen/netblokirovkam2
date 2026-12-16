package io.github.romanvht.byedpi.utility

import android.content.Context

/**
 * Сервис, для которого подбирается стратегия обхода: свой набор стратегий, сайтов для проверки
 * и приложений для раздельного туннелирования.
 */
enum class ServiceTarget(
    val id: String,
    private val strategiesAsset: String,
    private val siteAssets: List<String>,
    val packages: Set<String>,
) {
    TELEGRAM(
        id = "telegram",
        strategiesAsset = "proxytest_strategies.list",
        siteAssets = listOf("proxytest_telegram.sites"),
        packages = setOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.telegram.plus",
            "org.thunderdog.challegram",
            "nekox.messenger",
            "tw.nekomimi.nekogram",
            "org.forkgram.messenger",
        ),
    ),
    YOUTUBE(
        id = "youtube",
        strategiesAsset = "strategies_youtube.list",
        siteAssets = listOf("proxytest_youtube.sites", "proxytest_googlevideo.sites"),
        packages = setOf(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.music",
            "app.revanced.android.youtube",
            "app.revanced.android.apps.youtube.music",
        ),
    );

    fun loadStrategies(context: Context, sni: String): List<String> =
        readLines(context, strategiesAsset).map { it.replace("{sni}", "\"$sni\"") }

    fun loadSites(context: Context): List<String> =
        siteAssets.flatMap { readLines(context, it) }.distinct()

    companion object {
        /** Выбранный на главном экране сервис. */
        const val PREF_TARGET = "service_target"

        /** Поднимается на время подбора с главного экрана: тестер берёт списки сервиса, а не общие. */
        const val PREF_TEST_ACTIVE = "service_test_active"

        /** Ограничивать туннель приложениями выбранного сервиса. */
        const val PREF_ONLY_APPS = "service_only_apps"

        fun read(context: Context): ServiceTarget {
            val id = context.getPreferences().getString(PREF_TARGET, null)
            return entries.firstOrNull { it.id == id } ?: TELEGRAM
        }

        fun save(context: Context, target: ServiceTarget) {
            context.getPreferences().edit().putString(PREF_TARGET, target.id).apply()
        }

        private fun readLines(context: Context, asset: String): List<String> =
            context.assets.open(asset).bufferedReader().use { reader ->
                reader.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            }
    }
}
