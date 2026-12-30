package life.os.mobile.protection

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import life.os.mobile.core.navigation.Routes
import life.os.mobile.widget.Widgets
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

enum class VpnPhase { Off, Starting, On, Failed }
data class VpnState(val phase: VpnPhase = VpnPhase.Off, val message: String? = null)

object DnsFilter {
    internal val mutable = MutableStateFlow(VpnState())
    val state: StateFlow<VpnState> = mutable

    private fun cm(c: Context) = c.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION")
    fun otherVpnActive(c: Context): Boolean = state.value.phase != VpnPhase.On && state.value.phase != VpnPhase.Starting &&
        runCatching { cm(c).allNetworks.any { cm(c).getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true } }.getOrDefault(false)

    /** A hostname set under Private DNS sends lookups past any local DNS filter. */
    fun strictPrivateDns(c: Context): Boolean = Build.VERSION.SDK_INT >= 28 &&
        runCatching { upstream(c)?.let { cm(c).getLinkProperties(it)?.privateDnsServerName } != null }.getOrDefault(false)

    @Suppress("DEPRECATION")
    internal fun upstream(c: Context): Network? {
        val m = cm(c)
        fun ok(n: Network) = m.getNetworkCapabilities(n)?.let { it.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) } == true
        return m.activeNetwork?.takeIf(::ok) ?: m.allNetworks.firstOrNull(::ok)
    }

    fun status(config: WebConfig, s: VpnState): ProtectionStatus = when {
        s.phase == VpnPhase.On -> ProtectionStatus.Active
        s.phase == VpnPhase.Failed -> ProtectionStatus.Problem
        config.vpn && s.phase == VpnPhase.Off -> ProtectionStatus.Disconnected
        else -> ProtectionStatus.Off
    }

    fun start(c: Context) {
        WebFilter.update(c) { it.copy(vpn = true) }
        mutable.value = VpnState(VpnPhase.Starting)
        runCatching { c.startService(Intent(c, DnsFilterService::class.java)) }
            .onFailure { mutable.value = VpnState(VpnPhase.Failed, "Android didn't start the VPN.") }
    }

    fun stop(c: Context) {
        WebFilter.update(c) { it.copy(vpn = false) }
        if (state.value.phase == VpnPhase.On || state.value.phase == VpnPhase.Starting)
            runCatching { c.startService(Intent(c, DnsFilterService::class.java).setAction(DnsFilterService.STOP)) }
        mutable.value = VpnState()
    }
}

/**
 * A local VPN that receives only DNS lookups sent to its private address. All other traffic
 * bypasses it. Allowed lookups go to the network's own DNS server. Nothing is logged.
 */
