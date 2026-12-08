package dev.wearcodec.poc

import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.ScheduledThreadPoolExecutor
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val worker = ScheduledThreadPoolExecutor(1).apply {
        setExecuteExistingDelayedTasksAfterShutdownPolicy(false)
    }
    private val codec = CodecController(worker)
    private val audio = AudioTest()
    private val cdm by lazy { CompanionAccess(this) }
    private val bt by lazy { BluetoothDiagnostics(this, cdm) }
    private lateinit var diagnostics: TextView
    private lateinit var result: TextView
    private lateinit var audioState: TextView
    private lateinit var grant: Button
    private var binding: BluetoothProfile.ServiceListener? = null
    private var receiverRegistered = false
    @Volatile private var visible = false
    @Volatile private var profile: BluetoothA2dp? = null
    @Volatile private var selected: String? = null
    @Volatile private var proxyState = "A2DP proxy pending"
    @Volatile private var session = 0L

    private val connectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED) return
            val device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            if (intent.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == BluetoothProfile.STATE_DISCONNECTED &&
                (selected == null || device?.address == selected)) {
                endSession("A2DP disconnected")
            }
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val inset = (resources.displayMetrics.widthPixels * 0.15).roundToInt()
            setPadding(inset, inset, inset, inset)
        }
        scroll.addView(column)
        setContentView(scroll)
        fun label(value: String, size: Float = 14f) = TextView(this).also {
            it.text = value
            it.textSize = size
            it.gravity = Gravity.CENTER
            it.setPadding(0, dp(6), 0, dp(6))
            column.addView(it)
        }
        fun button(value: String, action: () -> Unit) = Button(this).also {
            it.text = value
            it.isAllCaps = false
            it.minHeight = dp(48)
            it.setOnClickListener { probe(value, action).onFailure { e -> operation(e.message.orEmpty()) } }
            column.addView(it)
        }
        label("Wear Codec PoC", 19f)
        result = label("Last operation\nReady")
        grant = button("Grant Nearby devices") { Permissions.request(this) }
        button("Refresh diagnostics") { bind(); refresh() }
        button("Choose headset") { chooseDevice() }
        button("Associate device") {
            withTarget { _, device -> onUi {
                probe("CDM associate") { cdm.associate(device) { msg ->
                    operation(msg)
                    onUi {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                        refresh()
                    }
                } }
                    .onFailure { operation(it.message.orEmpty()) }
            } }
        }
        button("Request SBC") { request(Operation.SBC) }
        button("Request AAC") { request(Operation.AAC) }
        button("Restore defaults") {
            AlertDialog.Builder(this)
                .setMessage("System priority reset is unverified. Re-request the configuration read before the first change in this connection?")
                .setPositiveButton("Request initial") { _, _ -> request(Operation.INITIAL_CONFIG) }
                .setNegativeButton("Cancel", null).show()
        }
        button("Disable optional codecs") { request(Operation.DISABLE_OPTIONAL) }
        button("Enable optional codecs") { request(Operation.ENABLE_OPTIONAL) }
        button("Play media tone (6 s)") {
            probe("Media tone") {
                audio.play({ message ->
                    audioState.text = message
                    LogBook.info(message)
                }, ::refresh)
            }.onFailure { audio.stop(); operation(it.message.orEmpty()) }
        }
        audioState = label("Tone idle")
        diagnostics = label("Reading diagnostics…")
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    override fun onStart() {
        super.onStart()
        visible = true
        bind()
        refresh()
    }

    private fun bind() {
        if (!visible || !Permissions.connect(this)) {
            proxyState = "BLUETOOTH_CONNECT required"
            return
        }
        if (!receiverRegistered) {
            registerReceiver(connectionReceiver, IntentFilter(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED),
                android.Manifest.permission.BLUETOOTH_CONNECT, null, RECEIVER_EXPORTED)
            receiverRegistered = true
        }
        if (binding != null) return
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(id: Int, proxy: BluetoothProfile) {
                if (id != BluetoothProfile.A2DP) return
                if (!visible || binding !== this) {
                    bt.adapter?.closeProfileProxy(id, proxy)
                    return
                }
                profile = proxy as BluetoothA2dp
                proxyState = "SDK profile proxy attached"
                refresh()
            }

            override fun onServiceDisconnected(id: Int) {
                if (id != BluetoothProfile.A2DP || binding !== this) return
                profile = null
                proxyState = "A2DP service disconnected"
                endSession(proxyState)
                refresh()
            }
        }
        binding = listener
        proxyState = "Waiting for A2DP proxy callback"
        val accepted = probe("SDK getProfileProxy") {
            checkNotNull(bt.adapter) { "Bluetooth adapter unavailable" }.getProfileProxy(this, listener, BluetoothProfile.A2DP)
        }
        if (accepted.getOrNull() != true) {
            binding = null
            proxyState = accepted.exceptionOrNull()?.message ?: "getProfileProxy returned false"
        }
    }

    private fun onUi(action: () -> Unit) = runOnUiThread { if (visible && !isDestroyed) action() }

    private fun operation(message: String) {
        LogBook.info(message)
        onUi { result.text = "Last operation\n$message" }
    }

    private fun refresh() {
        if (!visible) return
        grant.visibility = if (Permissions.connect(this)) android.view.View.GONE else android.view.View.VISIBLE
        val ticket = session
        worker.execute {
            if (!visible || session != ticket) return@execute
            val p = profile
            val address = selected ?: if (p != null && Permissions.connect(this))
                probe("Connected headset") { p.connectedDevices.singleOrNull()?.address }.getOrNull() else null
            val message = probe("Refresh diagnostics") { bt.describe(p, address, proxyState) }
                .getOrElse { it.message.orEmpty() }
            onUi {
                if (ticket == session) {
                    if (selected == null) selected = address
                    diagnostics.text = message
                }
            }
        }
    }

    private fun chooseDevice() {
        worker.execute {
            probe("SDK connected devices") { bt.devices(profile).map { it.address to (it.name ?: "Unnamed headset") } }
                .onFailure { operation(it.message.orEmpty()) }
                .onSuccess { list -> onUi {
                    if (list.isEmpty()) operation("No connected A2DP device")
                    else AlertDialog.Builder(this).setTitle("Connected A2DP")
                        .setItems(list.map { (address, name) -> "$name · …${address.takeLast(2)}" }.toTypedArray()) { _, index ->
                            if (selected != list[index].first) endSession("Target changed")
                            selected = list[index].first
                            refresh()
                        }.show()
                } }
        }
    }

    private fun withTarget(action: (BluetoothA2dp, BluetoothDevice) -> Unit) {
        val ticket = session
        val address = selected
        worker.execute {
            probe("Selected A2DP target") {
                check(visible && session == ticket) { "Session ended" }
                check(Permissions.connect(this)) { "Grant Nearby devices permission" }
                val p = checkNotNull(profile) { proxyState }
                checkNotNull(address) { "Refresh diagnostics or choose a headset first" }
                action(p, bt.target(p, address))
            }.onFailure { operation(it.message.orEmpty()) }
        }
    }

    private fun request(op: Operation) {
        val ticket = session
        withTarget { p, device ->
            codec.request(p, device, op, {
                visible && session == ticket && profile === p && p.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED
            }) { message ->
                operation(message)
                if (message.startsWith("Request rejected") || message.contains("+10000ms")) onUi { refresh() }
            }
        }
    }

    private fun endSession(reason: String) {
        session++
        worker.execute { codec.endSession() }
        operation("$reason · previous verification session ended")
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, grants: IntArray) {
        super.onRequestPermissionsResult(code, permissions, grants)
        if (code == 10) {
            operation("Runtime permission result: ${Permissions.describe(this)}")
            bind()
            refresh()
        }
    }

    @Deprecated("Activity result callback")
    override fun onActivityResult(code: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(code, resultCode, data)
        if (code == 20) {
            operation("CDM consent result=$resultCode")
            refresh()
        }
    }

    override fun onStop() {
        visible = false
        endSession("Activity stopped")
        audio.stop()
        if (receiverRegistered) unregisterReceiver(connectionReceiver)
        receiverRegistered = false
        binding = null
        profile?.let { bt.adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
        profile = null
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdown()
        super.onDestroy()
    }
}
