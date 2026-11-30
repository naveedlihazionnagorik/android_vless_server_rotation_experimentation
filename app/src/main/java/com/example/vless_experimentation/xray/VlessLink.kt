package com.example.vless_experimentation.xray

import androidx.core.net.toUri

/** The parts of a vless:// link that Xray needs. */
data class VlessLink(
    val uuid: String,
    val address: String,
    val port: Int,
    val encryption: String,
    val flow: String,
    val network: String,     // transport: tcp or ws
    val security: String,    // none, tls or reality
    val sni: String,
    val fingerprint: String,
    val publicKey: String,   // REALITY only
    val shortId: String,     // REALITY only
    val spiderX: String,     // REALITY only
    val host: String,        // WebSocket only
    val path: String,        // WebSocket only
) {
    /** Hides the UUID, so printing this object is safe. */
    override fun toString() = "VlessLink($address:$port, network=$network, security=$security)"

    companion object {
        /** Throws IllegalArgumentException if the link is not usable. */
        fun parse(link: String): VlessLink {
            val uri = link.trim().toUri()
            require(uri.scheme == "vless") { "Not a vless:// link" }

            val uuid = uri.userInfo.orEmpty()
            val address = uri.host.orEmpty().removeSurrounding("[", "]")
            require(uuid.isNotEmpty()) { "The link has no UUID" }
            require(address.isNotEmpty()) { "The link has no server address" }
            require(uri.port > 0) { "The link has no port" }

            fun param(name: String, default: String = "") =
                uri.getQueryParameter(name) ?: default

            return VlessLink(
                uuid = uuid,
                address = address,
                port = uri.port,
                encryption = param("encryption", "none"),
                flow = param("flow"),
                network = param("type", "tcp"),
                security = param("security", "none"),
                sni = param("sni"),
                fingerprint = param("fp", "chrome"),
                publicKey = param("pbk"),
                shortId = param("sid"),
                spiderX = param("spx"),
                host = param("host"),
                path = param("path", "/"),
            )
        }
    }
}
