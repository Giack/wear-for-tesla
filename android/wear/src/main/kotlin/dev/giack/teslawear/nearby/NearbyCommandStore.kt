package dev.giack.teslawear.nearby

import android.content.Context
import dev.giack.teslawear.core.Armed
import dev.giack.teslawear.core.NearbyStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The armed command and its deadline, in prefs `nearby_command`. Nothing else: no VIN, and the car's
 * address stays where the Bluetooth link keeps it.
 */
class NearbyCommandStore(context: Context) : NearbyStore {
    private val prefs = context.getSharedPreferences("nearby_command", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())

    /** For screens that show the armed command. */
    val state: StateFlow<Armed?> = _state

    override fun load(): Armed? = read()

    @android.annotation.SuppressLint("ApplySharedPref")
    override fun save(armed: Armed?) {
        val edit = prefs.edit()
        if (armed == null) edit.clear() else {
            edit.putString(KEY_CODE, armed.code).putLong(KEY_DEADLINE, armed.deadlineMs)
                .putInt(KEY_FAILURES, armed.failures).putBoolean(KEY_IN_FLIGHT, armed.inFlight)
        }
        // commit, not apply: the in-flight flag must be on disk before the command goes out, so a process
        // killed during the send cannot send it again.
        edit.commit()
        _state.value = armed
    }

    private fun read(): Armed? {
        val code = prefs.getString(KEY_CODE, null) ?: return null
        val deadline = prefs.getLong(KEY_DEADLINE, -1L).takeIf { it >= 0 } ?: return null
        return Armed(code, deadline, prefs.getInt(KEY_FAILURES, 0).coerceAtLeast(0), prefs.getBoolean(KEY_IN_FLIGHT, false))
    }

    private companion object {
        const val KEY_CODE = "code"
        const val KEY_DEADLINE = "deadlineMs"
        const val KEY_FAILURES = "failures"
        const val KEY_IN_FLIGHT = "inFlight"
    }
}
