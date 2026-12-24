package org.koitharu.kotatsu.core.network

import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import okhttp3.Interceptor
import okhttp3.Response
import org.koitharu.kotatsu.core.log.AppLog
import java.io.IOException
import java.net.NoRouteToHostException

/**
 * Fails a request at once while the device has no network, instead of letting it wait for connect timeouts (and be
 * retried) on every address of the host: a history or favourites list of remote covers, or a source's page, would
 * otherwise keep sockets, threads and the radio busy for nothing.
 *
 * Two signals, because the platform's own state can lag behind or claim a network that goes nowhere (a VPN or Wi-Fi
 * that is "connected" without a route): [isOnline] (also honours the "offline check disabled" setting), and a connect
 * that just failed with ENETUNREACH, which keeps new requests failing for [UNREACHABLE_MS].
 * Hosts on the local network (a self-hosted OPDS server, a LAN proxy) are never blocked by the first signal.
 * Has to wrap [RetryInterceptor], so a request that is turned away is not retried.
 */
class OfflineInterceptor(
    private val isOnline: () -> Boolean,
) : Interceptor {

    @Volatile
    private var unreachableUntil = 0L

    @Volatile
    private var blocking = false

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host
        if (host.isLocalHost()) {
            return chain.proceed(request)
        }
        if (!isOnline() || SystemClock.elapsedRealtime() < unreachableUntil) {
            setBlocking(true)
            throw NoRouteToHostException("No network connection (${request.method} $host)")
        }
        setBlocking(false)
        try {
            return chain.proceed(request)
        } catch (e: IOException) {
            if (e.isNetworkUnreachable()) {
                unreachableUntil = SystemClock.elapsedRealtime() + UNREACHABLE_MS
            }
            throw e
        }
    }

    private fun setBlocking(value: Boolean) {
        if (blocking == value) return
        blocking = value
        AppLog.i("http") {
            if (value) "offline: requests fail at once until the network is back" else "online: requests allowed again"
        }
    }

    private companion object {

        const val UNREACHABLE_MS = 3_000L
        const val MAX_CHAIN = 32
        /** fe80::/10: fe80 to febf. */
        val LINK_LOCAL_V6 = Regex("^fe[89ab][0-9a-f]:")
        val IPV4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")

        /** localhost, a bare or `.local` name, a private / loopback / link-local IPv4 or IPv6 literal. */
        fun String.isLocalHost(): Boolean {
            val host = lowercase()
            if (host == "localhost" || host.endsWith(".local") || '.' !in host && ':' !in host) return true
            if (':' in host) {
                return host == "::1" || host.startsWith("fc") || host.startsWith("fd") ||
                    LINK_LOCAL_V6.containsMatchIn(host)
            }
            val parts = IPV4.matchEntire(host)?.groupValues?.drop(1)?.map { it.toInt() } ?: return false
            val (a, b) = parts
            return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
        }

        /** True when [this] or anything it was caused by or suppressed is a connect that failed with ENETUNREACH. */
        fun Throwable.isNetworkUnreachable(): Boolean {
            val seen = HashSet<Throwable>()
            val queue = ArrayDeque<Throwable>().also { it.add(this) }
            while (queue.isNotEmpty()) {
                val e = queue.removeFirst()
                if (!seen.add(e) || seen.size > MAX_CHAIN) continue
                if (e is ErrnoException && e.errno == OsConstants.ENETUNREACH) return true
                e.cause?.let { queue.add(it) }
                queue.addAll(e.suppressed)
            }
            return false
        }
    }
}
