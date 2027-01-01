package org.koitharu.kotatsu.core.network

import android.os.SystemClock
import android.system.ErrnoException
import android.system.OsConstants
import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import org.koitharu.kotatsu.core.log.AppLog
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.util.concurrent.ConcurrentHashMap

/**
 * Fails a request at once while the device has no network, instead of letting it wait for connect timeouts (and be
 * retried) on every address of the host: a history or favourites list of remote covers, or a source's page, would
 * otherwise keep sockets, threads and the radio busy for nothing.
 *
 * Two signals, because the platform's own state can lag behind or claim a network that goes nowhere (a VPN or Wi-Fi
 * that is "connected" without a route): [isOnline] (also honours the "offline check disabled" setting), and a connect
 * that just failed with ENETUNREACH, which keeps new requests to that host failing for [UNREACHABLE_MS].
 * A VPN tunnel can also stall while the platform still reports a network: see [VpnTunnelHealth]. A request that asks
 * for a fresh answer is then let through, so a manual refresh finds out that the tunnel is back.
 * Hosts on the local network (a self-hosted OPDS server, a LAN proxy, Tailscale) are never blocked.
 * A GET or HEAD that is turned away is still answered from the HTTP cache when it holds the response.
 * Has to wrap [RetryInterceptor], so a request that is turned away is not retried.
 */
class OfflineInterceptor(
    private val isOnline: () -> Boolean,
    private val isVpn: () -> Boolean,
) : Interceptor {

    private val tunnel = VpnTunnelHealth(SystemClock::elapsedRealtime)

    private val unreachable = ConcurrentHashMap<String, Long>()

    @Volatile
    private var blocking = false

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val host = request.url.host
        if (host.isLocalHost()) {
            return chain.proceed(request)
        }
        val online = isOnline()
        setBlocking(!online)
        // isVpn() asks the system, so only once the tunnel tracker has tripped.
        val isStalled = online && tunnel.isStalled() && !request.cacheControl.noCache && isVpn()
        if (!online || isStalled || isCoolingDown(host)) {
            return fromCacheOrFail(chain, request, host)
        }
        try {
            val response = chain.proceed(request)
            if (response.networkResponse != null) {
                tunnel.recordSuccess()
            }
            return response
        } catch (e: IOException) {
            if (e.isConnectionFailure() && isVpn()) {
                tunnel.recordFailure(host)
            }
            if (e.isNetworkUnreachable()) {
                markUnreachable(host)
            }
            throw e
        }
    }

    /** Offline: a cached response (even a stale one) beats an error; the cache answers 504 when it has none. */
    private fun fromCacheOrFail(chain: Interceptor.Chain, request: Request, host: String): Response {
        val cacheControl = request.cacheControl
        // A caller that asked for a fresh answer (the parsers manifest check) gets the failure, not a stale copy.
        val mayUseCache = !cacheControl.noCache && !cacheControl.noStore
        if (mayUseCache && (request.method == "GET" || request.method == "HEAD")) {
            val cached = chain.proceed(request.newBuilder().cacheControl(CacheControl.FORCE_CACHE).build())
            if (cached.code != HTTP_UNSATISFIABLE) return cached
            cached.close()
        }
        throw NoRouteToHostException("No network connection (${request.method} $host)")
    }

    private fun isCoolingDown(host: String): Boolean {
        val until = unreachable[host] ?: return false
        if (SystemClock.elapsedRealtime() < until) return true
        unreachable.remove(host, until)
        return false
    }

    @Synchronized
    private fun markUnreachable(host: String) {
        val now = SystemClock.elapsedRealtime()
        if (unreachable.size >= MAX_HOSTS) {
            unreachable.values.removeAll { it <= now }
            if (unreachable.size >= MAX_HOSTS) {
                unreachable.entries.minByOrNull { it.value }?.let { unreachable.remove(it.key, it.value) }
            }
        }
        unreachable[host] = now + UNREACHABLE_MS
    }

    private fun setBlocking(value: Boolean) {
        if (blocking == value) return
        blocking = value
        AppLog.i("http") {
            if (value) "offline: requests fail at once until the network is back" else "online: requests allowed again"
        }
    }

    internal companion object {

        private const val UNREACHABLE_MS = 3_000L
        private const val MAX_HOSTS = 64
        private const val HTTP_UNSATISFIABLE = 504

        /** fe80::/10: fe80 to febf. */
        private val LINK_LOCAL_V6 = Regex("^fe[89ab][0-9a-f]:")
        private val IPV4 = Regex("""(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})""")

        private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".lan", ".home.arpa", ".internal", ".ts.net")

        /** localhost, a bare or LAN-only name, a private / loopback / link-local IPv4 or IPv6 literal. */
        fun String.isLocalHost(): Boolean {
            val host = lowercase().removeSuffix(".")
            return when {
                host == "localhost" || LOCAL_SUFFIXES.any { host.endsWith(it) } -> true
                ':' in host -> host.isLocalIpv6()
                '.' !in host -> true
                else -> host.isLocalIpv4()
            }
        }

        private fun String.isLocalIpv6(): Boolean = when {
            this == "::1" || this == "::" -> true
            startsWith("::ffff:") && '.' in this -> removePrefix("::ffff:").isLocalIpv4()
            else -> startsWith("fc") || startsWith("fd") || LINK_LOCAL_V6.containsMatchIn(this)
        }

        private fun String.isLocalIpv4(): Boolean {
            val parts = IPV4.matchEntire(this)?.groupValues?.drop(1)?.map { it.toInt() } ?: return false
            val (a, b) = parts
            return a == 0 || a == 10 || a == 127 || (a == 100 && b in 64..127) || (a == 169 && b == 254) ||
                (a == 172 && b in 16..31) || (a == 192 && b == 168)
        }
    }
}

