package io.nekohasekai.sagernet.bg

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ProxyInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import io.nekohasekai.sagernet.*
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.database.RouteDnsSettings
import io.nekohasekai.sagernet.database.RouteManager
import io.nekohasekai.sagernet.ktx.*
import io.nekohasekai.sagernet.outbound.config.GeneratorSettings
import io.nekohasekai.sagernet.route.OutboundIds
import io.nekohasekai.sagernet.route.RouteRule
import io.nekohasekai.sagernet.ui.VpnRequestActivity
import io.nekohasekai.sagernet.utils.PackageCache
import io.nekohasekai.sagernet.utils.PlatformNotifications
import io.throneproj.mobile.TunOptions
import java.util.regex.PatternSyntaxException
import android.net.VpnService as BaseVpnService

class VpnService : BaseVpnService(),
    BaseService.Interface {

    companion object {

        const val PRIVATE_VLAN4_CLIENT = "172.19.0.1"
        const val PRIVATE_VLAN4_ROUTER = "172.19.0.2"
        const val FAKEDNS_VLAN4_CLIENT = "198.18.0.0"
        const val FAKEDNS_VLAN6_CLIENT = "2001:db8::"
        const val PRIVATE_VLAN6_CLIENT = "fdfe:dcba:9876::1"
        const val PRIVATE_VLAN6_ROUTER = "fdfe:dcba:9876::2"

        // Husi's app-written route list: every public IPv4 range, so the private ranges stay outside the VPN.
        val HUSI_PRIVATE_ROUTES = listOf(
            "1.0.0.0/8",
            "2.0.0.0/7",
            "4.0.0.0/6",
            "8.0.0.0/7",
            "11.0.0.0/8",
            "12.0.0.0/6",
            "16.0.0.0/4",
            "32.0.0.0/3",
            "64.0.0.0/3",
            "96.0.0.0/6",
            "100.0.0.0/10",
            "100.128.0.0/9",
            "101.0.0.0/8",
            "102.0.0.0/7",
            "104.0.0.0/5",
            "112.0.0.0/5",
            "120.0.0.0/6",
            "124.0.0.0/7",
            "126.0.0.0/8",
            "128.0.0.0/3",
            "160.0.0.0/5",
            "168.0.0.0/8",
            "169.0.0.0/9",
            "169.128.0.0/10",
            "169.192.0.0/11",
            "169.224.0.0/12",
            "169.240.0.0/13",
            "169.248.0.0/14",
            "169.252.0.0/15",
            "169.255.0.0/16",
            "170.0.0.0/7",
            "172.0.0.0/12",
            "172.32.0.0/11",
            "172.64.0.0/10",
            "172.128.0.0/9",
            "173.0.0.0/8",
            "174.0.0.0/7",
            "176.0.0.0/4",
            "192.0.1.0/24",
            "192.0.3.0/24",
            "192.0.4.0/22",
            "192.0.8.0/21",
            "192.0.16.0/20",
            "192.0.32.0/19",
            "192.0.64.0/18",
            "192.0.128.0/17",
            "192.1.0.0/16",
            "192.2.0.0/15",
            "192.4.0.0/14",
            "192.8.0.0/13",
            "192.16.0.0/12",
            "192.32.0.0/11",
            "192.64.0.0/12",
            "192.80.0.0/13",
            "192.88.0.0/18",
            "192.88.64.0/19",
            "192.88.96.0/23",
            "192.88.98.0/24",
            "192.88.100.0/22",
            "192.88.104.0/21",
            "192.88.112.0/20",
            "192.88.128.0/17",
            "192.89.0.0/16",
            "192.90.0.0/15",
            "192.92.0.0/14",
            "192.96.0.0/11",
            "192.128.0.0/11",
            "192.160.0.0/13",
            "192.169.0.0/16",
            "192.170.0.0/15",
            "192.172.0.0/14",
            "192.176.0.0/12",
            "192.192.0.0/10",
            "193.0.0.0/8",
            "194.0.0.0/7",
            "196.0.0.0/7",
            "198.0.0.0/12",
            "198.16.0.0/15",
            "198.20.0.0/14",
            "198.24.0.0/13",
            "198.32.0.0/12",
            "198.48.0.0/15",
            "198.50.0.0/16",
            "198.51.0.0/18",
            "198.51.64.0/19",
            "198.51.96.0/22",
            "198.51.101.0/24",
            "198.51.102.0/23",
            "198.51.104.0/21",
            "198.51.112.0/20",
            "198.51.128.0/17",
            "198.52.0.0/14",
            "198.56.0.0/13",
            "198.64.0.0/10",
            "198.128.0.0/9",
            "199.0.0.0/8",
            "200.0.0.0/7",
            "202.0.0.0/8",
            "203.0.0.0/18",
            "203.0.64.0/19",
            "203.0.96.0/20",
            "203.0.112.0/24",
            "203.0.114.0/23",
            "203.0.116.0/22",
            "203.0.120.0/21",
            "203.0.128.0/17",
            "203.1.0.0/16",
            "203.2.0.0/15",
            "203.4.0.0/14",
            "203.8.0.0/13",
            "203.16.0.0/12",
            "203.32.0.0/11",
            "203.64.0.0/10",
            "203.128.0.0/9",
            "204.0.0.0/6",
            "208.0.0.0/4",
        )

    }

    var conn: ParcelFileDescriptor? = null

    private var wakeLock: PowerManager.WakeLock? = null

    private var metered = false

    override var upstreamInterfaceName: String? = null

    override suspend fun startProcesses() {
        DataStore.vpnService = this
        super.startProcesses() // launch proxy instance
        VpnTrafficProbe.start(this)
        if (DataStore.acquireWakeLock) {
            if (wakeLock == null) {
                wakeLock = SagerNet.power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nettest:vpn")
                    .apply { setReferenceCounted(false); acquire() }
            }
        } else {
            wakeLock?.let {
                if (it.isHeld) it.release()
                wakeLock = null
            }
        }
    }

    @Suppress("EXPERIMENTAL_API_USAGE")
    override suspend fun killProcesses(): Throwable? {
        VpnTrafficProbe.stop()
        val currentConnection = conn
        var cleanupError: Throwable? = null
        Logs.i(
            "VpnLifecycleTrace stage=tun-close begin " +
                "hasConnection=${currentConnection != null}"
        )
        try {
            currentConnection?.close()
            Logs.i("VpnLifecycleTrace stage=tun-close success")
        } catch (error: Throwable) {
            Logs.w(
                "VpnLifecycleTrace stage=tun-close failed " +
                    "type=${error.javaClass.name} message=${error.message}"
            )
            cleanupError = error
        } finally {
            conn = null
        }
        super.killProcesses()?.let { error ->
            if (cleanupError == null) {
                cleanupError = error
            } else if (cleanupError !== error) {
                cleanupError?.addSuppressed(error)
            }
        }
        wakeLock?.let {
            if (it.isHeld) it.release()
            wakeLock = null
        }
        Logs.i(
            "VpnLifecycleTrace stage=kill done hasCleanupError=${cleanupError != null}"
        )
        return cleanupError
    }

    override fun onBind(intent: Intent) = when (intent.action) {
        SERVICE_INTERFACE -> super<BaseVpnService>.onBind(intent)
        else -> super<BaseService.Interface>.onBind(intent)
    }

    override val data = BaseService.Data(this)
    override val tag = "SagerNetVpnService"
    override fun createNotification(profileName: String) =
        ServiceNotification(this, profileName, "service-vpn")

    private fun isAlwaysOnVpn(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && runCatching { isAlwaysOn }.getOrDefault(false)

    override fun onNoProfile() {
        if (isAlwaysOnVpn()) PlatformNotifications.alwaysOnNoProfile(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The system starts an always-on VPN whatever the service mode says; the rest of the app follows the mode.
        if (DataStore.serviceMode != Key.MODE_VPN && isAlwaysOnVpn()) DataStore.serviceMode = Key.MODE_VPN
        val vpnMode = DataStore.serviceMode == Key.MODE_VPN
        if (vpnMode && prepare(this) == null) return super<BaseService.Interface>.onStartCommand(intent, flags, startId)
        // Started as a foreground service: stopping before startForeground crashes the process (see startProxy).
        if (data.notification == null) data.notification = createNotification("")
        if (vpnMode) {
            startActivity(Intent(this, VpnRequestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        stopRunner()
        return Service.START_NOT_STICKY
    }

    inner class NullConnectionException : NullPointerException(),
        BaseService.ExpectedException {
        override fun getLocalizedMessage() = getString(R.string.reboot_required)
    }

    // The builder is written from the app settings, as in Husi: the core callback signature carries
    // TunOptions (the core is an external AAR), but its layout fields no longer decide the interface.
    @Suppress("UNUSED_PARAMETER")
    fun openTun(options: TunOptions): Int {
        if (prepare(this) != null) error("android: missing VPN permission")
        val ipv6 = DataStore.vpnIpv6
        val builder = Builder()
            .setConfigureIntent(SagerNet.configureIntent(this))
            .setSession(getString(R.string.app_name))
            .setMtu(DataStore.vpnMtu)

        builder.addAddress(PRIVATE_VLAN4_CLIENT, 30)
        builder.addDnsServer(PRIVATE_VLAN4_ROUTER)
        if (ipv6) {
            builder.addAddress(PRIVATE_VLAN6_CLIENT, 126)
            builder.addDnsServer(PRIVATE_VLAN6_ROUTER)
        }

        if (!DataStore.disablePrivateRangeBypass) {
            for (cidr in HUSI_PRIVATE_ROUTES) {
                builder.addRoute(cidr.substringBefore("/"), cidr.substringAfter("/").toInt())
            }
            builder.addRoute(PRIVATE_VLAN4_ROUTER, 32)
            // The fakeip ranges the generated config uses (ConfigGenerator's dns-fake server).
            val dns = RouteDnsSettings.current().first
            if (dns.fakeDns) {
                builder.addRoute(FAKEDNS_VLAN4_CLIENT, 15)
                if (ipv6 && !dns.fakeIpDisableIpv6) builder.addRoute(FAKEDNS_VLAN6_CLIENT, 32)
            }
            if (ipv6) builder.addRoute("2000::", 3)
        } else {
            builder.addRoute("0.0.0.0", 0)
            if (ipv6) builder.addRoute("::", 0)
        }

        if (DataStore.proxyApps) {
            val bypass = DataStore.bypass
            val apps = GeneratorSettings.splitLines(DataStore.individual).toMutableSet()
            // Rules matching an app only work if that app's traffic enters the VPN.
            val ruleApps = ruleApps()
            if (bypass) apps.removeAll(ruleApps) else apps.addAll(ruleApps)
            // This app always uses the VPN in allow mode and is never disallowed in bypass mode; without
            // the mixed inbound its own proxied requests (subscriptions, downloads) count on the tun
            // carrying them (HTTPRequestHelper RequestUsesMixedInbound).
            apps.remove(packageName)
            if (!bypass) apps.add(packageName)
            for (app in apps) {
                try {
                    if (bypass) builder.addDisallowedApplication(app) else builder.addAllowedApplication(app)
                } catch (_: PackageManager.NameNotFoundException) {
                }
            }
        }

        // ProxyInfo carries no credentials: apps would only get 407 from a mixed inbound with users.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && DataStore.appendHttpProxy &&
            !DataStore.mixedInboundDisabled && !DataStore.inboundAuth
        ) {
            builder.setHttpProxy(
                ProxyInfo.buildDirectProxy(
                    "127.0.0.1",
                    DataStore.inboundSocksPort,
                    GeneratorSettings.splitLines(DataStore.httpProxyBypass),
                )
            )
        }

        // Apps may then bind sockets to the underlying network themselves; FCM does this for its push channel.
        if (DataStore.allowBypass) builder.allowBypass()
        metered = DataStore.meteredNetwork
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) builder.setMetered(metered)
        val connection = builder.establish() ?: throw NullConnectionException()
        conn = connection
        return connection.fd
    }

    /**
     * The apps the running route profile matches by package name or package-name regex, from rules that
     * are neither disabled nor inverted and do not route direct (a direct rule needs no tun entry, as in
     * Husi's ruleApps). Empty for a custom full config, which has no route profile.
     */
    private fun ruleApps(): Set<String> {
        val routeId = DataStore.runningRouteId
        if (routeId <= 0L) return emptySet()
        val rules = RouteManager.get(routeId)?.rules ?: return emptySet()
        val names = LinkedHashSet<String>()
        val regexes = ArrayList<String>()
        for (rule in rules) {
            if (rule.disabled || rule.invert) continue
            val action = rule.effectiveAction()
            if ((action == "route" || action == "bypass") && rule.outbound_id == OutboundIds.DIRECT) continue
            for (name in rule.package_name) {
                val pkg = name.trim()
                if (pkg.isNotEmpty() && pkg != RouteRule.UNKNOWN_PACKAGE) names.add(pkg)
            }
            for (regex in rule.package_name_regex) {
                val text = regex.trim()
                if (text.isNotEmpty()) regexes.add(text)
            }
        }
        if (regexes.isEmpty()) return names
        val compiled = regexes.mapNotNull { text ->
            try {
                Regex(text)
            } catch (e: PatternSyntaxException) {
                Logs.w("Skip invalid package name regex: $text", e)
                null
            }
        }
        if (compiled.isEmpty()) return names
        for (app in PackageCache.snapshot().installedPackages.keys) {
            if (compiled.any { it.containsMatchIn(app) }) names.add(app)
        }
        return names
    }

    override fun onRevoke() = stopRunner()

    override fun onDestroy() {
        DataStore.vpnService = null
        super.onDestroy()
        data.binder.close()
    }
}
