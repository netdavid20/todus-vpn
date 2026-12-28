package cu.todusvpn

import android.util.Log
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class LocalProxy(private val muxProvider: () -> TcpMux?) {
    companion object {
        private const val TAG = "LocalProxy"
        const val PORT = 1080
    }

    private var server: ServerSocket? = null
    @Volatile private var running = false

    fun start() {
        running = true
        server = ServerSocket(PORT, 50, InetAddress.getByName("127.0.0.1"))
        Log.i(TAG, "SOCKS5 en 127.0.0.1:$PORT")
        thread(name = "LocalProxy-accept") {
            while (running) {
                try {
                    val client = server!!.accept()
                    thread { handleClient(client) }
                } catch (e: Exception) {
                    if (running) Log.w(TAG, "accept: ${e.message}")
                }
            }
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.soTimeout = 30000
            val input = client.getInputStream()
            val output = client.getOutputStream()

            val ver = input.read()
            if (ver != 5) { client.close(); return }
            val nMethods = input.read()
            val methods = ByteArray(nMethods)
            input.read(methods)
            output.write(byteArrayOf(5, 0))
            output.flush()

            val hdr = ByteArray(4)
            input.read(hdr)
            val cmd = hdr[1]
            val atyp = hdr[3]
            val host: String = when (atyp.toInt()) {
                1 -> { val b = ByteArray(4); input.read(b); b.joinToString(".") { (it.toInt() and 0xFF).toString() } }
                3 -> { val len = input.read(); val b = ByteArray(len); input.read(b); String(b) }
                4 -> { val b = ByteArray(16); input.read(b); InetAddress.getByAddress(b).hostAddress ?: "" }
                else -> { client.close(); return }
            }
            val port = (input.read() shl 8) or input.read()

            if (cmd.toInt() != 1) {
                output.write(byteArrayOf(5, 7, 0, 1, 0, 0, 0, 0, 0, 0))
                output.flush(); client.close(); return
            }

            val mux = muxProvider()
            if (mux == null) {
                output.write(byteArrayOf(5, 3, 0, 1, 0, 0, 0, 0, 0, 0))
                output.flush(); client.close(); return
            }

            val target = "$host:$port"
            val stream = mux.open(target)
            if (!stream.waitOpened(15000)) {
                Log.w(TAG, "OPEN timeout $target")
                output.write(byteArrayOf(5, 4, 0, 1, 0, 0, 0, 0, 0, 0))
                output.flush(); client.close(); return
            }

            output.write(byteArrayOf(5, 0, 0, 1, 0, 0, 0, 0, 0, 0))
            output.flush()

            thread {
                try {
                    val buf = ByteArray(8192)
                    val ins: InputStream = stream.inputStream()
                    while (true) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        output.write(buf, 0, n); output.flush()
                    }
                } catch (_: Exception) {}
                try { client.close() } catch (_: Exception) {}
            }
            thread {
                try {
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        mux.write(stream.id, buf.copyOfRange(0, n))
                    }
                } catch (_: Exception) {}
                try { mux.close(stream.id) } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.w(TAG, "handleClient: ${e.message}")
            try { client.close() } catch (_: Exception) {}
        }
    }

    fun stop() {
        running = false
        try { server?.close() } catch (_: Exception) {}
    }
}
