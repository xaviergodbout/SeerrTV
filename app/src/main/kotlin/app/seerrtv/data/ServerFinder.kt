package app.seerrtv.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

/** Looks for Seerr on its default port on the TV's own home network. */
object ServerFinder {
    private val http = OkHttpClient.Builder()
        .connectTimeout(700, TimeUnit.MILLISECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    suspend fun find(hosts: List<String> = neighbours(), port: Int = 5055): List<String> = coroutineScope {
        val gate = Semaphore(48)
        hosts.map { host -> async { gate.withPermit { probe("http://$host:$port") } } }.awaitAll().filterNotNull()
    }

    private suspend fun probe(url: String): String? = try {
        val response = http.newCall(Request.Builder().url("$url/api/v1/settings/public").build()).await()
        withContext(Dispatchers.IO) {
            response.use { r -> url.takeIf { r.isSuccessful && r.body?.string().orEmpty().contains("applicationTitle") } }
        }
    } catch (_: IOException) {
        null
    }

    private fun neighbours(): List<String> = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .flatMap { address ->
                val prefix = address.hostAddress.orEmpty().substringBeforeLast('.')
                (1..254).map { "$prefix.$it" }
            }
            .distinct()
    } catch (_: IOException) {
        emptyList()
    }
}
