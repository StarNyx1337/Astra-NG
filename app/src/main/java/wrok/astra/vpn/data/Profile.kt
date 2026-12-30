package wrok.astra.vpn.data

import android.util.Base64
import org.json.JSONObject
import java.io.UnsupportedEncodingException
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

enum class ProfileType(val label: String) {
    VMESS("VMess"),
    VLESS("VLESS"),
    TROJAN("Trojan"),
    SHADOWSOCKS("Shadowsocks"),
    SOCKS("SOCKS"),
    HTTP("HTTP"),
}

data class ProxyProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: ProfileType,
    val address: String,
    val port: Int,
    val raw: String,
    val subscriptionId: String? = null,
)

data class Subscription(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val url: String,
    val lastUpdated: Long = 0L,
    val autoUpdate: Boolean = false,
)

data class ProxySettings(
    val themeMode: Int = 0,            // 0=深色 1=浅色 2=跟随系统
    val dynamicColor: Boolean = false,
    val dns: String = "1.1.1.1,8.8.8.8",
    val ipv6: Boolean = false,
    val blockAds: Boolean = true,
    val transparentProxy: Boolean = true,
    val sniffer: Boolean = true,
    val perAppProxy: Boolean = false,
    val autoConnect: Boolean = false,
    val selectedProfileId: String? = null,
    val allowedApps: Set<String> = emptySet(),
    val bypassApps: Set<String> = emptySet(),
)

/**
 * 兼容 V2rayNG 常用分享格式的链接解析器：
 * vmess://、vless://、trojan://、ss://、socks://、http(s)://
 */
object ProfileParser {

    fun parse(input: String): ProxyProfile? {
        val link = input.trim()
        if (link.isEmpty()) return null
        return runCatching {
            when {
                link.startsWith("vmess://", true) -> parseVmess(link)
                link.startsWith("vless://", true) -> parseUri(link, ProfileType.VLESS)
                link.startsWith("trojan://", true) -> parseUri(link, ProfileType.TROJAN)
                link.startsWith("ss://", true) -> parseShadowsocks(link)
                link.startsWith("socks://", true) || link.startsWith("socks5://", true) ->
                    parseUri(link, ProfileType.SOCKS)
                link.startsWith("http://", true) || link.startsWith("https://", true) ->
                    parseUri(link, ProfileType.HTTP)
                else -> null
            }
        }.getOrNull()
    }

