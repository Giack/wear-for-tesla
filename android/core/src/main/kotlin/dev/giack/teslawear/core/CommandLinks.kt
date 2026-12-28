package dev.giack.teslawear.core

/**
 * Documented deep links for shortcuts, Bixby Routines and Tasker.
 * High-impact targets still go through [SpokenCommand.requiresConfirmation].
 */
sealed interface LinkTarget {
    data object Voice : LinkTarget
    data class Command(val command: SpokenCommand) : LinkTarget
}

object CommandLinks {
    const val SCHEME = "wearfortesla"
    const val VOICE_URI = "wearfortesla://voice"
    const val ACTION_VOICE = "dev.giack.teslawear.action.VOICE"
    const val ACTION_COMMAND = "dev.giack.teslawear.action.COMMAND"
    const val EXTRA_COMMAND = "command"

    fun uriFor(command: SpokenCommand): String = "wearfortesla://command/${command.linkId}"

    fun parse(raw: String): LinkTarget? {
        val uri = raw.trim()
        if (uri.isEmpty()) return null
        val withoutQuery = uri.substringBefore('?').substringBefore('#')
        val match = URI.matchEntire(withoutQuery) ?: return null
        val host = match.groupValues[1].lowercase()
        val path = match.groupValues[2].trim('/').lowercase()
        return when (host) {
            "voice" -> if (path.isEmpty()) LinkTarget.Voice else null
            "command" -> SpokenCommand.fromLinkId(path)?.let { LinkTarget.Command(it) }
            else -> null
        }
    }

    private val URI = "^wearfortesla://([^/]+)(?:/(.*))?$".toRegex(RegexOption.IGNORE_CASE)
}
