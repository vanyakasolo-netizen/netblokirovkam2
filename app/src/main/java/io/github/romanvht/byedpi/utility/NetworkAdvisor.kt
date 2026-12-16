package io.github.romanvht.byedpi.utility

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Что за сеть у пользователя: Wi-Fi или мобильная и не включён ли «белый список».
 *
 * Режим «белого списка» (мобильный интернет в РФ): пропускаются только адреса из списка, соединение с
 * зарубежным адресом не устанавливается вообще. Обход DPI тут бессилен, и перебирать стратегии бессмысленно.
 * Признак (идея и список адресов из Tube Player, GPL-3.0): российские сайты открывают TCP, а ни один из крупных
 * зарубежных адресов — нет. Если нет связи совсем, это не белый список.
 */
object NetworkAdvisor {

    data class Diagnosis(val networkType: NetworkType, val whitelisted: Boolean)

    private val domestic = listOf("ya.ru", "vk.com", "gosuslugi.ru", "sberbank.ru")
    private val foreign = listOf("8.8.8.8", "1.1.1.1", "9.9.9.9", "151.101.1.69", "140.82.112.3")
    private const val PORT = 443
    private const val TIMEOUT_MS = 3000

    suspend fun diagnose(context: Context): Diagnosis {
        val type = NetworkProfileUtils.getCurrentNetworkType(context)
        // Белый список бывает только в мобильной сети, на Wi-Fi не проверяем.
        if (type != NetworkType.MOBILE) return Diagnosis(type, whitelisted = false)
        return Diagnosis(type, whitelisted = checkWhitelist())
    }

    private suspend fun checkWhitelist(): Boolean = withContext(Dispatchers.IO) {
        coroutineScope {
            val foreignJobs = foreign.map { ip ->
                async { runCatching { tcp(InetAddress.getByName(ip)) }.getOrDefault(false) }
            }
            val domesticJobs = domestic.map { host ->
                async {
                    runCatching {
                        InetAddress.getAllByName(host)
                            .filter { !it.isLoopbackAddress && !it.isAnyLocalAddress }
                            .take(2)
                            .any { tcp(it) }
                    }.getOrDefault(false)
                }
            }
            val domesticOk = domesticJobs.awaitAll().any { it }
            val foreignOk = foreignJobs.awaitAll().any { it }
            domesticOk && !foreignOk
        }
    }

    private fun tcp(address: InetAddress): Boolean =
        Socket().use {
            it.connect(InetSocketAddress(address, PORT), TIMEOUT_MS)
            true
        }
}
