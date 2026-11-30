package com.example.vless_experimentation.tunnel

import android.content.Context
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.util.Log
import com.example.vless_experimentation.VpnContract
import java.io.File
import java.io.FileDescriptor
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Runs libtun2socks.so as a separate process. It reads IP packets from TUN and
 * forwards them to a SOCKS proxy on this phone.
 */
class Tun2Socks(private val context: Context, private val socksPort: Int) {

    private var process: Process? = null

    /** Throws IOException if the program cannot be started or given the descriptor. */
    fun start(tunFd: FileDescriptor) {
        val program = File(context.applicationInfo.nativeLibraryDir, "libtun2socks.so")
        val socketFile = File(context.filesDir, SOCKET_NAME)
        socketFile.delete() // remove a file left over from the last run

        // 1. Start the program
        val started = ProcessBuilder(
            program.absolutePath,
            "--netif-ipaddr", TUN2SOCKS_ADDRESS,
            "--netif-netmask", NETMASK,
            "--socks-server-addr", "127.0.0.1:$socksPort",
            "--tunmtu", MTU.toString(),
            "--sock-path", SOCKET_NAME,
            "--enable-udprelay",
            "--loglevel", "warning",
        )
            .directory(context.filesDir) // SOCKET_NAME is created in this folder
            .redirectErrorStream(true)
            .start()
        process = started
        watch(started)

        // 2. Give it the TUN descriptor
        sendDescriptor(socketFile, tunFd)
        Log.d(VpnContract.TAG, "tun2socks started and received the TUN descriptor")
    }

    /** Returns only after the program has ended, so a new one can start safely. */
    fun stop() {
        process?.let {
            it.destroy()
            it.waitFor()
        }
        process = null
    }

    /** Copies the program's output to Logcat and reports when it ends. */
    private fun watch(running: Process) {
        thread(name = "tun2socks-watcher") {
            try {
                running.inputStream.bufferedReader().forEachLine {
                    Log.d(VpnContract.TAG, "tun2socks: $it")
                }
            } catch (e: IOException) {
                // The stream closes when stop() ends the process
            }
            Log.d(VpnContract.TAG, "tun2socks exited with code ${running.waitFor()}")
        }
    }

    /** Sends the descriptor through a Unix domain socket that tun2socks opens. */
    private fun sendDescriptor(socketFile: File, tunFd: FileDescriptor) {
        var lastError: IOException? = null

        // tun2socks needs a moment to create the socket, so try several times
        repeat(MAX_ATTEMPTS) {
            try {
                LocalSocket().use { socket ->
                    socket.connect(
                        LocalSocketAddress(
                            socketFile.absolutePath,
                            LocalSocketAddress.Namespace.FILESYSTEM
                        )
                    )
                    socket.setFileDescriptorsForSend(arrayOf(tunFd))
                    socket.outputStream.write(32) // the descriptor travels with this byte
                    socket.setFileDescriptorsForSend(null)
                    socket.shutdownOutput()
                }
                return
            } catch (e: IOException) {
                lastError = e
                Thread.sleep(RETRY_DELAY_MS)
            }
        }
        stop()
        throw IOException("Could not send the TUN descriptor to tun2socks", lastError)
    }

    companion object {
        // The tiny network on the TUN interface: the phone and tun2socks
        const val TUN_ADDRESS = "10.0.0.1"
        const val TUN_PREFIX = 30
        private const val TUN2SOCKS_ADDRESS = "10.0.0.2"
        private const val NETMASK = "255.255.255.252" // the same as /30

        const val MTU = 1400

        private const val SOCKET_NAME = "sock_path"
        private const val MAX_ATTEMPTS = 20
        private const val RETRY_DELAY_MS = 100L
    }
}
