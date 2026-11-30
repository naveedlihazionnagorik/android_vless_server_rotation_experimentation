package com.example.vless_experimentation.xray

import org.json.JSONArray
import org.json.JSONObject

/** Turns a VlessLink into the JSON configuration that Xray understands. */
object XrayConfigBuilder {

    /** tun2socks will connect to this local port in step 4. */
    const val SOCKS_PORT = 10808

    fun build(link: VlessLink): String =
        JSONObject()
            .put("log", JSONObject().put("loglevel", "info"))
            // Both lines below make Xray count the bytes of each outbound
            .put("stats", JSONObject())
            .put("policy", statsPolicy())
            .put("inbounds", JSONArray().put(socksInbound()))
            .put("outbounds", JSONArray().put(vlessOutbound(link)))
            .toString()

    private fun statsPolicy() = JSONObject().put(
        "system",
        JSONObject()
            .put("statsOutboundUplink", true)
            .put("statsOutboundDownlink", true)
    )

    /** The entrance: a SOCKS proxy that only this phone can reach. */
    private fun socksInbound() = JSONObject()
        .put("tag", "socks-in")
        .put("protocol", "socks")
        .put("listen", "127.0.0.1")
        .put("port", SOCKS_PORT)
        .put("settings", JSONObject().put("auth", "noauth").put("udp", true))
        // Sniffing reads the domain name from the traffic itself
        .put(
            "sniffing",
            JSONObject()
                .put("enabled", true)
                .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
        )

    /** The exit: VLESS to your server. */
    private fun vlessOutbound(link: VlessLink): JSONObject {
        val user = JSONObject()
            .put("id", link.uuid)
            .put("encryption", link.encryption)
        if (link.flow.isNotEmpty()) user.put("flow", link.flow)

        val server = JSONObject()
            .put("address", link.address)
            .put("port", link.port)
            .put("users", JSONArray().put(user))

        return JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put("settings", JSONObject().put("vnext", JSONArray().put(server)))
            .put("streamSettings", streamSettings(link))
    }

    /** How the VLESS data travels: the transport and the encryption. */
    private fun streamSettings(link: VlessLink): JSONObject {
        val stream = JSONObject()
            .put("network", link.network)
            .put("security", link.security)
        val serverName = link.sni.ifEmpty { link.host.ifEmpty { link.address } }

        when (link.network) {
            "tcp" -> Unit // no extra settings needed
            "ws" -> {
                val ws = JSONObject().put("path", link.path)
                if (link.host.isNotEmpty()) {
                    ws.put("headers", JSONObject().put("Host", link.host))
                }
                stream.put("wsSettings", ws)
            }
            else -> throw IllegalArgumentException("Unsupported type: ${link.network}")
        }

        when (link.security) {
            "none" -> Unit
            "tls" -> stream.put(
                "tlsSettings",
                JSONObject()
                    .put("serverName", serverName)
                    .put("fingerprint", link.fingerprint)
            )
            "reality" -> stream.put(
                "realitySettings",
                JSONObject()
                    .put("serverName", serverName)
                    .put("fingerprint", link.fingerprint)
                    .put("publicKey", link.publicKey)
                    .put("shortId", link.shortId)
                    .put("spiderX", link.spiderX)
            )
            else -> throw IllegalArgumentException("Unsupported security: ${link.security}")
        }
        return stream
    }
}