    private fun decodeBase64(text: String): String {
        val clean = text.replace(" ", "").replace("\n", "")
        val flags = Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        val bytes = runCatching { Base64.decode(padded, flags) }.getOrElse {
            Base64.decode(padded, Base64.NO_WRAP)
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun decodePart(text: String): String = runCatching {
        URLDecoder.decode(text, "UTF-8")
    }.getOrDefault(text)

    private fun parseVmess(link: String): ProxyProfile {
        val json = JSONObject(decodeBase64(link.removePrefix("vmess://")))
        val address = json.optString("add").ifBlank { json.optString("address") }
        val port = json.optInt("port", 443)
        require(address.isNotEmpty())
        return ProxyProfile(
            name = json.optString("ps").ifBlank { "VMess $address:$port" },
            type = ProfileType.VMESS,
            address = address,
            port = port,
            raw = link,
        )
    }

    private fun parseUri(link: String, type: ProfileType): ProxyProfile {
        val rest = link.substringAfter("://")
        val fragmentPart = rest.substringAfterLast('#', "")
        val beforeFragment = rest.substringBeforeLast('#')
        val schemeIndex = beforeFragment.indexOf("://")
        val withoutScheme = if (schemeIndex >= 0) beforeFragment.substring(schemeIndex + 3) else beforeFragment
        val authority = withoutScheme.substringBefore('/')
        val userPart = authority.substringBeforeLast('@').let { if (it == authority) "" else it }
        val hostPart = if (authority.contains('@')) authority.substringAfterLast('@') else authority
        val address = hostPart.substringBeforeLast(':')
        val port = hostPart.substringAfterLast(':').toIntOrNull()
            ?: when (type) {
                ProfileType.VLESS, ProfileType.TROJAN -> 443
                ProfileType.SOCKS -> 1080
                else -> 80
            }
        require(address.isNotEmpty())
        val name = decodePart(fragmentPart).ifBlank { "${type.label} $address:$port" }
        return ProxyProfile(name = name, type = type, address = address, port = port, raw = link)
    }

    private fun parseShadowsocks(link: String): ProxyProfile {
        val rest = link.removePrefix("ss://")
        val name = decodePart(rest.substringAfterLast('#', ""))
        val body = rest.substringBeforeLast('#')
        val decoded = if (body.contains('@')) body else decodeBase64(body)
        val userPart = decoded.substringBeforeLast('@')
        val hostPart = decoded.substringAfterLast('@')
        val address = hostPart.substringBeforeLast(':')
        val port = hostPart.substringAfterLast(':').toIntOrNull() ?: 8388
        require(address.isNotEmpty())
        return ProxyProfile(
            name = name.ifBlank { "Shadowsocks $address:$port" },
            type = ProfileType.SHADOWSOCKS,
            address = address,
            port = port,
            raw = link,
        )
    }
}

/**
 * 订阅解析器：自动识别 V2rayNG 订阅（Base64 / 明文分享链接）与 Clash YAML 订阅
 * （proxies 列表，含 Clash.Meta 的 reality-opts / ws-opts 等字段），支持原文与 Base64 编码。
 */
object SubscriptionParser {

    fun parse(content: String): List<ProxyProfile> {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return emptyList()
        val candidates = LinkedHashSet<String>()
        candidates.add(trimmed)
        decodeBase64Loose(trimmed)?.let { decoded ->
            if (decoded != trimmed && decoded.isNotBlank()) candidates.add(decoded)
        }
        for (text in candidates) {
            val clash = parseClash(text)
            if (clash.isNotEmpty()) return clash
            val v2ray = parseV2rayNg(text)
            if (v2ray.isNotEmpty()) return v2ray
        }
        return emptyList()
    }

    private fun decodeBase64Loose(input: String): String? {
        val clean = input.replace(Regex("\\s+"), "")
        if (clean.length < 12) return null
        val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
        val flagOrders = if (clean.contains('-') || clean.contains('_')) {
            listOf(Base64.URL_SAFE or Base64.NO_WRAP, Base64.NO_WRAP)
        } else {
            listOf(Base64.NO_WRAP, Base64.URL_SAFE or Base64.NO_WRAP)
        }
        for (flags in flagOrders) {
            val decoded = runCatching { String(Base64.decode(padded, flags), Charsets.UTF_8) }.getOrNull()
                ?: continue
            val printable = decoded.count { it == '\n' || it == '\r' || it == '\t' || it >= ' ' }
            if (decoded.isNotBlank() && printable.toDouble() / decoded.length > 0.9) return decoded
        }
        return null
    }

    private fun parseV2rayNg(text: String): List<ProxyProfile> {
        val out = mutableListOf<ProxyProfile>()
        for (line in text.lineSequence()) {
            val s = line.trim()
            if (s.isEmpty() || s.startsWith("#") || s.startsWith("//")) continue
            val tokens = s.split(Regex("\\s+"))
            val items = if (tokens.count { it.contains("://") } > 1) tokens else listOf(s)
            for (item in items) {
                ProfileParser.parse(item.trim())?.let { out.add(it) }
            }
        }
        return out
    }

    private fun looksLikeClash(text: String): Boolean {
        val hasYamlKeys = text.lineSequence().any { line ->
            val s = line.trimStart()
            s.startsWith("proxies:") || s.startsWith("proxy-groups:") || s.startsWith("rules:")
        }
        val hasShareLinks = text.lineSequence().any { line ->
            val s = line.trim()
            s.startsWith("vmess://") || s.startsWith("vless://") || s.startsWith("trojan://")
        }
        return hasYamlKeys && !hasShareLinks
    }

    private fun indentOf(line: String): Int = line.length - line.trimStart(' ', '\t').length

    private fun splitKeyValue(line: String): Pair<String, String>? {
        val s = line.trim()
        val commentIdx = s.indexOf(" #")
        val body = if (commentIdx >= 0) s.substring(0, commentIdx) else s
        val idx = body.indexOf(':')
        if (idx <= 0) return null
        val key = body.substring(0, idx).trim()
        val value = body.substring(idx + 1).trim().trim('"', '\'')
        return if (key.isEmpty()) null else key to value
    }

    private fun parseFlowMap(flow: String): Map<String, String> {
        val body = flow.trim().trim('{', '}')
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (idx in body.indices) {
            when (body[idx]) {
                '{' -> depth++
                '}' -> if (depth > 0) depth--
                ',' -> if (depth == 0) {
                    parts.add(body.substring(start, idx))
                    start = idx + 1
                }
            }
        }
        parts.add(body.substring(start))
        val out = LinkedHashMap<String, String>()
        for (part in parts) {
            val kv = splitKeyValue(part.trim().trim('{', '}')) ?: continue
            out[kv.first] = kv.second
            if (kv.second.startsWith("{")) {
                parseFlowMap(kv.second).forEach { (k, v) ->
                    when (k.lowercase()) {
                        "public-key" -> out["@public-key"] = v
                        "short-id" -> out["@short-id"] = v
                        "path" -> out["@path"] = v
                        "host" -> out["@host"] = v
                        "servername" -> out["@servername"] = v
                    }
                }
            }
        }
        return out
    }

    private fun parseClash(text: String): List<ProxyProfile> {
        if (!looksLikeClash(text)) return emptyList()
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trimStart().startsWith("proxies:") }
        if (start < 0) return emptyList()
        val proxiesIndent = indentOf(lines[start])
        val out = mutableListOf<ProxyProfile>()
        var fields: LinkedHashMap<String, String>? = null
        var itemIndent = -1
        var fieldIndent = -1

        fun flush() {
            fields?.let { clashToProfile(it) }?.let { out.add(it) }
            fields = null
        }

        var i = start + 1
        while (i < lines.size) {
            val raw = lines[i++]
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val indent = indentOf(raw)
            if (indent <= proxiesIndent && !trimmed.startsWith("- ")) break

            if (trimmed.startsWith("- ")) {
                flush()
                val map = LinkedHashMap<String, String>()
                fields = map
                itemIndent = indent
                fieldIndent = indent + 2
                val rest = trimmed.removePrefix("- ").trim()
                if (rest.startsWith("{")) {
                    var flow = rest
                    while (!flow.contains('}') && i < lines.size) flow += " " + lines[i++].trim()
                    parseFlowMap(flow).forEach { (k, v) -> map[k] = v }
                    flush()
                } else {
                    splitKeyValue(rest)?.let { (k, v) -> map[k] = v }
                }
                continue
            }
            val map = fields ?: continue
            val kv = splitKeyValue(trimmed) ?: continue
            if (indent == fieldIndent || indent == itemIndent) {
                map[kv.first] = kv.second
            } else if (indent > fieldIndent) {
                // 只提取嵌套块中的传输参数，避免嵌套 type 等字段覆盖代理协议
                when (kv.first.lowercase()) {
                    "path" -> map["@path"] = kv.second
                    "host" -> map["@host"] = kv.second
                    "public-key" -> map["@public-key"] = kv.second
                    "short-id" -> map["@short-id"] = kv.second
                    "servername" -> map["@servername"] = kv.second
                }
            }
        }
        flush()
        return out
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun b64(value: String, flags: Int = Base64.NO_WRAP): String =
        Base64.encodeToString(value.toByteArray(Charsets.UTF_8), flags)

    private fun clashToProfile(m: Map<String, String>): ProxyProfile? {
        val type = (m["type"] ?: "").lowercase()
        val name = m["name"] ?: "Clash $type"
        val server = m["server"] ?: return null
        val port = (m["port"] ?: "443").toIntOrNull() ?: 443
        val tlsRaw = (m["tls"] ?: "").lowercase()
        val tls = tlsRaw == "true" || tlsRaw == "tls" || tlsRaw == "reality"
        val isReality = tlsRaw == "reality" || m.containsKey("reality-opts") || m.containsKey("@public-key")
        val network = (m["network"] ?: "tcp").lowercase()
        val sni = m["servername"] ?: m["sni"] ?: m["@servername"] ?: ""
        val path = m["@path"] ?: m["path"] ?: ""
        val host = m["@host"] ?: m["host"] ?: ""

        val raw = when (type) {
            "vmess" -> {
                val json = JSONObject()
                    .put("v", "2")
                    .put("ps", name)
                    .put("add", server)
                    .put("port", port)
                    .put("id", m["uuid"] ?: "")
                    .put("aid", (m["alterId"] ?: m["aid"] ?: "0").toIntOrNull() ?: 0)
                    .put("scy", m["cipher"] ?: m["scy"] ?: "auto")
                    .put("net", network)
                    .put("tls", if (tls) "tls" else "none")
                    .put("sni", sni)
                    .put("host", host)
                    .put("path", path)
                if (!m["alpn"].isNullOrBlank()) json.put("alpn", m["alpn"])
                "vmess://" + b64(json.toString())
            }
            "vless" -> {
                val uuid = m["uuid"] ?: return null
                val q = mutableListOf("encryption=none", "type=$network")
                when {
                    isReality -> q.add("security=reality")
                    tls -> q.add("security=tls")
                    else -> q.add("security=none")
                }
                if (sni.isNotEmpty()) q.add("sni=${enc(sni)}")
                if (path.isNotEmpty()) q.add("path=${enc(path)}")
                if (host.isNotEmpty()) q.add("host=${enc(host)}")
                if (!m["flow"].isNullOrBlank()) q.add("flow=${enc(m["flow"]!!)}")
                val pk = m["@public-key"] ?: ""
                val sid = m["@short-id"] ?: ""
                if (pk.isNotEmpty()) q.add("pbk=${enc(pk)}")
                if (sid.isNotEmpty()) q.add("sid=${enc(sid)}")
                "vless://$uuid@$server:$port?${q.joinToString("&")}#${enc(name)}"
            }
            "trojan" -> {
                val password = m["password"] ?: return null
                val suffix = if (sni.isNotEmpty()) "?sni=${enc(sni)}" else ""
                "trojan://${enc(password)}@$server:$port$suffix#${enc(name)}"
            }
            "ss", "shadowsocks" -> {
                val method = m["cipher"] ?: m["method"] ?: "aes-256-gcm"
                val password = m["password"] ?: return null
                "ss://${b64("$method:$password")}@$server:$port#${enc(name)}"
            }
            "socks5", "socks" -> {
                val user = m["username"] ?: ""
                val pass = m["password"] ?: ""
                val auth = if (user.isNotEmpty()) "${enc(user)}:${enc(pass)}@" else ""
                "socks://$auth$server:$port#${enc(name)}"
            }
            "http" -> {
                val user = m["username"] ?: ""
                val pass = m["password"] ?: ""
                val auth = if (user.isNotEmpty()) "${enc(user)}:${enc(pass)}@" else ""
                "http://$auth$server:$port#${enc(name)}"
            }
            else -> return null
        }
        val profileType = when (type) {
            "vmess" -> ProfileType.VMESS
            "vless" -> ProfileType.VLESS
            "trojan" -> ProfileType.TROJAN
            "ss", "shadowsocks" -> ProfileType.SHADOWSOCKS
            "socks5", "socks" -> ProfileType.SOCKS
            else -> ProfileType.HTTP
        }
        return ProfileParser.parse(raw)?.copy(
            name = name,
            type = profileType,
            address = server,
            port = port,
            raw = raw,
        ) ?: ProxyProfile(name = name, type = profileType, address = server, port = port, raw = raw)
    }
}

/** 将 ProxyProfile 转换为 v2ray-core 可消费的 JSON 配置 */
object ConfigBuilder {

    fun build(profile: ProxyProfile, settings: ProxySettings): String {
        val root = JSONObject()
        root.put("log", JSONObject().put("loglevel", "warning"))
        root.put("stats", JSONObject())

        val dnsServers = settings.dns.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val dns = JSONObject()
        val servers = org.json.JSONArray()
        dnsServers.forEach { servers.put(it) }
        dns.put("servers", servers)
        root.put("dns", dns)

        val inbounds = org.json.JSONArray()
        inbounds.put(
            JSONObject()
                .put("tag", "tun-in")
                .put("protocol", "dokodemo-door")
                .put("listen", "127.0.0.1")
                .put("port", 0)
                .put("networks", org.json.JSONArray().put("tcp").put("udp"))
                .put("settings", JSONObject().put("followRedirect", true)),
        )
        inbounds.put(
            JSONObject()
                .put("tag", "socks-in")
                .put("protocol", "socks")
                .put("listen", "127.0.0.1")
                .put("port", 10808)
                .put("settings", JSONObject().put("auth", "noauth").put("udp", true)),
        )
        root.put("inbounds", inbounds)

        val outbound = buildOutbound(profile)
        root.put("outbound", outbound)
        root.put("outbounds", org.json.JSONArray().put(outbound).put(
            JSONObject().put("tag", "direct").put("protocol", "freedom"),
        ))

        val rules = org.json.JSONArray()
        rules.put(
            JSONObject()
                .put("type", "field")
                .put("ip", org.json.JSONArray().put("geoip:private"))
                .put("outboundTag", "direct"),
        )
        if (settings.blockAds) {
            rules.put(
                JSONObject()
                    .put("type", "field")
                    .put("domain", org.json.JSONArray().put("geosite:category-ads-all"))
                    .put("outboundTag", "block"),
            )
        }
        root.put("routing", JSONObject()
            .put("domainStrategy", "IPIfNonMatch")
            .put("rules", rules))

        root.put("policy", JSONObject()
            .put("system", JSONObject().put("statsInboundUplink", true).put("statsInboundDownlink", true)))

        return root.toString(2)
    }

    private fun buildOutbound(profile: ProxyProfile): JSONObject {
        val tag = "proxy"
        return when (profile.type) {
            ProfileType.VMESS -> buildVmess(profile, tag)
            ProfileType.VLESS -> buildVless(profile, tag)
            ProfileType.TROJAN -> buildTrojan(profile, tag)
            ProfileType.SHADOWSOCKS -> buildShadowsocks(profile, tag)
            ProfileType.SOCKS, ProfileType.HTTP -> buildSimple(profile, tag)
        }
    }

    private fun queryOf(raw: String): Map<String, String> {
        val query = raw.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val k = pair.substringBefore('=')
            val v = pair.substringAfter('=', "")
            if (k.isEmpty()) null else k to URLDecoder.decode(v, "UTF-8")
        }.toMap()
    }

    private fun userInfoOf(raw: String): Pair<String, String> {
        val rest = raw.substringAfter("://").substringBefore('/').substringBefore('#')
        val user = rest.substringBeforeLast('@').let { if (it == rest) "" else it }
        val pass = rest.substringAfterLast(':')
        return user to pass
    }

    private fun streamSettings(query: Map<String, String>, vmess: JSONObject? = null): JSONObject {
        val network = query["type"] ?: vmess?.optString("net") ?: "tcp"
        val security = query["security"] ?: vmess?.optString("tls") ?: "none"
        val sni = query["sni"] ?: vmess?.optString("sni") ?: ""
        val alpn = query["alpn"] ?: vmess?.optString("alpn") ?: ""
        val fp = query["fp"] ?: vmess?.optString("fp") ?: ""
        val host = query["host"] ?: vmess?.optString("host") ?: ""
        val path = query["path"] ?: vmess?.optString("path") ?: ""

        val stream = JSONObject().put("network", network).put("security", security)
        if (security == "tls" || security == "xtls" || security == "reality") {
            val tls = JSONObject()
            if (sni.isNotEmpty()) tls.put("serverName", sni)
            if (alpn.isNotEmpty()) tls.put("alpn", alpn.split(",").map { it.trim() }.toJsonArray())
            if (fp.isNotEmpty()) tls.put("fingerprint", fp)
            if (security == "reality") {
                tls.put("publicKey", query["pbk"] ?: "")
                tls.put("shortId", query["sid"] ?: "")
                tls.put("spiderX", query["spx"] ?: "")
            }
            stream.put(if (security == "reality") "realitySettings" else "tlsSettings", tls)
        }
        when (network) {
            "ws" -> stream.put("wsSettings", JSONObject()
                .put("path", path.ifEmpty { "/" })
                .put("headers", JSONObject().put("Host", host)))
            "h2", "http" -> stream.put("httpSettings", JSONObject()
                .put("path", path.ifEmpty { "/" })
                .put("host", host.split(",").map { it.trim() }.toJsonArray()))
            "grpc" -> stream.put("grpcSettings", JSONObject()
                .put("serviceName", query["serviceName"] ?: path))
            "quic" -> stream.put("quicSettings", JSONObject()
                .put("security", query["quicSecurity"] ?: "none")
                .put("key", query["key"] ?: "")
                .put("header", JSONObject().put("type", query["mode"] ?: "none")))
            "tcp" -> if (query["type"] == "http" || vmess?.optString("type") == "http") {
                stream.put("tcpSettings", JSONObject().put("header", JSONObject()
                    .put("type", "http")
                    .put("request", JSONObject().put("headers", JSONObject().put("Host", host)))))
            }
        }
        return stream
    }

    private fun buildVmess(profile: ProxyProfile, tag: String): JSONObject {
        val json = JSONObject(runCatching {
            String(Base64.decode(profile.raw.removePrefix("vmess://"), Base64.NO_WRAP or Base64.URL_SAFE), Charsets.UTF_8)
        }.getOrDefault("{}"))
        val user = JSONObject()
            .put("id", json.optString("id"))
            .put("alterId", json.optInt("aid", 0))
            .put("security", json.optString("scy").ifBlank { "auto" })
        val vnext = org.json.JSONArray().put(JSONObject()
            .put("address", profile.address)
            .put("port", profile.port)
            .put("users", org.json.JSONArray().put(user)))
        val sockopt = JSONObject()
        if (json.optBoolean("tcpMptcp", false)) sockopt.put("tcpMptcp", true)
        return JSONObject()
            .put("tag", tag)
            .put("protocol", "vmess")
            .put("settings", JSONObject().put("vnext", vnext).put("sockopt", sockopt))
            .put("streamSettings", streamSettings(emptyMap(), json))
    }

    private fun buildVless(profile: ProxyProfile, tag: String): JSONObject {
        val query = queryOf(profile.raw)
        val uuid = profile.raw.substringAfter("://").substringBefore('@')
        val vnext = org.json.JSONArray().put(JSONObject()
            .put("address", profile.address)
            .put("port", profile.port)
            .put("users", org.json.JSONArray().put(JSONObject()
                .put("id", uuid)
                .put("encryption", query["encryption"] ?: "none")
                .put("flow", query["flow"] ?: ""))))
        return JSONObject()
            .put("tag", tag)
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", vnext))
            .put("streamSettings", streamSettings(query))
    }

    private fun buildTrojan(profile: ProxyProfile, tag: String): JSONObject {
        val query = queryOf(profile.raw)
        val password = profile.raw.substringAfter("://").substringBefore('@')
        val servers = org.json.JSONArray().put(JSONObject()
            .put("address", profile.address)
            .put("port", profile.port)
            .put("password", password)
            .put("level", 0))
        val stream = streamSettings(query)
        if (!stream.has("security")) stream.put("security", "tls")
        return JSONObject()
            .put("tag", tag)
            .put("protocol", "trojan")
            .put("settings", JSONObject().put("servers", servers))
            .put("streamSettings", stream)
    }

    private fun buildShadowsocks(profile: ProxyProfile, tag: String): JSONObject {
        val rest = profile.raw.removePrefix("ss://").substringBefore('#')
        val decoded = if (rest.contains('@')) rest else runCatching {
            val clean = rest.replace(" ", "")
            val padded = clean + "=".repeat((4 - clean.length % 4) % 4)
            String(Base64.decode(padded, Base64.NO_WRAP or Base64.URL_SAFE), Charsets.UTF_8)
        }.getOrDefault(rest)
        val method = decoded.substringBefore(':')
        val password = decoded.substringAfter(':').substringBefore('@')
        val servers = org.json.JSONArray().put(JSONObject()
            .put("address", profile.address)
            .put("port", profile.port)
            .put("method", method)
            .put("password", password))
        return JSONObject()
            .put("tag", tag)
            .put("protocol", "shadowsocks")
            .put("settings", JSONObject().put("servers", servers))
    }

    private fun buildSimple(profile: ProxyProfile, tag: String): JSONObject {
        val (user, pass) = userInfoOf(profile.raw)
        val servers = org.json.JSONArray().put(JSONObject()
            .put("address", profile.address)
            .put("port", profile.port)
            .put("users", org.json.JSONArray().put(JSONObject().put("user", user).put("pass", pass))))
        return JSONObject()
            .put("tag", tag)
            .put("protocol", if (profile.type == ProfileType.SOCKS) "socks" else "http")
            .put("settings", JSONObject().put("servers", servers))
    }

    private fun List<String>.toJsonArray(): org.json.JSONArray {
        val array = org.json.JSONArray()
        forEach { array.put(it) }
        return array
    }
}
