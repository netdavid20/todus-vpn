package cu.todusvpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean

class TodusVpnService : VpnService() {

    companion object {
        private const val TAG = "TodusVpnService"
        private const val CHANNEL_ID = "todus_vpn_conn"
        private const val NOTIF_ID = 2001
        private const val KEY_PHONE = "phone"
        private const val KEY_SERVER = "server"
    }

    private var vpnInterface: ParcelFileDescriptor? = null
    private var signaling: Signaling? = null
    private var localProxy: LocalProxy? = null
    private var mux: TcpMux? = null
    @Volatile private var isRunning = false
    private val reconnecting = AtomicBoolean(false)
    private var reconnectThread: Thread? = null
    private var currentPhone: String = ""
    private var currentServer: String = ""

    private val networkReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (context == null) return
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
            val active = cm.activeNetwork ?: return
            val caps = cm.getNetworkCapabilities(active) ?: return
            val available = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (available && isRunning && mux == null) {
                Log.i(TAG, "Red volvió, reconectando...")
                reconnectNow()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        registerReceiver(networkReceiver, IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            "cu.todusvpn.STOP" -> {
                stopEverything()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                currentPhone = intent?.getStringExtra(KEY_PHONE) ?: ""
                currentServer = intent?.getStringExtra(KEY_SERVER) ?: ""
                if (currentPhone.isEmpty() || currentServer.isEmpty()) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                startForegroundWithNotification()
                startEverything()
            }
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "ToDus VPN Conexión",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Estado de la conexión VPN ToDus"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(ch)
        }
    }

    private fun startForegroundWithNotification() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Conectado al servidor ToDus")
            .setContentText("Servidor: $currentServer · VPN activa")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun startEverything() {
        if (isRunning) return
        isRunning = true

        localProxy = LocalProxy { mux }
        localProxy?.start()

        startSignaling()
    }

    private fun startSignaling() {
        signaling = Signaling(
            context = this,
            apkPhone = currentPhone,
            serverPhone = currentServer,
            log = { msg -> Log.d(TAG, msg) },
            onTunnelReady = { m ->
                mux = m
                setupVpnInterface()
            },
            onTunnelClosed = {
                if (isRunning) scheduleReconnect()
            },
            onError = { msg ->
                Log.e(TAG, "Signaling error: $msg")
                if (isRunning) scheduleReconnect()
            }
        )
        signaling?.start()
    }

    private fun setupVpnInterface() {
        if (vpnInterface != null) return
        try {
            val builder = Builder()
                .addAddress("10.8.0.2", 32)
                .addRoute("0.0.0.0", 0)
                .addDnsServer("10.8.0.1")
                .setMtu(1500)
                .setSession("ToDus VPN")
                .setConfigureIntent(
                    PendingIntent.getActivity(
                        this, 0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )

            vpnInterface = builder.establish()
            Log.i(TAG, "VPN interface establecida: ${vpnInterface != null}")
        } catch (e: Exception) {
            Log.e(TAG, "setupVpnInterface error", e)
        }
    }

    private fun scheduleReconnect() {
        if (!isRunning) return
        if (!reconnecting.compareAndSet(false, true)) return

        reconnectThread = Thread {
            var delay = 5000L
            var attempt = 0
            while (isRunning && attempt < 20) {
                attempt++
                Log.i(TAG, "Reconexión intento $attempt en ${delay}ms")
                try { Thread.sleep(delay) } catch (_: InterruptedException) { break }
                if (!isRunning) break

                try {
                    tearDownTunnel()
                    startSignaling()
                    reconnecting.set(false)
                    return@Thread
                } catch (e: Exception) {
                    Log.w(TAG, "Reconexión falló: ${e.message}")
                    delay = minOf(delay * 2, 60000L)
                }
            }
            reconnecting.set(false)
        }.apply { isDaemon = true; start() }
    }

    private fun reconnectNow() {
        if (!isRunning) return
        if (!reconnecting.compareAndSet(false, true)) return
        Thread {
            try {
                tearDownTunnel()
                startSignaling()
            } catch (e: Exception) {
                Log.w(TAG, "reconnectNow: ${e.message}")
            }
            reconnecting.set(false)
        }.apply { isDaemon = true; start() }
    }

    private fun tearDownTunnel() {
        try { signaling?.stop() } catch (_: Exception) {}
        try { vpnInterface?.close() } catch (_: Exception) {}
        vpnInterface = null
        mux = null
    }

    private fun stopEverything() {
        isRunning = false
        tearDownTunnel()
        try { localProxy?.stop() } catch (_: Exception) {}
        signaling?.stop()
        reconnectThread?.interrupt()
    }

    override fun onDestroy() {
        stopEverything()
        try { unregisterReceiver(networkReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onRevoke() {
        stopEverything()
        super.onRevoke()
    }
}
