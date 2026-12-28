package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.VehicleCommand

/** What the voice / deep-link screen is showing. Opening it never talks to the car. */
sealed interface VoiceUi {
    data object Idle : VoiceUi
    data object Listening : VoiceUi
    data object Unrecognized : VoiceUi
    data class NeedsConfirm(val command: SpokenCommand) : VoiceUi
    data class Done(val command: SpokenCommand) : VoiceUi
    data object Cancelled : VoiceUi
}

/**
 * Voice and deep-link dispatch. [open] and unrecognized speech never call [execute] or [refresh],
 * so they cannot wake the car. High-impact commands wait for [confirm].
 */
class VoiceSession(
    private val execute: suspend (VehicleCommand) -> Unit,
    @Suppress("unused") private val refresh: suspend () -> Unit = {},
) {
    var ui: VoiceUi = VoiceUi.Idle
        private set

    fun open() {
        ui = VoiceUi.Listening
    }

    suspend fun onSpeech(text: String) {
        dispatch(VoiceCommandParser.parse(text))
    }

    suspend fun openLink(uri: String) {
        when (val target = CommandLinks.parse(uri)) {
            LinkTarget.Voice -> open()
            is LinkTarget.Command -> dispatch(target.command)
            null -> ui = VoiceUi.Unrecognized
        }
    }

    suspend fun confirm() {
        val pending = ui as? VoiceUi.NeedsConfirm ?: return
        execute(pending.command.vehicleCommand)
        ui = VoiceUi.Done(pending.command)
    }

    fun cancelConfirm() {
        if (ui is VoiceUi.NeedsConfirm) ui = VoiceUi.Cancelled
    }

    private suspend fun dispatch(command: SpokenCommand?) {
        if (command == null) {
            ui = VoiceUi.Unrecognized
            return
        }
        if (command.requiresConfirmation) {
            ui = VoiceUi.NeedsConfirm(command)
            return
        }
        execute(command.vehicleCommand)
        ui = VoiceUi.Done(command)
    }
}
