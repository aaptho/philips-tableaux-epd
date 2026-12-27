package io.github.aaptho.tableaux.epd

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.annotation.MainThread
import com.example.epdservice.IEPDAidlCallback
import com.example.epdservice.IEPDAidlInterface
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

public data class DeviceInfo(
    public val panelName: String,
    public val panelWidth: Int,
    public val panelHeight: Int,
    public val firmware: String,
    public val waveform: String,
    public val vcom: Int,
    public val temperature: Int,
)

/**
 * Client for the EPD service installed by Philips Tableaux firmware.
 *
 * Call [bind] and [unbind] on the main thread. Commands require an active connection.
 */
public class EpdServiceClient(context: Context) {
    private val context = context.applicationContext ?: context
    private val service = MutableStateFlow<IEPDAidlInterface?>(null)
    private var connection: ServiceConnection? = null
    private val imageSendMutex = Mutex()

    @Volatile
    private var callbackStub: IEPDAidlCallback? = null

    private val _deviceInfo = MutableStateFlow<DeviceInfo?>(null)
    public val deviceInfo: StateFlow<DeviceInfo?> = _deviceInfo.asStateFlow()

    @MainThread
    public fun bind(): Boolean {
        if (connection != null) return true

        val newConnection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                if (connection !== this) return
                service.value = IEPDAidlInterface.Stub.asInterface(binder)
                Log.i(TAG, "EPD service connected")
            }

            override fun onServiceDisconnected(name: ComponentName) {
                if (connection !== this) return
                Log.w(TAG, "EPD service disconnected")
                clearService()
            }

            override fun onBindingDied(name: ComponentName) {
                if (connection === this) unbind()
            }

