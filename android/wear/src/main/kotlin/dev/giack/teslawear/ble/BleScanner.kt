package dev.giack.teslawear.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import dev.giack.teslawear.diag.Diag
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** What a scan saw; shown by the setup diagnostics. */
data class ScanReport(
    val permissionsOk: Boolean,
    val bluetoothOn: Boolean,
    val locationOn: Boolean,
    val devicesSeen: Int,
    val teslaNames: Set<String>,
    val found: Boolean,
)

/**
 * Finds the car by its advertised local name ("S" + SHA1(VIN)[:8] + "C"). Scans without a system
 * filter and matches the name itself, so a name carried only in the scan response still matches.
 */
class BleScanner(private val context: Context, private val budget: ScanBudget = ScanBudget.shared) {
    val requiredPermissions = arrayOf(
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.ACCESS_FINE_LOCATION,
    )

    fun permissionsOk(): Boolean =
        requiredPermissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    suspend fun find(localName: String, timeoutMs: Long): BluetoothDevice? =
        (look(localName, timeoutMs) as? Look.Found)?.device

    /** One scan. [Look.NotScanned] is a skipped scan, not a car that is away. */
    suspend fun look(localName: String, timeoutMs: Long): Look = scan(localName, timeoutMs).first

    /** How a presence check of [timeoutMs] should spend the shared scan budget. Does not scan. */
    fun planProbe(timeoutMs: Long, scanCapMs: Long): ProbePlan = budget.planProbe(timeoutMs, scanCapMs)

    /** Full-length scan for the diagnostics; also returns the car if it was seen. */
    suspend fun diagnose(localName: String, timeoutMs: Long): Pair<BluetoothDevice?, ScanReport> {
        val (look, report) = scan(localName, timeoutMs, stopOnMatch = false)
        return (look as? Look.Found)?.device to report
    }

    /** What [look] found. [NotScanned.retryAfterMs] is when one more scan can start, if it can. */
    sealed interface Look {
        data class Found(val device: BluetoothDevice) : Look
        data object Absent : Look
        data class NotScanned(val retryAfterMs: Long?) : Look
    }

    @SuppressLint("MissingPermission")
    private suspend fun scan(localName: String, timeoutMs: Long, stopOnMatch: Boolean = true): Pair<Look, ScanReport> {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        val locationOn = context.getSystemService(LocationManager::class.java)?.isLocationEnabled == true
        val perms = permissionsOk()
        val btOn = adapter?.isEnabled == true
        val scanner = adapter?.takeIf { perms && btOn }?.bluetoothLeScanner ?: run {
            Diag.w("BLE scan not started: permissions=$perms bluetooth=$btOn")
            return Look.NotScanned(null) to ScanReport(perms, btOn, locationOn, 0, emptySet(), false)
        }
        val wait = budget.reserve(timeoutMs) ?: run {
            Diag.w("BLE scan skipped: Android allows 5 scans per 30 s")
            return Look.NotScanned(budget.retryAfterMs().takeIf { it > 0 }) to ScanReport(perms, btOn, locationOn, 0, emptySet(), false)
        }
        if (wait > 0) {
            Diag.i("BLE scan waits $wait ms for Android's scan limit")
            kotlinx.coroutines.delay(wait)
        }
        val scanMs = timeoutMs - wait
        val seen = mutableSetOf<String>()
        val teslaNames = mutableSetOf<String>()
        val match = CompletableDeferred<BluetoothDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                seen += result.device.address
                val name = result.scanRecord?.deviceName ?: return
                if (name.length == 18 && name.startsWith("S") && name.endsWith("C")) teslaNames += name
                if (name == localName) match.complete(result.device)
            }
            override fun onScanFailed(errorCode: Int) {
                Diag.w("BLE scan failed: $errorCode")
                match.completeExceptionally(IllegalStateException("scan failed $errorCode"))
            }
        }
        scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        // Only a scan failure becomes "not found": cancellation must keep propagating.
        val device = try {
            if (stopOnMatch) withTimeoutOrNull(scanMs) { try { match.await() } catch (_: IllegalStateException) { null } }
            else { kotlinx.coroutines.delay(scanMs); if (match.isCompleted) runCatching { match.getCompleted() }.getOrNull() else null }
        } finally {
            runCatching { scanner.stopScan(callback) }
        }
        Diag.i("BLE scan ${scanMs / 1000.0} s for $localName: ${seen.size} devices, tesla=$teslaNames, found=${device != null}")
        val look = if (device != null) Look.Found(device) else Look.Absent
        return look to ScanReport(perms, btOn, locationOn, seen.size, teslaNames, device != null)
    }
}