class DnsFilterService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pool = Executors.newFixedThreadPool(8)
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var rules = WebRules(WebConfig(), emptySet())
    private var job: Job? = null
    private val failures = AtomicInteger()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            WebFilter.update(this) { it.copy(vpn = false) }
            shutdown(VpnState())
            return START_NOT_STICKY
        }
        // Android may start this for always-on VPN. Run only if the user turned the filter on.
        if (!WebFilter.load(this).vpn) { shutdown(VpnState()); return START_NOT_STICKY }
        if (job == null) job = scope.launch { run() }
        return START_STICKY
    }

    private fun run() {
        DnsFilter.mutable.value = VpnState(VpnPhase.Starting)
        rules = WebFilter.rules(this)
        if (DnsFilter.strictPrivateDns(this)) return shutdown(VpnState(VpnPhase.Failed, "Private DNS is set to a custom provider, which skips this filter. Set Private DNS to Automatic or Off."))
        if (forward(DnsPacket.probe("example.com")) == null) return shutdown(VpnState(VpnPhase.Failed, "Couldn't reach this network's DNS server, so the filter stayed off. Check your connection and try again."))
        val fd = runCatching {
            Builder().setSession("AMAX website filter").setMtu(4096)
                .addAddress("10.111.222.1", 32).addDnsServer("10.111.222.2").addRoute("10.111.222.2", 32)
                .addDisallowedApplication(packageName).setBlocking(true)
                .setConfigureIntent(PendingIntent.getActivity(this, 84, Widgets.openIntent(this, Routes.WebFilter), PendingIntent.FLAG_IMMUTABLE))
                .apply { if (Build.VERSION.SDK_INT >= 29) setMetered(false) }
                .establish()
        }.getOrNull() ?: return shutdown(VpnState(VpnPhase.Failed, "Android didn't allow the VPN. Turn the filter on again to approve it."))
        tun = fd
        DnsFilter.mutable.value = VpnState(VpnPhase.On)
        ProtectionNotices.vpn(this, PendingIntent.getService(this, 85, Intent(this, DnsFilterService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE))
        val watch = scope.launch { Protection.revision.drop(1).collect { rules = WebFilter.rules(this@DnsFilterService) } }
        val input = FileInputStream(fd.fileDescriptor)
        val output = FileOutputStream(fd.fileDescriptor)
        fun send(q: DnsPacket.Query, answer: ByteArray) = synchronized(output) { runCatching { output.write(DnsPacket.wrap(q, answer)) } }
        val buf = ByteArray(4096)
        val poll = arrayOf(StructPollfd().apply { this.fd = fd.fileDescriptor; events = OsConstants.POLLIN.toShort() })
        try {
            while (tun === fd) {
                // Polling lets the loop notice shutdown, since closing alone may not wake a blocked read.
                if (Os.poll(poll, 1000) == 0) continue
                if (tun !== fd) break
                val n = input.read(buf)
                if (n < 0) break
                val q = DnsPacket.parse(buf, n) ?: continue
                if (rules.domain(q.host) != null) { send(q, DnsPacket.refuse(q, 3)); continue }
                pool.execute {
                    val a = forward(q.dns)
                    if (a != null) { failures.set(0); send(q, if (a.size > 4000) DnsPacket.refuse(q, 2) else a) }
                    else {
                        send(q, DnsPacket.refuse(q, 2))
                        // Don't strand the phone without DNS.
                        if (failures.incrementAndGet() >= 12 && tun === fd && validated() && forward(DnsPacket.probe("example.com")) == null)
                            shutdown(VpnState(VpnPhase.Failed, "The network's DNS server stopped answering, so AMAX turned the filter off to keep you online."))
                    }
                }
            }
        } catch (e: Exception) {
            // Closed by shutdown or revocation.
        } finally { watch.cancel() }
        if (tun === fd) shutdown(VpnState(VpnPhase.Failed, "The VPN connection closed unexpectedly."))
    }

    private fun validated() = DnsFilter.upstream(this)?.let {
        getSystemService(ConnectivityManager::class.java).getNetworkCapabilities(it)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } == true

    private fun forward(query: ByteArray): ByteArray? {
        val net = DnsFilter.upstream(this) ?: return null
        val servers: List<InetAddress> = getSystemService(ConnectivityManager::class.java).getLinkProperties(net)?.dnsServers.orEmpty()
        for (s in servers.take(3)) {
            val answer = runCatching {
                DatagramSocket().use { sock ->
                    protect(sock)
                    net.bindSocket(sock)
                    sock.soTimeout = 2500
                    sock.connect(s, 53)
                    sock.send(DatagramPacket(query, query.size))
                    val r = DatagramPacket(ByteArray(4096), 4096)
                    sock.receive(r)
                    r.data.copyOf(r.length).takeIf { it.size >= 12 && it[0] == query[0] && it[1] == query[1] }
                }
            }.getOrNull()
            if (answer != null) return answer
        }
        return null
    }

    @Synchronized private fun shutdown(state: VpnState) {
        val fd = tun
        tun = null
        job = null
        runCatching { fd?.close() }
        ProtectionNotices.clear(this, ProtectionNotices.VPN_ID)
        DnsFilter.mutable.value = state
        stopSelf()
    }

    override fun onRevoke() = shutdown(VpnState(VpnPhase.Failed, "Android or another VPN app disconnected the filter."))

    override fun onDestroy() {
        if (tun != null) shutdown(VpnState())
        scope.cancel()
        pool.shutdownNow()
        super.onDestroy()
    }

    companion object { const val STOP = "life.os.mobile.protection.STOP_VPN" }
}
