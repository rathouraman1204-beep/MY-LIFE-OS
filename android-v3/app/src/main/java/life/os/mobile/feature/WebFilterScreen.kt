package life.os.mobile.feature

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import life.os.mobile.app.*
import life.os.mobile.core.common.*
import life.os.mobile.core.database.*
import life.os.mobile.core.designsystem.*
import life.os.mobile.core.navigation.*

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import life.os.mobile.protection.*

@Composable
internal fun WebFilterContent(v: ProtectionView) {
    val context = LocalContext.current
    val actions = LocalActions.current
    val open = rememberSettingsOpener()
    val vpn by DnsFilter.state.collectAsState()
    val config = remember(v.tick) { WebFilter.load(context) }
    val other = remember(v.tick, vpn) { DnsFilter.otherVpnActive(context) }
    val privateDns = remember(v.tick, vpn) { DnsFilter.strictPrivateDns(context) }
    var count by remember { mutableIntStateOf(WebFilter.listSize) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var locked by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(config.adult) { if (config.adult) { withContext(Dispatchers.IO) { WebFilter.rules(context) }; count = WebFilter.listSize } }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) DnsFilter.start(context) else actions.notify("The website filter stays off until you approve the VPN.")
    }
    fun startVpn() {
        val ask = runCatching { VpnService.prepare(context) }.getOrElse { actions.notify("Android doesn't allow a VPN right now."); return }
        if (ask == null) DnsFilter.start(context) else runCatching { consent.launch(ask) }.onFailure { actions.notify("Android couldn't show the VPN request.") }
    }
    val running = vpn.phase == VpnPhase.On || vpn.phase == VpnPhase.Starting
    val vpnStatus = DnsFilter.status(config, vpn)
    val browserStatus = WebFilter.browserStatus(context, config, v.link)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (other) Banner("Another VPN is connected. Android allows only one at a time, so starting this filter would disconnect it.", "warn", Icons.Rounded.VpnLock)
        if (privateDns) Banner("Private DNS is set to a custom provider, which skips this filter. Change it to Automatic in Android network settings.", "warn", Icons.Rounded.Dns, "Open") { open(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }
        ChromiumCard {
            CardHeader("Domain filter", "Local VPN", Icons.Rounded.PublicOff) {
                if (vpn.phase == VpnPhase.Starting) ChromiumStatusIndicator("Starting", "info") else ChromiumStatusIndicator(vpnStatus.title, vpnStatus.tone)
            }
            Body(when {
                vpn.phase == VpnPhase.On -> "VPN connected. Blocked domains won't load in most apps and browsers."
                vpn.phase == VpnPhase.Starting -> "Checking that your network's DNS works through the filter…"
                vpn.phase == VpnPhase.Failed -> vpn.message.orEmpty()
                vpnStatus == ProtectionStatus.Disconnected -> "The VPN isn't running, so domains aren't being filtered."
                else -> "Blocks known adult domains and your own block list across this phone."
            })
            if (running) ChromiumButton("Turn off domain filter", { DnsFilter.stop(context) }, Modifier.fillMaxWidth(), filled = false)
            else {
                PrimaryButton("Turn on domain filter") { sheet = "vpn" }
                if (config.vpn) LinkButton("Keep it off", { DnsFilter.stop(context) })
            }
        }
        ChromiumCard {
            CardHeader("Browser and search filter", "Accessibility", Icons.Rounded.TravelExplore) { ChromiumStatusIndicator(browserStatus.title, browserStatus.tone) }
            Body(when (browserStatus) {
                ProtectionStatus.Active -> "Checking addresses in supported browsers for blocked domains and search terms."
                ProtectionStatus.NeedsAccess -> "Searches aren't being filtered. Accessibility access is needed."
                ProtectionStatus.Disconnected -> "Searches aren't being filtered because Android disconnected the service."
                ProtectionStatus.Problem -> v.link.issue.orEmpty()
                else -> "Checks the address bar in supported browsers. Needed for search terms, which a DNS filter can't see."
            })
            if (browserStatus == ProtectionStatus.NeedsAccess || browserStatus == ProtectionStatus.Disconnected) PrimaryButton("Set up access") { sheet = "access" }
            ChromiumButton(if (config.browser) "Turn off browser filter" else "Turn on browser filter", {
                if (config.browser) locked = { WebFilter.update(context) { it.copy(browser = false) } }
                else {
                    WebFilter.update(context) { it.copy(browser = true) }
                    if (!v.access) sheet = "access"
                }
            }, Modifier.fillMaxWidth(), filled = !config.browser)
        }
        Section("Rules") {
            ListCard {
                SwitchRow("Known adult sites", if (count > 0) "%,d domains from the oisd NSFW Small list".format(count) else "Uses the oisd NSFW Small list", config.adult) { on -> WebFilter.update(context) { it.copy(adult = on) } }
                Hairline()
                ListRow("Block list", Labels.count(config.block.size, "domain"), Icons.Rounded.Block, onClick = { sheet = "block" }, chevron = true)
                Hairline()
                ListRow("Allow list", "${Labels.count(config.allow.size, "domain")} · overrides every other rule", Icons.Rounded.CheckCircle, onClick = { sheet = "allow" }, chevron = true)
                Hairline()
                ListRow("Search terms", "${Labels.count(config.keywords.size, "term")} · needs the browser filter", Icons.Rounded.ManageSearch, onClick = { sheet = "keywords" }, chevron = true)
                Hairline()
                ListRow("Search lock password", if (LimitLock.isSet(context)) "Needed to remove a search term or turn the search filter off" else "Not set. Removing a search term will ask you to set one.", Icons.Rounded.Lock, onClick = { sheet = "lock" }, chevron = true)
            }
        }
        Section("SafeSearch") {
            ListCard {
                listOf("Google SafeSearch" to "https://www.google.com/safesearch", "Bing SafeSearch" to "https://www.bing.com/account/general", "DuckDuckGo Safe Search" to "https://duckduckgo.com/settings").forEachIndexed { i, (n, u) ->
                    if (i > 0) Hairline()
                    ListRow(n, "Opens the provider's settings", Icons.Rounded.VerifiedUser, onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }, chevron = true)
                }
            }
        }
        Section("What filtering can't do") {
            ChromiumCard {
                Body("AMAX matches known domains and the search terms you add, including when the term is part of a longer search. It can't recognize explicit images or videos inside apps or on allowed sites, and new sites may be missing from the list.")
                Body("Domain filter: browsers with their own secure DNS, other VPNs or proxies, and direct IP addresses can get past it.")
                Body("Browser filter: supports ${Browsers.NAMES}. Other browsers, in-app browsers, embedded web views, and some private tabs aren't covered. If a browser hides part of the address, search terms can't be checked. A page may appear briefly before AMAX goes back.")
                Caption("Addresses and searches are checked on this phone and never saved. The adult list is oisd NSFW Small by Stephan van Ruth, licensed under GPL-3.0.")
            }
        }
    }

    when (sheet) {
        "access" -> AccessSheet { sheet = null }
        "vpn" -> AppSheet("Turn on the local VPN", { sheet = null }, footer = {
            PrimaryButton(if (other) "Replace the other VPN" else "Continue") { sheet = null; startVpn() }
            ChromiumButton("Not now", { sheet = null }, Modifier.fillMaxWidth(), filled = false)
        }) {
            Body("Android will ask you to approve a VPN connection. This one runs only on your phone.")
            FieldLabel("What passes through it")
            Body("Only lookups of site names. Other traffic goes around it, and AMAX never decrypts anything. Allowed lookups go to your network's usual DNS server. No history is kept.")
            FieldLabel("Good to know")
            Body("Android allows one VPN at a time. If the filter can't reach your DNS server, it turns itself off so you stay online.")
        }
        "block" -> ListEditor("Block list", "Domain", config.block, WebRules::entry, { sheet = null }) { s -> WebFilter.update(context) { it.copy(block = s) } }
        "allow" -> ListEditor("Allow list", "Domain", config.allow, WebRules::entry, { sheet = null }) { s -> WebFilter.update(context) { it.copy(allow = s) } }
        "keywords" -> ListEditor("Search terms", "Word or phrase", config.keywords, { t -> WebRules.fold(t).takeIf { it.length in 2..64 } }, { sheet = null }, lockRemove = true) { s -> WebFilter.update(context) { it.copy(keywords = s) } }
        "lock" -> LimitLockSheet(if (LimitLock.isSet(context)) "Search lock password" else "Set search lock password", { sheet = null }) { sheet = null }
    }
    locked?.let { action ->
        LimitLockSheet("Remove search limit", { locked = null }) {
            action()
            locked = null
        }
    }
}

@Composable
private fun ListEditor(title: String, label: String, items: Set<String>, parse: (String) -> String?, onClose: () -> Unit, lockRemove: Boolean = false, save: (Set<String>) -> Unit) {
    var text by rememberText("")
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<String?>(null) }
    AppSheet(title, onClose) {
        ChromiumTextField(text, { text = it; error = null }, label, supporting = if (label == "Domain") "Includes subdomains, for example example.com" else "Matches this term anywhere in a search")
        FormError(error)
        PrimaryButton("Add", text.isNotBlank()) {
            val e = parse(text)
            when {
                e == null -> error = if (label == "Domain") "Enter a domain like example.com." else "Enter 2 to 64 characters."
                items.size >= 200 -> error = "This list is full."
                else -> { save(items + e); text = "" }
            }
        }
        if (items.isNotEmpty()) Rows(items.sorted()) { e ->
            ListRow(e) {
                IconAction(Icons.Rounded.Close, "Remove $e", {
                    if (lockRemove) removing = e else save(items - e)
                })
            }
        }
    }
    removing?.let { term ->
        LimitLockSheet("Remove search term", { removing = null }) {
            save(items - term)
            removing = null
        }
    }
}
