package wrok.astra.vpn.data

import android.content.Context
import android.content.SharedPreferences
import wrok.astra.vpn.core.AstraController
import wrok.astra.vpn.core.AstraLogger
import org.json.JSONArray
import org.json.JSONObject

/** 本地配置仓库：SharedPreferences + JSON，零外部数据库依赖 */
class AstraRepository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadProfiles(): List<ProxyProfile> {
        val array = runCatching { JSONArray(prefs.getString(KEY_PROFILES, "[]")) }
            .getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                ProxyProfile(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    type = ProfileType.valueOf(o.optString("type", "VMESS")),
                    address = o.optString("address"),
                    port = o.optInt("port", 443),
                    raw = o.optString("raw"),
                    subscriptionId = o.optString("subscriptionId").ifBlank { null },
                )
            }.getOrNull()
        }
    }

    @Synchronized
    fun saveProfiles(profiles: List<ProxyProfile>) {
        val array = JSONArray()
        profiles.forEach { p ->
            array.put(JSONObject()
                .put("id", p.id)
                .put("name", p.name)
                .put("type", p.type.name)
                .put("address", p.address)
                .put("port", p.port)
                .put("raw", p.raw)
                .put("subscriptionId", p.subscriptionId ?: ""))
        }
        prefs.edit().putString(KEY_PROFILES, array.toString()).apply()
        AstraLogger.i("Repo", "saveProfiles count=${profiles.size}")
    }

    fun addProfile(profile: ProxyProfile) {
        val list = loadProfiles().toMutableList()
        list.add(0, profile)
        saveProfiles(list)
    }

    fun deleteProfile(id: String) {
        saveProfiles(loadProfiles().filterNot { it.id == id })
    }

    @Synchronized
    fun loadSubscriptions(): List<Subscription> {
        val array = runCatching { JSONArray(prefs.getString(KEY_SUBSCRIPTIONS, "[]")) }
            .getOrDefault(JSONArray())
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val o = array.getJSONObject(i)
                Subscription(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    url = o.optString("url"),
                    lastUpdated = o.optLong("lastUpdated", 0L),
                    autoUpdate = o.optBoolean("autoUpdate", false),
                )
            }.getOrNull()
        }
    }

    @Synchronized
    fun saveSubscriptions(subscriptions: List<Subscription>) {
        val array = JSONArray()
        subscriptions.forEach { s ->
            array.put(JSONObject()
                .put("id", s.id)
                .put("name", s.name)
                .put("url", s.url)
                .put("lastUpdated", s.lastUpdated)
                .put("autoUpdate", s.autoUpdate))
        }
        prefs.edit().putString(KEY_SUBSCRIPTIONS, array.toString()).apply()
        AstraLogger.i("Repo", "saveSubscriptions count=${subscriptions.size}")
    }

    @Synchronized
    fun loadSettings(): ProxySettings {
        val o = runCatching { JSONObject(prefs.getString(KEY_SETTINGS, "{}")) }
            .getOrDefault(JSONObject())
        fun stringSet(key: String): Set<String> {
            val arr = o.optJSONArray(key) ?: return emptySet()
            return (0 until arr.length()).mapNotNull { arr.optString(it) }.toSet()
        }
        return ProxySettings(
            themeMode = o.optInt("themeMode", 0),
            dynamicColor = o.optBoolean("dynamicColor", false),
            transparentProxy = o.optBoolean("transparentProxy", true),
            tunMtu = o.optInt("tunMtu", 1500),
            tunIpv4Address = o.optString("tunIpv4Address", "10.23.0.2"),
            tunIpv4Prefix = o.optInt("tunIpv4Prefix", 32),
            ipv6 = o.optBoolean("ipv6", false),
            tunIpv6Address = o.optString("tunIpv6Address", "fdfe:dcba:9876::2"),
            tunIpv6Prefix = o.optInt("tunIpv6Prefix", 126),
            dns = o.optString("dns", "1.1.1.1,8.8.8.8"),
            dnsStrategy = o.optInt("dnsStrategy", DnsStrategies.DEFAULT),
            routingMode = o.optInt("routingMode", RoutingModes.GLOBAL),
            customRouting = o.optString("customRouting", ""),
            blockAds = o.optBoolean("blockAds", true),
            sniffer = o.optBoolean("sniffer", true),
            sniffingTargets = o.optString("sniffingTargets", "http,tls"),
            socksPort = o.optInt("socksPort", 10808),
            httpPort = o.optInt("httpPort", 10809),
            tcpMptcp = o.optBoolean("tcpMptcp", false),
            logLevel = o.optString("logLevel", "warning"),
            perAppProxy = o.optBoolean("perAppProxy", false),
            perAppMode = o.optInt("perAppMode", 0),
            autoConnect = o.optBoolean("autoConnect", false),
            selectedProfileId = o.optString("selectedProfileId").ifBlank { null },
            allowedApps = stringSet("allowedApps"),
            bypassApps = stringSet("bypassApps"),
        )
    }

    @Synchronized
    fun saveSettings(settings: ProxySettings) {
        val o = JSONObject()
            .put("themeMode", settings.themeMode)
            .put("dynamicColor", settings.dynamicColor)
            .put("transparentProxy", settings.transparentProxy)
            .put("tunMtu", settings.tunMtu)
            .put("tunIpv4Address", settings.tunIpv4Address)
            .put("tunIpv4Prefix", settings.tunIpv4Prefix)
            .put("ipv6", settings.ipv6)
            .put("tunIpv6Address", settings.tunIpv6Address)
            .put("tunIpv6Prefix", settings.tunIpv6Prefix)
            .put("dns", settings.dns)
            .put("dnsStrategy", settings.dnsStrategy)
            .put("routingMode", settings.routingMode)
            .put("customRouting", settings.customRouting)
            .put("blockAds", settings.blockAds)
            .put("sniffer", settings.sniffer)
            .put("sniffingTargets", settings.sniffingTargets)
            .put("socksPort", settings.socksPort)
            .put("httpPort", settings.httpPort)
            .put("tcpMptcp", settings.tcpMptcp)
            .put("logLevel", settings.logLevel)
            .put("perAppProxy", settings.perAppProxy)
            .put("perAppMode", settings.perAppMode)
            .put("autoConnect", settings.autoConnect)
            .put("selectedProfileId", settings.selectedProfileId ?: "")
            .put("allowedApps", JSONArray(settings.allowedApps.toList()))
            .put("bypassApps", JSONArray(settings.bypassApps.toList()))
        prefs.edit().putString(KEY_SETTINGS, o.toString()).apply()
        AstraLogger.i("Repo", "saveSettings dns=${settings.dns} mtu=${settings.tunMtu} routing=${settings.routingMode}")
        AstraController.onSettingsChanged(settings)
    }

    fun exportBackup(): String {
        val root = JSONObject()
            .put("app", "AstraNG")
            .put("version", 1)
            .put("profiles", JSONArray(prefs.getString(KEY_PROFILES, "[]")))
            .put("subscriptions", JSONArray(prefs.getString(KEY_SUBSCRIPTIONS, "[]")))
            .put("settings", JSONObject(prefs.getString(KEY_SETTINGS, "{}")))
        return root.toString(2)
    }

    @Synchronized
    fun importBackup(json: String): Boolean = runCatching {
        val root = JSONObject(json)
        require(root.optString("app") == "AstraNG")
        prefs.edit()
            .putString(KEY_PROFILES, root.getJSONArray("profiles").toString())
            .putString(KEY_SUBSCRIPTIONS, root.getJSONArray("subscriptions").toString())
            .putString(KEY_SETTINGS, root.getJSONObject("settings").toString())
            .apply()
        AstraController.onSettingsChanged(loadSettings())
        true
    }.getOrDefault(false)

    companion object {
        private const val PREFS_NAME = "astra_prefs"
        private const val KEY_PROFILES = "profiles"
        private const val KEY_SUBSCRIPTIONS = "subscriptions"
        private const val KEY_SETTINGS = "settings"

        @Volatile
        private var instance: AstraRepository? = null

        fun init(context: Context) {
            if (instance == null) {
                synchronized(this) {
                    if (instance == null) instance = AstraRepository(context)
                }
            }
        }

        fun get(): AstraRepository = instance
            ?: error("AstraRepository.init(context) must be called from Application.onCreate")
    }
}
