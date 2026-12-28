package cu.todusvpn

import android.content.Intent
import android.content.SharedPreferences
import android.net.VpnService
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    private lateinit var logView: TextView
    private lateinit var prefs: SharedPreferences

    companion object {
        const val PREFS = "todus_vpn"
        const val KEY_PHONE = "phone"
        const val KEY_SERVER = "server"
        const val DEFAULT_SERVER = "5353783684"
        const val ACTION_START = "cu.todusvpn.START"
        const val ACTION_STOP = "cu.todusvpn.STOP"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "ToDus VPN"
            textSize = 22f
            setPadding(0, 0, 0, 16)
        }
        root.addView(title)

        val phoneLabel = TextView(this).apply { text = "Tu número ToDus:" }
        root.addView(phoneLabel)

        val phoneInput = EditText(this).apply {
            hint = "ej: 5353014198"
            setText(prefs.getString(KEY_PHONE, ""))
        }
        root.addView(phoneInput)

        val serverLabel = TextView(this).apply { text = "Servidor ToDus:" }
        root.addView(serverLabel)

        val serverInput = EditText(this).apply {
            setText(prefs.getString(KEY_SERVER, DEFAULT_SERVER))
        }
        root.addView(serverInput)

        val connectBtn = Button(this).apply {
            text = "Conectar VPN"
            setOnClickListener {
                val phone = phoneInput.text.toString().trim()
                val server = serverInput.text.toString().trim()
                if (phone.isEmpty() || server.isEmpty()) {
                    appendLog("⚠️ Escribe tu número y el servidor")
                    return@setOnClickListener
                }
                prefs.edit().putString(KEY_PHONE, phone).putString(KEY_SERVER, server).apply()

                val intent = VpnService.prepare(this)
                if (intent != null) {
                    startActivityForResult(intent, 100)
                } else {
                    startVpn()
                }
            }
        }
        root.addView(connectBtn)

        val disconnectBtn = Button(this).apply {
            text = "Desconectar"
            setOnClickListener {
                val stop = Intent(this@MainActivity, TodusVpnService::class.java).apply {
                    action = ACTION_STOP
                }
                startService(stop)
                appendLog("🛑 Desconectando...")
            }
        }
        root.addView(disconnectBtn)

        val scroll = ScrollView(this)
        logView = TextView(this).apply {
            text = "=== LOG ===\n"
            textSize = 11f
        }
        scroll.addView(logView)
        root.addView(scroll)

        setContentView(root)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 100) {
            if (resultCode == RESULT_OK) {
                startVpn()
            } else {
                appendLog("❌ Permiso VPN denegado")
            }
        }
    }

    private fun startVpn() {
        val start = Intent(this, TodusVpnService::class.java).apply {
            action = ACTION_START
            putExtra(KEY_PHONE, prefs.getString(KEY_PHONE, ""))
            putExtra(KEY_SERVER, prefs.getString(KEY_SERVER, DEFAULT_SERVER))
        }
        startForegroundService(start)
        appendLog("🚀 Iniciando servicio VPN...")
    }

    private fun appendLog(s: String) {
        runOnUiThread { logView.append("$s\n") }
    }
}
