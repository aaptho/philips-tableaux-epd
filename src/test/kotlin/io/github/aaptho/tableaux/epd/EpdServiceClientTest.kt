package io.github.aaptho.tableaux.epd

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Binder
import android.os.IInterface
import com.example.epdservice.IEPDAidlCallback
import com.example.epdservice.IEPDAidlInterface
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EpdServiceClientTest {
    private val context = TestContext()
    private val client = EpdServiceClient(context)

    @Test
    fun disconnectWaitsForReconnectAndUnbindIgnoresOldConnection() = runTest {
        assertTrue(client.bind())
        val firstConnection = context.connection
        context.connect()
        assertTrue(client.awaitConnected())

        firstConnection.onServiceDisconnected(context.component)
        assertFalse(client.awaitConnected(timeoutMs = 10))
        assertThrows(IllegalStateException::class.java) { client.getServiceStatus() }

        val reconnected = async { client.awaitConnected() }
        runCurrent()
        context.connect()
        assertTrue(reconnected.await())

        client.unbind()
        assertTrue(client.bind())
        context.connect(firstConnection)
        assertFalse(client.awaitConnected(timeoutMs = 10))
        context.connect()
        assertTrue(client.awaitConnected())
    }

    @Test
    fun immediateCompletionIsReceivedAndReceiverIsRemoved() = runTest {
        client.bind()
        context.connect()
        context.onSendImage = { context.completeImage() }

        assertTrue(client.sendImageAndAwaitResult("image.png"))
        assertNull(context.receiver)
        assertEquals(1, context.unregisterCount)
    }

    @Test
    fun timeoutRemovesReceiver() = runTest {
        client.bind()
        context.connect()

        assertFalse(client.sendImageAndAwaitResult("image.png", timeoutMs = 10))
        assertNull(context.receiver)
        assertEquals(1, context.unregisterCount)
    }

    @Test
    fun sendFailureRemovesReceiver() = runTest {
        client.bind()
        context.connect()
        context.onSendImage = { error("send failed") }

        val result = runCatching { client.sendImageAndAwaitResult("image.png") }
        assertEquals("send failed", result.exceptionOrNull()?.message)
        assertNull(context.receiver)
        assertEquals(1, context.unregisterCount)
    }

    @Test
    fun cancellationRemovesReceiverAndAllowsNextSend() = runTest {
        client.bind()
        context.connect()

        val first = async { client.sendImageAndAwaitResult("first.png") }
        val second = async { client.sendImageAndAwaitResult("second.png") }
        runCurrent()
        assertEquals(listOf("first.png"), context.sentPaths)

        first.cancelAndJoin()
        runCurrent()
        assertEquals(listOf("first.png", "second.png"), context.sentPaths)
        context.completeImage()
        assertTrue(second.await())
        assertNull(context.receiver)
        assertEquals(2, context.unregisterCount)
    }

    private class TestContext : ContextWrapper(null) {
        val component = ComponentName("com.example.epdservice", "USBConnectionService")
        lateinit var connection: ServiceConnection
        var receiver: BroadcastReceiver? = null
            private set
        var unregisterCount = 0
            private set
        var onSendImage: () -> Unit = {}
        val sentPaths = mutableListOf<String>()

        private val service = object : IEPDAidlInterface.Stub() {
            override fun sendImage(
                path: String,
                x: Int,
                y: Int,
                w: Int,
                h: Int,
                dither: Boolean,
                forceVcom: Int,
            ): Int {
                sentPaths += path
                onSendImage()
                return 0
            }

            override fun goToSleep(sleepSec: Int) = Unit
            override fun getEPDInfo() = Unit
            override fun setLedOn(name: String, blink: Boolean) = Unit
            override fun setLedOff(name: String) = Unit
            override fun powerOff(powerOffSec: Int) = Unit
            override fun setOSReboot() = Unit
            override fun setEPDScreenRotate(degree: Int) = Unit
            override fun getEPDScreenRotate() = 0
            override fun getServiceStatus() = 0
            override fun setBootApp(packageName: String) = Unit
            override fun getBootApp() = ""
            override fun registerCallback(callback: IEPDAidlCallback) = Unit
            override fun unregisterCallback() = Unit
        }

        private val binder = object : Binder() {
            override fun queryLocalInterface(descriptor: String): IInterface = service
        }

        override fun bindService(intent: Intent, connection: ServiceConnection, flags: Int): Boolean {
            this.connection = connection
            return true
        }

        override fun unbindService(connection: ServiceConnection) = Unit

        fun connect(connection: ServiceConnection = this.connection) {
            connection.onServiceConnected(component, binder)
        }

        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? =
            recordReceiver(receiver)

        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter, flags: Int): Intent? =
            recordReceiver(receiver)

        private fun recordReceiver(receiver: BroadcastReceiver?): Intent? {
            check(this.receiver == null)
            this.receiver = checkNotNull(receiver)
            return null
        }

        override fun unregisterReceiver(receiver: BroadcastReceiver) {
            check(this.receiver === receiver)
            this.receiver = null
            unregisterCount++
        }

        fun completeImage() {
            checkNotNull(receiver).onReceive(this, object : Intent() {
                override fun getAction(): String = EpdServiceClient.ACTION_RSP_SENDIMAGE
            })
        }
    }
}
