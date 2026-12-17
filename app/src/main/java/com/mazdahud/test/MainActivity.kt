package com.mazdahud.test

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.os.RemoteException
import android.widget.Button
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.syu.ipc.IModuleCallback
import com.syu.ipc.IRemoteModule
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mazda HUD Test V0.1
 * Verified parameters from 190000000_com.syu.canbus.apk & 190000000_com.syu.ms.apk:
 * - Service Action: "com.syu.ms.canbus" in package "com.syu.ms" (Module ID 7)
 * - HUD Height Command: IRemoteModule.cmd(0, intArrayOf(14, target), null, null)
 * - Valid Internal Range: 0..26 (Display = internal - 13)
 * - Feedback UpdateCode: 11 (U_CARSET_INFO5)
 *
 * Safety rules:
 * - NEVER auto-sends commands on startup or while dragging SeekBar.
 * - ONLY sends a single command when user explicitly taps "ÁP DỤNG GIÁ TRỊ ĐÃ CHỌN".
 * - Strictly clamps value to 0..26.
 * - Never fakes feedback confirmation.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val SYU_MS_PACKAGE = "com.syu.ms"
        private const val SYU_CANBUS_ACTION = "com.syu.ms.canbus"
        private const val CMD_CAR_SET = 0
        private const val FUNC_HUD_HEIGHT = 14
        private const val UPDATE_CODE_HUD_HEIGHT = 11
        private const val MIN_HUD_VALUE = 0
        private const val MAX_HUD_VALUE = 26
    }

    private lateinit var tvConnectionState: TextView
    private lateinit var tvRequestedValue: TextView
    private lateinit var tvFeedbackValue: TextView
    private lateinit var seekHudHeight: SeekBar
    private lateinit var btnMinus: Button
    private lateinit var btnPlus: Button
    private lateinit var btnConnect: Button
    private lateinit var btnApply: Button
    private lateinit var btnExportLog: Button
    private lateinit var tvLog: TextView
    private lateinit var scrollLog: ScrollView

    private var remoteModule: IRemoteModule? = null
    private var isBound = false
    private var selectedValue = 13
    private var lastFeedbackValue: Int? = null

    private val logEntries = JSONArray()
    private val logBuffer = StringBuilder()

    private val moduleCallback = object : IModuleCallback.Stub() {
        override fun update(updateCode: Int, ints: IntArray?, flts: FloatArray?, strs: Array<out String>?) {
            if (updateCode == UPDATE_CODE_HUD_HEIGHT && ints != null && ints.isNotEmpty()) {
                val fb = ints[0]
                runOnUiThread {
                    lastFeedbackValue = fb
                    tvFeedbackValue.text = "$fb (Hiển thị: ${formatDisplay(fb)})"
                    appendLog("FEEDBACK", "updateCode=$updateCode, DATA[11]=$fb (display=${formatDisplay(fb)})")
                }
            }
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val proxy = IRemoteModule.Stub.asInterface(service)
            remoteModule = proxy
            if (proxy == null) {
                tvConnectionState.text = "FYT: Lỗi Binder (null)"
                btnApply.isEnabled = false
                appendLog("ERROR", "onServiceConnected nhung IRemoteModule.Stub.asInterface tra ve null")
                return
            }

            tvConnectionState.text = "FYT: Đã kết nối (Canbus)"
            btnApply.isEnabled = true
            appendLog("INFO", "Da ket noi com.syu.ms.canbus thanh cong.")

            // Register read-only feedback listener for updateCode 11 (HUD height)
            try {
                proxy.register(moduleCallback, UPDATE_CODE_HUD_HEIGHT, 1)
                appendLog("INFO", "Da dang ky lang nghe phan hoi updateCode=$UPDATE_CODE_HUD_HEIGHT (DATA[11]).")
            } catch (e: SecurityException) {
                appendLog("ERROR", "SecurityException khi register callback: ${e.message}")
            } catch (e: RemoteException) {
                appendLog("ERROR", "RemoteException khi register callback: ${e.message}")
            } catch (e: Throwable) {
                appendLog("ERROR", "Loi khi register callback: ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteModule = null
            tvConnectionState.text = "FYT: Mất kết nối"
            btnApply.isEnabled = false
            appendLog("WARN", "Mat ket noi voi com.syu.ms.canbus.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvConnectionState = findViewById(R.id.tvConnectionState)
        tvRequestedValue = findViewById(R.id.tvRequestedValue)
        tvFeedbackValue = findViewById(R.id.tvFeedbackValue)
        seekHudHeight = findViewById(R.id.seekHudHeight)
        btnMinus = findViewById(R.id.btnMinus)
        btnPlus = findViewById(R.id.btnPlus)
        btnConnect = findViewById(R.id.btnConnect)
        btnApply = findViewById(R.id.btnApply)
        btnExportLog = findViewById(R.id.btnExportLog)
        tvLog = findViewById(R.id.tvLog)
        scrollLog = findViewById(R.id.scrollLog)

        updateSelectedUi(13)

        // SeekBar NEVER sends commands automatically
        seekHudHeight.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                updateSelectedUi(progress.coerceIn(MIN_HUD_VALUE, MAX_HUD_VALUE))
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        btnMinus.setOnClickListener {
            updateSelectedUi((selectedValue - 1).coerceIn(MIN_HUD_VALUE, MAX_HUD_VALUE))
        }
        btnPlus.setOnClickListener {
            updateSelectedUi((selectedValue + 1).coerceIn(MIN_HUD_VALUE, MAX_HUD_VALUE))
        }

        findViewById<Button>(R.id.btnPreset0).setOnClickListener { updateSelectedUi(0) }
        findViewById<Button>(R.id.btnPreset6).setOnClickListener { updateSelectedUi(6) }
        findViewById<Button>(R.id.btnPreset13).setOnClickListener { updateSelectedUi(13) }
        findViewById<Button>(R.id.btnPreset20).setOnClickListener { updateSelectedUi(20) }
        findViewById<Button>(R.id.btnPreset26).setOnClickListener { updateSelectedUi(26) }

        btnConnect.setOnClickListener { connectFytService() }
        btnApply.setOnClickListener { applySelectedHudHeight() }
        btnExportLog.setOnClickListener { exportLogs() }

        appendLog("INIT", "Mazda HUD Test V0.1 san sang. Chua gui lenh nao. Bam 'Ket noi FYT' de bat dau.")
    }

    private fun updateSelectedUi(value: Int) {
        selectedValue = value.coerceIn(MIN_HUD_VALUE, MAX_HUD_VALUE)
        if (seekHudHeight.progress != selectedValue) {
            seekHudHeight.progress = selectedValue
        }
        tvRequestedValue.text = "$selectedValue (Hiển thị: ${formatDisplay(selectedValue)})"
    }

    private fun formatDisplay(internalVal: Int): String {
        val diff = internalVal - 13
        return if (diff > 0) "+$diff" else "$diff"
    }

    private fun connectFytService() {
        if (isBound) {
            appendLog("INFO", "Dang ket noi san voi com.syu.ms.canbus.")
            return
        }
        try {
            val intent = Intent(SYU_CANBUS_ACTION).setPackage(SYU_MS_PACKAGE)
            val ok = bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
            if (ok) {
                isBound = true
                tvConnectionState.text = "FYT: Đang kết nối..."
                appendLog("INFO", "bindService(com.syu.ms.canbus) = true, dang cho callback...")
            } else {
                tvConnectionState.text = "FYT: Không kết nối được"
                appendLog("ERROR", "bindService(com.syu.ms.canbus) tra ve false.")
            }
        } catch (se: SecurityException) {
            tvConnectionState.text = "FYT: Bị chặn quyền"
            appendLog("ERROR", "SecurityException khi bindService: ${se.message}")
        } catch (e: Throwable) {
            tvConnectionState.text = "FYT: Lỗi kết nối"
            appendLog("ERROR", "Loi khi bindService: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun applySelectedHudHeight() {
        val proxy = remoteModule
        if (proxy == null) {
            appendLog("ERROR", "Chua ket noi FYT. Hay bam 'Ket noi FYT' truoc.")
            return
        }
        val target = selectedValue.coerceIn(MIN_HUD_VALUE, MAX_HUD_VALUE)
        try {
            proxy.cmd(CMD_CAR_SET, intArrayOf(FUNC_HUD_HEIGHT, target), null, null)
            appendLog(
                "CMD_SENT",
                "Da gui cmd(0, [14, $target]) | display=${formatDisplay(target)} | feedback_truoc_do=${lastFeedbackValue ?: "none"}"
            )
        } catch (se: SecurityException) {
            appendLog("ERROR", "SecurityException khi gui cmd: ${se.message}")
        } catch (re: RemoteException) {
            appendLog("ERROR", "RemoteException khi gui cmd: ${re.message}")
        } catch (e: Throwable) {
            appendLog("ERROR", "Loi khi gui cmd: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun exportLogs() {
        try {
            val baseDir = getExternalFilesDir(null) ?: cacheDir
            val logDir = File(baseDir, "logs")
            if (!logDir.exists()) logDir.mkdirs()

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val txtFile = File(logDir, "mazda_hud_test_$stamp.txt")
            val jsonFile = File(logDir, "mazda_hud_test_$stamp.json")

            txtFile.writeText(logBuffer.toString(), Charsets.UTF_8)
            val root = JSONObject().apply {
                put("app", "Mazda HUD Test V0.1")
                put("lastRequested", selectedValue)
                put("lastFeedback", lastFeedbackValue ?: JSONObject.NULL)
                put("events", logEntries)
            }
            jsonFile.writeText(root.toString(2), Charsets.UTF_8)

            appendLog("EXPORT", "Da luu log tai:\n${txtFile.absolutePath}\n${jsonFile.absolutePath}")
        } catch (e: Throwable) {
            appendLog("ERROR", "Loi xuat log: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun appendLog(level: String, message: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "[$ts][$level] $message"
        logBuffer.append(line).append("\n")
        logEntries.put(JSONObject().apply {
            put("time", ts)
            put("level", level)
            put("message", message)
        })
        tvLog.text = logBuffer.toString()
        scrollLog.post { scrollLog.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            remoteModule?.unregister(moduleCallback, UPDATE_CODE_HUD_HEIGHT)
        } catch (_: Throwable) {
        }
        if (isBound) {
            try {
                unbindService(serviceConnection)
            } catch (_: Throwable) {
            }
            isBound = false
        }
    }
}