            override fun onNullBinding(name: ComponentName) {
                if (connection === this) unbind()
            }
        }
        connection = newConnection

        val intent = Intent().apply {
            component = ComponentName(
                "com.example.epdservice",
                "com.example.epdservice.USBConnectionService",
            )
        }
        val accepted = try {
            context.bindService(intent, newConnection, Context.BIND_AUTO_CREATE)
        } catch (error: RuntimeException) {
            unbind()
            throw error
        }
        if (!accepted) unbind()
        return accepted
    }

    @MainThread
    public fun unbind() {
        val previous = connection ?: return
        connection = null
        unregisterCallback()
        clearService()
        runCatching { context.unbindService(previous) }
            .onFailure { Log.w(TAG, "EPD service unbind failed", it) }
    }

    private fun clearService() {
        service.value = null
        callbackStub = null
        _deviceInfo.value = null
    }

    /** Returns whether a live connection is available before the timeout. */
    public suspend fun awaitConnected(timeoutMs: Long = 10_000): Boolean {
        if (service.value != null) return true
        return withTimeoutOrNull(timeoutMs.milliseconds) {
            service.first { it != null && service.value === it }
            true
        } ?: false
    }

    private fun requireService(): IEPDAidlInterface =
        checkNotNull(service.value) { "EPD service not connected" }

    public fun sendImage(
        path: String,
        x: Int = 0,
        y: Int = 0,
        w: Int = 0,
        h: Int = 0,
        dither: Boolean = false,
        forceVcom: Int = 0,
    ): Int {
        val svc = requireService()
        return svc.sendImage(path, x, y, w, h, dither, forceVcom)
    }

    public fun powerOff(seconds: Int) {
        val svc = requireService()
        svc.powerOff(seconds)
    }

    public fun setOSReboot() {
        val svc = requireService()
        svc.setOSReboot()
    }

    public fun goToSleep(seconds: Int) {
        val svc = requireService()
        svc.goToSleep(seconds)
    }

    public fun getEPDInfo() {
        val svc = requireService()
        svc.getEPDInfo()
    }

    public fun getServiceStatus(): Int {
        val svc = requireService()
        return svc.getServiceStatus()
    }

    // --- Boot app control (txn 36/37) ---

    public fun setBootApp(packageName: String) {
        val svc = requireService()
        svc.setBootApp(packageName)
    }

    public fun getBootApp(): String? {
        val svc = requireService()
        return svc.bootApp
    }

    // --- Callback registration (txn 45/46) ---

    @MainThread
    public fun registerCallback() {
        val svc = requireService()
        if (callbackStub != null) return
        val stub = object : IEPDAidlCallback.Stub() {
            override fun onServiceCallback(intent: Intent) {
                Log.i(TAG, "onServiceCallback action=${intent.action}")
                if (callbackStub === this && intent.action == ACTION_RSP_GETDEVICEINFO) {
                    _deviceInfo.value = DeviceInfo(
                        panelName = intent.getStringExtra("panelName").orEmpty(),
                        panelWidth = intent.getIntExtra("panelW", 0),
                        panelHeight = intent.getIntExtra("panelH", 0),
                        firmware = intent.getStringExtra("firmware").orEmpty(),
                        waveform = intent.getStringExtra("waveform").orEmpty(),
                        vcom = intent.getIntExtra("vcom", 0),
                        temperature = intent.getIntExtra("temperature", 0),
                    )
                }
            }
        }
        callbackStub = stub
        try {
            svc.registerCallback(stub)
        } catch (error: Exception) {
            callbackStub = null
            throw error
        }
    }

    @MainThread
    public fun unregisterCallback() {
        if (callbackStub == null) return
        callbackStub = null
        runCatching { service.value?.unregisterCallback() }
            .onFailure { Log.w(TAG, "EPD callback unregistration failed", it) }
    }

    // --- LED control (txn 7/8) ---

    public fun setLedOn(name: String, blink: Boolean = false) {
        val svc = requireService()
        svc.setLedOn(name, blink)
    }

    public fun setLedOff(name: String) {
        val svc = requireService()
        svc.setLedOff(name)
    }

    // --- Screen rotation (txn 17/18) ---

    public fun setEPDScreenRotate(degree: Int) {
        val svc = requireService()
        svc.setEPDScreenRotate(degree)
    }

    public fun getEPDScreenRotate(): Int {
        val svc = requireService()
        return svc.epdScreenRotate
    }

    /**
     * Sends a firmware-readable image path and waits for the service's completion broadcast.
     * True indicates receipt of the broadcast. False indicates the wait timed out.
     *
     * Image submission blocks the calling thread until the Binder call returns. On a UI
     * coroutine, use an I/O dispatcher for this call. The completion timeout starts after submission.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag") // API 30–32 use the legacy overload.
    public suspend fun sendImageAndAwaitResult(
        path: String,
        x: Int = 0,
        y: Int = 0,
        w: Int = 0,
        h: Int = 0,
        dither: Boolean = false,
        forceVcom: Int = 0,
        timeoutMs: Long = 60_000,
    ): Boolean = imageSendMutex.withLock {
        val completed = CompletableDeferred<Unit>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == ACTION_RSP_SENDIMAGE) completed.complete(Unit)
            }
        }
        val filter = IntentFilter(ACTION_RSP_SENDIMAGE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        try {
            currentCoroutineContext().ensureActive()
            val resultCode = sendImage(path, x, y, w, h, dither, forceVcom)
            Log.i(TAG, "sendImage returned $resultCode, waiting for RSP_SENDIMAGE broadcast")
            withTimeoutOrNull(timeoutMs.milliseconds) {
                completed.await()
                true
            } ?: false
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    public companion object {
        private const val TAG = "EpdServiceClient"
        public const val ACTION_RSP_SENDIMAGE: String = "android.epdservice.action.RSP_SENDIMAGE"
        public const val ACTION_RSP_GETDEVICEINFO: String =
            "android.epdservice.action.RSP_GETDEVICEINFO"
        public const val ACTION_RSP_READY: String = "android.epdservice.action.RSP_READY"
    }
}