/**
 * Spots a VPN tunnel that swallows every connection while the network under it looks fine. Connects to
 * [MIN_FAILED_HOSTS] different hosts must fail within [WINDOW_MS] with no success in between, so one dead source never
 * counts, and the verdict expires after [STALL_MS].
 */
internal class VpnTunnelHealth(private val clock: () -> Long) {

    private val failures = HashMap<String, Long>()

    @Volatile
    private var stalledUntil = 0L

    fun isStalled(): Boolean = stalledUntil != 0L && clock() < stalledUntil

    @Synchronized
    fun recordFailure(host: String) {
        val now = clock()
        failures.values.removeAll { now - it > WINDOW_MS }
        failures[host] = now
        if (failures.size >= MIN_FAILED_HOSTS) {
            stalledUntil = now + STALL_MS
            failures.clear()
        }
    }

    @Synchronized
    fun recordSuccess() {
        stalledUntil = 0L
        failures.clear()
    }

    private companion object {

        const val MIN_FAILED_HOSTS = 2

        // Long enough for two hosts in a row to go through their connect timeouts and retries
        const val WINDOW_MS = 90_000L
        const val STALL_MS = 15_000L
    }
}

private const val MAX_CAUSE_CHAIN = 32

/**
 * True when [this] or anything it was caused by is a connect that failed with ENETUNREACH. Suppressed exceptions are
 * left out: OkHttp attaches the routes that failed after the first one to it, and the thrown failure alone says what
 * the call ended with.
 */
internal fun Throwable.isNetworkUnreachable(): Boolean {
    var e: Throwable? = this
    var depth = 0
    while (e != null && depth++ < MAX_CAUSE_CHAIN) {
        if (e is ErrnoException && e.errno == OsConstants.ENETUNREACH) return true
        val next = e.cause
        e = if (next === e) null else next
    }
    return false
}

/**
 * The request never reached the server: routing or connecting failed. A read timeout does not count, nor does a
 * refused connection (something answered) or an unknown host (one dead domain looks the same).
 */
internal fun Throwable.isConnectionFailure(): Boolean {
    if (isNetworkUnreachable()) return true
    // OkHttp wraps the refusal, so its text is further down the chain
    val causes = generateSequence(this) { it.cause?.takeIf { cause -> cause !== it } }.take(MAX_CAUSE_CHAIN)
    if (causes.any { it.message?.contains("refused", ignoreCase = true) == true }) return false
    var e: Throwable? = this
    var depth = 0
    while (e != null && depth++ < MAX_CAUSE_CHAIN) {
        if (e is ConnectException) return true
        if (e is NoRouteToHostException) return true
        if (e is SocketTimeoutException && e.message?.contains("connect", ignoreCase = true) == true) return true
        val next = e.cause
        e = if (next === e) null else next
    }
    return false
}
