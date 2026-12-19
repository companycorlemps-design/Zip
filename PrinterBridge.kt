package com.ccl.pos

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * Pon JavaScript <-> enprimant. Non "CCLAndroid" ak siyati metòd yo
 * koresponn egzakteman ak sa index.html atann:
 *
 *   print(id, base64Escpos)  -> rezilta rive pa window.onCCLPrint(id, ok, msg)
 *   getConfig()              -> JSON {mode, address, rawbtInstalled, sunmi}
 *   setConfig(mode, address)
 *   listBluetooth()          -> JSON [{name, address}]
 *   listUsb()                -> JSON [{name, address}]
 *
 * Modes: auto | rawbt | bt | usb | net
 *  - auto / rawbt : SUNMI entegre -> \"IposPrinter\" (Q1/Q2/Q2i) -> RawBT
 *  - bt  : enprimant Bluetooth deja pè (SPP/RFCOMM)
 *  - usb : enprimant USB (OTG)
 *  - net : enprimant rezo, adrès "ip" oswa "ip:port" (default 9100)
 */
class PrinterBridge(private val activity: Activity, private val webView: WebView) {

    private val prefs = activity.getSharedPreferences("ccl_printer", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()   // yon sèl travay alafwa: evite tikè melanje
    private val sunmi = SunmiPrinter(activity.applicationContext)

    fun shutdown() {
        sunmi.unbind()
        io.shutdownNow()
    }

    // ---------------------------------------------------------------- JS API

    @JavascriptInterface
    fun print(id: String, base64: String) {
        io.execute {
            try {
                val bytes = Base64.decode(base64, Base64.DEFAULT)
                val msg = route(bytes)
                reply(id, true, msg)
            } catch (e: Exception) {
                reply(id, false, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    @JavascriptInterface
    fun getConfig(): String = JSONObject().apply {
        put("mode", prefs.getString("mode", "auto"))
        put("address", prefs.getString("address", ""))
        put("rawbtInstalled", RawBt.isInstalled(activity))
        put("sunmi", sunmi.isSunmiDevice())
    }.toString()

    @JavascriptInterface
    fun setConfig(mode: String, address: String) {
        val allowed = setOf("auto", "rawbt", "bt", "usb", "net")
        prefs.edit()
            .putString("mode", if (mode in allowed) mode else "auto")
            .putString("address", address)
            .apply()
    }

    @SuppressLint("MissingPermission")
    @JavascriptInterface
    fun listBluetooth(): String {
        val arr = JSONArray()
        try {
            if (!hasBtPermission()) { requestBtPermission(); return arr.toString() }
            val adapter = btAdapter() ?: return arr.toString()
            adapter.bondedDevices.forEach {
                arr.put(JSONObject().put("name", it.name ?: "Enprimant").put("address", it.address))
            }
        } catch (_: Exception) {}
        return arr.toString()
    }

    @JavascriptInterface
    fun listUsb(): String = UsbTransport.list(activity).toString()

    // ---------------------------------------------------------------- routing

    private fun route(bytes: ByteArray): String {
        val mode = prefs.getString("mode", "auto") ?: "auto"
        val address = prefs.getString("address", "") ?: ""
        return when (mode) {
            "bt" -> { requireBt(); BtTransport.send(btAdapter(), address, bytes); "Voye pa Bluetooth" }
            "usb" -> { UsbTransport.send(activity, address, bytes); "Voye pa USB" }
            "net" -> { NetTransport.send(address, bytes); "Voye pa rezo" }
            else -> builtIn(bytes)   // auto + rawbt
        }
    }

    /** Enprimant entegre: Sunmi dirèk -> "IposPrinter" (Q1/Q2/Q2i) -> RawBT. */
    private fun builtIn(bytes: ByteArray): String {
        var lastError: Exception? = null

        if (sunmi.isSunmiDevice()) {
            try { sunmi.send(bytes); return "Voye sou enprimant Sunmi" }
            catch (e: Exception) { lastError = e }
        }

        // Q1/Q2/Q2i (iPos): enprimant entegre a parèt kòm yon aparèy Bluetooth pè ki rele "IposPrinter".
        findIposPrinter()?.let { addr ->
            try { BtTransport.send(btAdapter(), addr, bytes); return "Voye sou enprimant entegre (IposPrinter)" }
            catch (e: Exception) { lastError = e }
        }

        if (RawBt.isInstalled(activity)) {
            RawBt.send(activity, bytes)
            return "Voye bay RawBT"
        }
        throw lastError ?: IllegalStateException(
            "Pa jwenn enprimant entegre. Aktive Bluetooth epi tcheke si \"IposPrinter\" nan lis aparèy pè yo, oswa enstale RawBT."
        )
    }

    @SuppressLint("MissingPermission")
    private fun findIposPrinter(): String? {
        if (!hasBtPermission()) return null
        val a = btAdapter() ?: return null
        if (!a.isEnabled) return null
        return a.bondedDevices.firstOrNull { (it.name ?: "").contains("ipos", ignoreCase = true) }?.address
    }

    // ---------------------------------------------------------------- helpers

    private fun reply(id: String, ok: Boolean, msg: String) {
        val js = "window.onCCLPrint && window.onCCLPrint(${JSONObject.quote(id)}, $ok, ${JSONObject.quote(msg)});"
        webView.post { webView.evaluateJavascript(js, null) }
    }

    private fun btAdapter(): BluetoothAdapter? {
        val mgr = activity.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        return mgr?.adapter
    }

    private fun hasBtPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun requestBtPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            activity.runOnUiThread {
                activity.requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 7)
            }
        }
    }

    private fun requireBt() {
        if (!hasBtPermission()) {
            requestBtPermission()
            throw IllegalStateException("Pèmèt aksè Bluetooth epi re-eseye.")
        }
    }
}

/** RawBT: https://rawbt.ru/ — aplikasyon ki pale ak enprimant la (Sunmi, Q2i AIDL/POS, BT, USB...). */
object RawBt {
    const val PACKAGE = "ru.a402d.rawbtprinter"

    fun isInstalled(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(PACKAGE, 0); true
    } catch (_: Exception) { false }

    fun send(activity: Activity, bytes: ByteArray) {
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("rawbt:base64,$b64")).apply {
            setPackage(PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(i)
    }
}
