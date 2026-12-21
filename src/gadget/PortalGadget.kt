package ai.portal.heymuse

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.portalmuse.core.*
import com.portalmuse.gadget.AvatarStore
import com.portalmuse.gadget.BlePeripheral
import com.portalmuse.gadget.MuseHttp
import com.portalmuse.gadget.SecretStore
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.concurrent.thread

@SuppressLint("MissingPermission")
class PortalGadget : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val commands = Executors.newFixedThreadPool(2)
    private lateinit var store: SecretStore
    private lateinit var identity: Identity
    private var connection: MuseConnection? = null
    private var peripheral: BlePeripheral? = null
    private var phoneConnected = false
    private var lastStep: SetupStep? = null
    private var previousName: String? = null
    private var adapter: BluetoothAdapter? = null
    private val timeout = Runnable {
        endPairing("Pairing window expired. Retry with your saved token.")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        store = SecretStore(this)
        val prefs = getSharedPreferences("muse_display", MODE_PRIVATE)
        identity = prefs.getString("gadget_identity", null)?.let(::Identity)
            ?: Identity.generate().also { prefs.edit().putString("gadget_identity", it.mac).commit() }
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Muse display", NotificationManager.IMPORTANCE_LOW))
        startForeground(NOTIFICATION_ID, notification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            PAIR -> if (!pairingOpen) beginPairing()
            CANCEL -> if (pairingOpen) endPairing("Pairing closed.")
            DISCONNECT -> {
                endPairing("Disconnected")
                connection?.stop()
                store.deletePairing()
                store.sdkToken = null
                HomeCards(this).apply { clear(); clearBubble() }
                AvatarStore.clear(this)
                publish("Disconnected")
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (store.pairing != null && connection == null) startConnection()
        if (store.pairing == null && !pairingOpen) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun beginPairing() {
        val token = store.sdkToken?.takeIf(SdkToken::isValid)
            ?: return publish("Enter a valid Muse Gadget SDK token first.")
        val bluetooth = getSystemService(BluetoothManager::class.java)?.adapter
        if (bluetooth == null || !bluetooth.isEnabled) return publish("Turn on Bluetooth on the Portal.")
        adapter = bluetooth
        pairingOpen = true
        val name = identity.bleName
        if (bluetooth.name != name) {
            previousName = bluetooth.name
            if (!bluetooth.setName(name)) return endPairing("Could not set the temporary pairing name.")
        }
        publish("Opening pairing…")
        main.postDelayed(timeout, 600_000L)
        awaitName(bluetooth, name, token, 30)
    }

    private fun awaitName(bluetooth: BluetoothAdapter, name: String, token: String, attempts: Int) {
        if (!pairingOpen) return
        if (bluetooth.name != name) {
            if (attempts == 0) endPairing("Bluetooth did not apply the pairing name.")
            else main.postDelayed({ awaitName(bluetooth, name, token, attempts - 1) }, 100L)
            return
        }
        lateinit var ble: BlePeripheral
        ble = BlePeripheral(this, { state ->
            main.post {
                if (peripheral !== ble) return@post
                when (state) {
                    "connected" -> {
                        phoneConnected = true
                        publish("Bluetooth connected. Waiting for Muse to request device details…")
                    }
                    "visible" -> {
                        val message = when {
                            !phoneConnected -> "In Muse on your phone, choose $name."
                            lastStep == null -> "Bluetooth disconnected before Muse setup started. Choose $name in Muse."
                            else -> "Muse setup stopped at ${stepLabel(lastStep)}. Choose $name again in Muse."
                        }
                        lastStep = null
                        phoneConnected = false
                        publish(message)
                    }
                }
            }
        }, { main.post { if (peripheral === ble) endPairing("Bluetooth pairing could not start: $it") } })
        peripheral = ble
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "1"
        ble.start(SetupController(
            PairingSession(identity.nodeId, identity.deviceId, identity.mac, version, token),
            identity, version, ble, object : SetupNetwork {
                override fun isOnline(): Boolean {
                    val manager = getSystemService(ConnectivityManager::class.java)
                    return manager.getNetworkCapabilities(manager.activeNetwork)
                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                }

                override fun currentConnectionEntry() = JSONObject().put("ssid", "Use current connection").put("rssi", -40).put("secure", false)
            },
            provision = { credentials, commit ->
                val api = try { MuseHttp.api(this) } catch (_: Exception) { throw ProvisionFailed("auth_failed") }
                MuseProvisioning.verifyAndSave(api, credentials, commit, token, identity.nodeId,
                    System.currentTimeMillis() / 1000, save = store::savePairing)
            },
            onComplete = {
                main.postDelayed({
                    if (peripheral !== ble) return@postDelayed
                    endPairing("Paired. Connecting to Muse…")
                    connection?.drop()
                    if (connection == null) startConnection()
                }, 2000L)
            },
            onStep = { step ->
                main.post {
                    if (peripheral !== ble) return@post
                    lastStep = step
                    android.util.Log.i("PortalMuseBle", "Muse setup stage $step")
                    publish(when (step) {
                        SetupStep.DEVICE_INFO -> "Muse requested device details. Continue on your phone."
                        SetupStep.HANDSHAKE -> "Confirm the community device in Muse on your phone."
                        SetupStep.CONFIRMED -> "Muse confirmed. Choose Use current connection if asked."
                        SetupStep.PROVISIONING -> "Checking the connection with Muse…"
                    })
                }
            },
        ))
    }

    private fun stepLabel(step: SetupStep?) = when (step) {
        SetupStep.DEVICE_INFO -> "device details"
        SetupStep.HANDSHAKE -> "device confirmation"
        SetupStep.CONFIRMED -> "network selection"
        SetupStep.PROVISIONING -> "account verification"
        null -> "Bluetooth"
    }

    private fun startConnection() {
        val api = try { MuseHttp.api(this) } catch (_: Exception) {
            publish("The Portal could not establish a trusted connection to Muse.")
            return
        }
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "1"
        val cardCommands = HomeCards(this)
        val description = DeviceCommands(
            { JSONObject().put("software_version", version).put("screen", "Home tab") },
            "Portal Home is a visual dashboard. Target the speech bubble above the avatar using " +
                "display.show_bubble with text (up to 80 characters) and optional seconds (default 60). " +
                "Four messages rotate with the wake phrase and a device-clock greeting. Specify slot 1–4 to update or clear one. Use display.clear_bubble without a slot to clear all messages. " +
                "Prefer dedicated cards over text. Use display.show_emails for new emails. Write a short summary in your own words for each, including any action or deadline. Never forward raw snippets. " +
                "Use display.show_calendar for dated events, " +
                "display.show_todos for tasks and shopping, display.show_reminders for reminders, and display.show_weather for forecasts. " +
                "Send reminder due values as ISO dates or timestamps. Portal calculates relative time. List checks stay local. No alarms are scheduled. Use display.show_card for other messages. " +
                "Use display.show_graphic with graphic sun, cloud or rain for animated weather, " +
                "progress with values [65] for a percentage, or bars or line with values [2,5,3,7] for a chart. " +
                "Add a title and body for labels and context. For custom art or animations, use display.show_image " +
                "with a public HTTPS image url or inline base64 data. GIF and animated WebP loop on Home. " +
                "The portrait can play the paired Muse account's idle clip automatically. " +
                "Show one card per short stable topic. The title is the sole heading. Use the calendar or list name when known. Avoid repeating the heading in the body. " +
                "Choose priority based on what matters to the user now. " +
                "Use urgent for immediate action, high for upcoming deadlines, normal for routine tasks, low for background information. " +
                "For time-sensitive priorities include priority_seconds until the urgency passes (e.g. 900 for 15 minutes). " +
                "Use display.set_priority with topic and priority to reorder an existing card without rewriting it. " +
                "Home keeps 12 cards, highest priority first, newest first on ties. To remove one use display.clear_card with topic.",
            cardCommands,
        )
        val client = MuseConnection(
            object : PairingStore {
                override fun load() = store.pairing
                override fun replace(expected: PairingRecord, updated: PairingRecord?) = store.replacePairing(expected, updated)
            }, api, SessionFactory { url, bearer, nodeId, registered ->
                lateinit var session: LinkSession
                session = LinkSession(
                    OkHttpFrameSocket.connect(MuseHttp.client, url, bearer, MuseHttp.userAgent(this)),
                    DeviceDescription(nodeId, DEVICE_NAME, version, "hey-muse-portal-home", "Meta Portal Mini"),
                    description, commands, onRegistered = {
                        registered()
                        commands.execute {
                            if (session.isOpen) AvatarStore.sync(applicationContext, session)
                        }
                    },
                )
                session
            }, { store.sdkToken },
            onState = { state ->
                main.post {
                    if (state == ConnectionState.Revoked) {
                        AvatarStore.clear(this)
                        cardCommands.clear()
                        cardCommands.clearBubble()
                    }
                    if (running && !pairingOpen) publish(when (state) {
                        ConnectionState.Connected -> "Connected as $DEVICE_NAME"
                        ConnectionState.Connecting -> "Connecting to Muse…"
                        ConnectionState.Revoked, ConnectionState.NotPaired -> "Pair again from Launcher settings."
                        is ConnectionState.Waiting -> "Connection interrupted. Retrying…"
                    })
                }
            },
        )
        connection = client
        thread(name = "Muse display connection") { client.run() }
    }

    private fun endPairing(message: String) {
        closeBluetooth()
        publish(message)
        if (store.pairing == null && connection == null) stopSelf()
    }

    private fun closeBluetooth() {
        pairingOpen = false
        phoneConnected = false
        lastStep = null
        main.removeCallbacks(timeout)
        peripheral?.stop()
        peripheral = null
        previousName?.let { adapter?.setName(it) }
        previousName = null
        adapter = null
    }

    private fun publish(message: String) {
        status = message
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
    }

    private fun notification() = Notification.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_menu_info_details).setContentTitle("Muse display")
        .setContentText(status).setOngoing(true).build()

    override fun onDestroy() {
        running = false
        main.removeCallbacksAndMessages(null)
        closeBluetooth()
        connection?.stop()
        commands.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "muse_display"
        private const val NOTIFICATION_ID = 8
        private const val PAIR = "ai.portal.heymuse.gadget.PAIR"
        private const val CANCEL = "ai.portal.heymuse.gadget.CANCEL"
        private const val DISCONNECT = "ai.portal.heymuse.gadget.DISCONNECT"
        private const val DEVICE_NAME = "Portal Home"
        @Volatile private var running = false
        @Volatile private var pairingOpen = false
        @Volatile private var status = "Not connected"

        @JvmStatic fun statusText(): String = status
        @JvmStatic fun isPairingOpen(): Boolean = pairingOpen
        @JvmStatic fun isPaired(context: Context): Boolean = SecretStore(context).pairing != null
        @JvmStatic fun startIfPaired(context: Context) {
            if (!running && SecretStore(context).pairing != null) start(context, null)
        }
        @JvmStatic fun canRetryPairing(context: Context): Boolean {
            val store = SecretStore(context)
            return store.pairing == null && store.sdkToken?.let(SdkToken::isValid) == true
        }
        @JvmStatic fun retryPairing(context: Context): Boolean {
            if (pairingOpen || !canRetryPairing(context)) return false
            start(context, PAIR)
            return true
        }
        @JvmStatic fun pair(context: Context, token: String): Boolean {
            val clean = token.trim()
            if (pairingOpen || !SdkToken.isValid(clean)) return false
            val store = SecretStore(context)
            if (store.pairing != null) return false
            store.sdkToken = clean
            if (store.sdkToken != clean) return false
            start(context, PAIR)
            return true
        }
        @JvmStatic fun cancel(context: Context) {
            if (running) start(context, CANCEL)
        }
        @JvmStatic fun disconnect(context: Context) = start(context, DISCONNECT)
        private fun start(context: Context, action: String?) {
            context.startForegroundService(Intent(context, PortalGadget::class.java).setAction(action))
        }
    }
}
