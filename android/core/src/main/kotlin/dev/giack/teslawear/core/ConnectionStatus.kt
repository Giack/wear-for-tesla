package dev.giack.teslawear.core

/**
 * How the watch last observed the car. Wi-Fi and cellular are not values here: neither the Fleet
 * `vehicle_data` payload this app reads nor the BLE status reports a reliable radio, so the watch
 * never invents one.
 */
enum class ConnectionStatus { BLUETOOTH, ONLINE, ASLEEP, OFFLINE }

/**
 * The stored observation, or a fallback from the last snapshot when an older save has no field.
 * A Bluetooth channel means the watch reached the car over BLE, including while it was asleep.
 */
fun Snapshot.connectionStatus(): ConnectionStatus = connection ?: when {
    channel == Channel.BLE -> ConnectionStatus.BLUETOOTH
    asleep == true -> ConnectionStatus.ASLEEP
    else -> ConnectionStatus.ONLINE
}

/** Tesla `GET /api/1/vehicles` `state`. Anything else is ignored rather than guessed. */
fun fleetListState(state: String?): ConnectionStatus? = when (state) {
    "online" -> ConnectionStatus.ONLINE
    "asleep" -> ConnectionStatus.ASLEEP
    "offline" -> ConnectionStatus.OFFLINE
    else -> null
}

/**
 * Wi-Fi vs cellular only if a payload actually carried a reliable radio. The Fleet and BLE
 * payloads this app reads do not, so this always returns null.
 */
fun fleetRadio(wifi: Boolean?, cellular: Boolean?): String? {
    // Parameters exist so a caller cannot "fill in" a radio the car never reported.
    if (wifi != null || cellular != null) return null
    return null
}

/** Stamp the observation that matches this read. */
fun Snapshot.withObservedConnection(): Snapshot = copy(
    connection = when (channel) {
        Channel.BLE -> ConnectionStatus.BLUETOOTH
        Channel.CLOUD -> if (asleep == true) ConnectionStatus.ASLEEP else ConnectionStatus.ONLINE
    },
)
