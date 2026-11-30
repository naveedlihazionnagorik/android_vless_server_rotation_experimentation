package com.example.vless_experimentation.xray

import android.content.Context
import android.util.Log
import com.example.vless_experimentation.VpnContract
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import libv2ray.V2RayProtector

/**
 * Thin wrapper around libv2ray.aar. Create and use it only in the VPN process.
 *
 * @param protectSocket must keep the given socket outside the VPN tunnel.
 */
class XrayEngine(context: Context, protectSocket: (Int) -> Boolean) {

    private val controller: CoreController

    init {
        // 1. The folder where the engine looks for its data files
        Libv2ray.initCoreEnv(context.getDir("assets", Context.MODE_PRIVATE).absolutePath, "")

        // 2. The engine calls this for the sockets it opens
        Libv2ray.useProtector(object : V2RayProtector {
            override fun protect(fd: Long): Boolean = protectSocket(fd.toInt())
        })

        // 3. The controller, with callbacks from the engine
        controller = Libv2ray.newCoreController(object : CoreCallbackHandler {
            override fun startup(): Long = 0

            override fun shutdown(): Long = 0

            override fun onEmitStatus(code: Long, message: String?): Long {
                Log.d(VpnContract.TAG, "Xray status $code: $message")
                return 0
            }
        })
    }

    /** Starts Xray. Throws if the configuration is rejected. */
    fun start(link: VlessLink) {
        if (controller.isRunning) return
        // Tells the protector which server the engine is going to dial
        Libv2ray.setProtectorServer("${link.address}:${link.port}", false)
        controller.startLoop(XrayConfigBuilder.build(link))
    }

    /** Sends a test request through the server. Blocks, so call it off the main thread. */
    fun measureDelay(): Long = controller.measureDelay(TEST_URL)

    /**
     * Tests another server with a temporary engine. The running one is not touched.
     * Blocks, so call it off the main thread. Throws if the server does not answer.
     */
    fun testOtherServer(link: VlessLink): Long =
        Libv2ray.measureOutboundDelay(XrayConfigBuilder.build(link), TEST_URL)

    /** Bytes received from the server since the previous call. */
    fun takeDownloadedBytes(): Long = takeBytes("downlink")

    /** Bytes sent to the server since the previous call. */
    fun takeUploadedBytes(): Long = takeBytes("uplink")

    // "proxy" is the tag of the VLESS outbound. Reading a counter resets it.
    private fun takeBytes(direction: String): Long =
        if (controller.isRunning) controller.queryStats("proxy", direction) else 0

    fun stop() {
        if (controller.isRunning) controller.stopLoop()
    }

    private companion object {
        const val TEST_URL = "https://www.google.com/generate_204"
    }
}
