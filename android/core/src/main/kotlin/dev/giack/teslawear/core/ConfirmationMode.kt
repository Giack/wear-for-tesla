package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.VehicleCommand

/** How a command is sent after the user chooses it. Hold is the default for every command. */
enum class ConfirmationMode { HOLD, SINGLE_TAP }

/** Where the command was started. Voice speech is separate from deep links and shortcuts. */
enum class CommandSurface { TILE, HOME, COMPLICATION, DEEP_LINK, SHORTCUT, VOICE, NEARBY_ARM }

/**
 * Which commands may skip the hold. Unlock and the driver-door unlatch are never on this list:
 * an accidental tap must not leave the car open. Anything unknown stays on hold.
 */
object ConfirmationPolicy {
    val ELIGIBLE: Set<QuickAction> = setOf(
        QuickAction.FRUNK,
        QuickAction.TRUNK,
        QuickAction.LOCK,
        QuickAction.LIGHTS,
        QuickAction.HORN,
        QuickAction.CHARGE_PORT,
        QuickAction.CLIMATE,
        QuickAction.SENTRY,
    )

    private val eligibleCodes: Set<String> = ELIGIBLE.map { TileCommands.codeOf(it) }.toSet()

    fun allowsSingleTap(action: QuickAction): Boolean = action in ELIGIBLE

    fun allowsSingleTapName(code: String): Boolean = code in eligibleCodes

    /**
     * The mode that actually runs. Unlock and the driver door stay on hold even when the lock
     * toggle is set to single tap, and even when stored settings were tampered with.
     */
    fun effective(action: QuickAction, resolved: VehicleCommand, settings: ConfirmationSettings): ConfirmationMode {
        if (opensTheCar(resolved)) return ConfirmationMode.HOLD
        if (!allowsSingleTap(action)) return ConfirmationMode.HOLD
        return settings.mode(action)
    }

    fun opensTheCar(command: VehicleCommand): Boolean =
        command == VehicleCommand.Unlock || command == VehicleCommand.UnlatchDriverDoor
}

/**
 * Per-command Hold / Single tap choices. Missing, empty or unknown values are Hold, so an
 * upgrade from an install that never stored this setting keeps today's behaviour.
 */
data class ConfirmationSettings(private val modes: Map<QuickAction, ConfirmationMode> = emptyMap()) {
    fun mode(action: QuickAction): ConfirmationMode {
        if (!ConfirmationPolicy.allowsSingleTap(action)) return ConfirmationMode.HOLD
        return modes[action] ?: ConfirmationMode.HOLD
    }

    fun with(action: QuickAction, mode: ConfirmationMode): ConfirmationSettings {
        if (!ConfirmationPolicy.allowsSingleTap(action) || mode == ConfirmationMode.HOLD) {
            return ConfirmationSettings(modes - action)
        }
        return ConfirmationSettings(modes + (action to ConfirmationMode.SINGLE_TAP))
    }

    fun encode(): String =
        ConfirmationPolicy.ELIGIBLE.mapNotNull { action ->
            if (mode(action) == ConfirmationMode.SINGLE_TAP) "${TileCommands.codeOf(action)}=tap" else null
        }.joinToString(",")

    companion object {
        val DEFAULT = ConfirmationSettings()

        fun migrate(raw: String?): ConfirmationSettings {
            if (raw.isNullOrBlank()) return DEFAULT
            var settings = DEFAULT
            raw.split(',').forEach { token ->
                val parts = token.split('=', limit = 2)
                if (parts.size != 2) return@forEach
                val code = parts[0].trim()
                val value = parts[1].trim()
                if (value != "tap") return@forEach
                if (!ConfirmationPolicy.allowsSingleTapName(code)) return@forEach
                val action = QuickAction.entries.firstOrNull { TileCommands.codeOf(it) == code } ?: return@forEach
                settings = settings.with(action, ConfirmationMode.SINGLE_TAP)
            }
            return settings
        }
    }
}

/** The user's confirmation choices. Nothing is written until a command actually changes. */
interface ConfirmationModeStore {
    fun load(): ConfirmationSettings
    fun save(settings: ConfirmationSettings)
}

class ConfirmationModeSelection(private val store: ConfirmationModeStore) {
    fun current(): ConfirmationSettings = store.load()

    fun set(action: QuickAction, mode: ConfirmationMode): ConfirmationSettings {
        val next = current().with(action, mode)
        if (next != current()) store.save(next)
        return next
    }

    fun cycle(action: QuickAction): ConfirmationSettings {
        val next = if (current().mode(action) == ConfirmationMode.HOLD) ConfirmationMode.SINGLE_TAP else ConfirmationMode.HOLD
        return set(action, next)
    }
}

/**
 * Confirmation routing for every entry point. Voice keeps the existing hold for unlock, frunk
 * and trunk. Deep links and shortcuts follow the per-command setting, except unlock.
 */
object ConfirmationRouting {
    fun forQuickAction(
        surface: CommandSurface,
        action: QuickAction,
        resolved: VehicleCommand,
        settings: ConfirmationSettings,
    ): ConfirmationMode = when (surface) {
        CommandSurface.NEARBY_ARM, CommandSurface.VOICE -> ConfirmationMode.HOLD
        CommandSurface.TILE, CommandSurface.HOME, CommandSurface.COMPLICATION,
        CommandSurface.DEEP_LINK, CommandSurface.SHORTCUT,
        -> ConfirmationPolicy.effective(action, resolved, settings)
    }

    fun forSpoken(command: SpokenCommand, @Suppress("UNUSED_PARAMETER") settings: ConfirmationSettings): ConfirmationMode {
        // Speech keeps today's rule: unlock, frunk and trunk hold; the rest run after recognition.
        return if (command.requiresConfirmation) ConfirmationMode.HOLD else ConfirmationMode.SINGLE_TAP
    }

    fun forDeepLink(command: SpokenCommand, settings: ConfirmationSettings): ConfirmationMode {
        if (command == SpokenCommand.UNLOCK) return ConfirmationMode.HOLD
        // Lock, climate, port, flash and horn already ran after a deep link. Keep that.
        if (!command.requiresConfirmation) return ConfirmationMode.SINGLE_TAP
        val action = quickActionOf(command) ?: return ConfirmationMode.HOLD
        return ConfirmationPolicy.effective(action, command.vehicleCommand, settings)
    }

    fun quickActionOf(command: SpokenCommand): QuickAction? = when (command) {
        SpokenCommand.LOCK, SpokenCommand.UNLOCK -> QuickAction.LOCK
        SpokenCommand.OPEN_FRUNK -> QuickAction.FRUNK
        SpokenCommand.OPEN_TRUNK -> QuickAction.TRUNK
        SpokenCommand.CLIMATE_ON, SpokenCommand.CLIMATE_OFF,
        SpokenCommand.DEFROST_ON, SpokenCommand.DEFROST_OFF,
        -> QuickAction.CLIMATE
        SpokenCommand.CHARGE_PORT_OPEN, SpokenCommand.CHARGE_PORT_CLOSE -> QuickAction.CHARGE_PORT
        SpokenCommand.FLASH -> QuickAction.LIGHTS
        SpokenCommand.HONK -> QuickAction.HORN
    }
}
