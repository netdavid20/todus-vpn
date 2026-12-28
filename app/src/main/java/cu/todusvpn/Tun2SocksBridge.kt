package cu.todusvpn

import android.util.Log

/**
 * Bridge a la librería nativa hev-socks5-tunnel.
 * En esta versión simplificada solo imprime logs y devuelve 0.
 */
object Tun2SocksBridge {
    private const val TAG = "Tun2SocksBridge"

    init {
        try {
            System.loadLibrary("hev_socks5_tunnel")
        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "No se pudo cargar libhev_socks5_tunnel: ${e.message}")
        }
    }

    @JvmStatic
    external fun start(config: String): Int

    @JvmStatic
    external fun stop(): Int
}
