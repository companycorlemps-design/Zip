package com.ccl.pos

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import com.sunmi.peripheral.printer.InnerPrinterCallback
import com.sunmi.peripheral.printer.InnerPrinterManager
import com.sunmi.peripheral.printer.InnerResultCallback
import com.sunmi.peripheral.printer.SunmiPrinterService
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Enprimant entegre SUNMI (V1/V2/P2...) via sèvis AIDL ofisyèl la. */
class SunmiPrinter(private val ctx: Context) {
    @Volatile private var service: SunmiPrinterService? = null
    @Volatile private var bindTried = false

    fun isSunmiDevice(): Boolean {
        val m = (Build.MANUFACTURER ?: "").lowercase()
        val b = (Build.BRAND ?: "").lowercase()
        return m.contains("sunmi") || b.contains("sunmi")
    }

    @Synchronized
    private fun ensureBound(): SunmiPrinterService {
        service?.let { return it }
        if (!bindTried) {
            bindTried = true
            try {
                InnerPrinterManager.getInstance().bindService(ctx, object : InnerPrinterCallback() {
                    override fun onConnected(s: SunmiPrinterService) { service = s }
                    override fun onDisconnected() { service = null; bindTried = false }
                })
            } catch (e: Exception) { bindTried = false; throw e }
        }
        // Tann kout tan sèvis la konekte (premye enprime apre louvri aplikasyon an)
        val end = System.currentTimeMillis() + 4000
        while (service == null && System.currentTimeMillis() < end) Thread.sleep(100)
        return service ?: throw IllegalStateException("Sèvis enprimant Sunmi pa disponib")
    }

    fun send(bytes: ByteArray) {
        val s = ensureBound()
        val latch = CountDownLatch(1)
        var error: String? = null
        s.sendRAWData(bytes, object : InnerResultCallback() {
            override fun onRunResult(isSuccess: Boolean) { if (!isSuccess) error = "Echèk enprimant Sunmi"; latch.countDown() }
            override fun onReturnString(result: String?) {}
            override fun onRaiseException(code: Int, msg: String?) { error = "Sunmi ($code): $msg"; latch.countDown() }
            override fun onPrintResult(code: Int, msg: String?) {}
        })
        if (!latch.await(15, TimeUnit.SECONDS)) throw IllegalStateException("Enprimant Sunmi pa reponn")
        error?.let { throw IllegalStateException(it) }
    }

    fun unbind() {
        try { InnerPrinterManager.getInstance().unBindService(ctx, object : InnerPrinterCallback() {
            override fun onConnected(s: SunmiPrinterService) {}
            override fun onDisconnected() {}
        }) } catch (_: Exception) {}
        service = null
    }
}

/** Bluetooth klasik (SPP / RFCOMM) pou enprimant tèmik ekstèn deja pè. */
object BtTransport {
    private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    @SuppressLint("MissingPermission")
    fun send(adapter: BluetoothAdapter?, address: String, bytes: ByteArray) {
        if (adapter == null || !adapter.isEnabled) throw IllegalStateException("Bluetooth pa aktive")
        if (address.isBlank()) throw IllegalStateException("Chwazi yon enprimant Bluetooth")
        val dev = adapter.getRemoteDevice(address)
        adapter.cancelDiscovery()
        val sock = dev.createRfcommSocketToServiceRecord(SPP)
        try {
            sock.connect()
            sock.outputStream.use { out ->
                var i = 0
                while (i < bytes.size) {
                    val n = minOf(512, bytes.size - i)
                    out.write(bytes, i, n); i += n
                    Thread.sleep(15)
                }
                out.flush()
            }
            Thread.sleep(300)
        } finally { try { sock.close() } catch (_: Exception) {} }
    }
}

/** Enprimant rezo (ESC/POS sou TCP, pò 9100 pa default). */
object NetTransport {
    fun send(address: String, bytes: ByteArray) {
        val a = address.trim()
        if (a.isEmpty()) throw IllegalStateException("Mete adrès IP enprimant lan")
        val host = a.substringBefore(":")
        val port = a.substringAfter(":", "9100").toIntOrNull() ?: 9100
        Socket().use { s ->
            s.connect(InetSocketAddress(host, port), 5000)
            s.getOutputStream().apply { write(bytes); flush() }
        }
    }
}

/** Enprimant USB (klas 7 = Printer) atravè OTG. */
object UsbTransport {
    private const val ACTION_PERM = "com.ccl.pos.USB_PERMISSION"

    private fun manager(ctx: Context) = ctx.getSystemService(Context.USB_SERVICE) as UsbManager

    private fun isPrinter(d: UsbDevice): Boolean =
        (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_PRINTER }

    fun list(ctx: Context): JSONArray {
        val arr = JSONArray()
        try {
            manager(ctx).deviceList.values.filter { isPrinter(it) }.forEach {
                arr.put(JSONObject().put("name", it.productName ?: "Enprimant USB").put("address", it.deviceName))
            }
        } catch (_: Exception) {}
        return arr
    }

    fun send(activity: Activity, address: String, bytes: ByteArray) {
        val mgr = manager(activity)
        val dev = mgr.deviceList.values.firstOrNull { it.deviceName == address && isPrinter(it) }
            ?: mgr.deviceList.values.firstOrNull { isPrinter(it) }
            ?: throw IllegalStateException("Pa gen enprimant USB branche")

        if (!mgr.hasPermission(dev)) {
            requestPermission(activity, mgr, dev)
            if (!mgr.hasPermission(dev)) throw IllegalStateException("Pèmisyon USB refize")
        }
        val intf = (0 until dev.interfaceCount).map { dev.getInterface(it) }
            .first { it.interfaceClass == UsbConstants.USB_CLASS_PRINTER }
        val ep = (0 until intf.endpointCount).map { intf.getEndpoint(it) }
            .firstOrNull { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_OUT }
            ?: throw IllegalStateException("Pa jwenn kanal sòti USB")
        val conn = mgr.openDevice(dev) ?: throw IllegalStateException("Pa ka louvri aparèy USB")
        try {
            conn.claimInterface(intf, true)
            var i = 0
            while (i < bytes.size) {
                val n = minOf(4096, bytes.size - i)
                val chunk = bytes.copyOfRange(i, i + n)
                val r = conn.bulkTransfer(ep, chunk, chunk.size, 5000)
                if (r < 0) throw IllegalStateException("Erè transfè USB")
                i += n
            }
        } finally { try { conn.releaseInterface(intf) } catch (_: Exception) {}; conn.close() }
    }

    private fun requestPermission(activity: Activity, mgr: UsbManager, dev: UsbDevice) {
        val latch = CountDownLatch(1)
        val rec = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { latch.countDown() }
        }
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(activity, 0, Intent(ACTION_PERM).setPackage(activity.packageName), flags)
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(rec, IntentFilter(ACTION_PERM), Context.RECEIVER_NOT_EXPORTED)
        else activity.registerReceiver(rec, IntentFilter(ACTION_PERM))
        try {
            mgr.requestPermission(dev, pi)
            latch.await(30, TimeUnit.SECONDS)
        } finally { try { activity.unregisterReceiver(rec) } catch (_: Exception) {} }
    }
}
