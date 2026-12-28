package dev.giack.teslawear.core

/**
 * One slot on the Tile: a vehicle command, or the optional voice shortcut.
 * Voice is not a [QuickAction]: it opens speech recognition and never sends a car command itself.
 */
sealed interface TileSlot {
    val code: String

    data class Action(val action: QuickAction) : TileSlot {
        override val code: String get() = TileCommands.codeOf(action)
    }

    data object Voice : TileSlot {
        override val code: String get() = TileCommands.VOICE
    }
}

/**
 * The commands on the Tile, in left-to-right order. At most [MAX].
 * A missing value is not the same as an empty one: missing means the user has never chosen,
 * and the Tile keeps [DEFAULT].
 */
interface TileCommandStore {
    fun load(): List<TileSlot>?
    fun save(slots: List<TileSlot>)
}

object TileCommands {
    const val MAX = 4
    const val VOICE = "voice"

    /** Lock, climate, frunk, charge port: the Tile as it shipped before a choice existed. */
    val DEFAULT: List<TileSlot> = listOf(
        QuickAction.LOCK, QuickAction.CLIMATE, QuickAction.FRUNK, QuickAction.CHARGE_PORT,
    ).map { TileSlot.Action(it) }

    // Stable ids, not enum names: R8 may rename the enum, and a saved choice has to survive that.
    private val code = mapOf(
        QuickAction.LOCK to "lock",
        QuickAction.CLIMATE to "climate",
        QuickAction.FRUNK to "frunk",
        QuickAction.CHARGE_PORT to "charge_port",
        QuickAction.TRUNK to "trunk",
        QuickAction.WINDOWS to "windows",
        QuickAction.LIGHTS to "lights",
        QuickAction.HORN to "horn",
        QuickAction.SENTRY to "sentry",
        QuickAction.CHARGING to "charging",
        QuickAction.UNLATCH_DOOR to "door",
    )
    private val byCode = code.entries.associate { (action, id) -> id to action }

    fun codeOf(action: QuickAction): String = code.getValue(action)

    fun resolve(saved: List<TileSlot>?): List<TileSlot> = saved?.let(::sanitize) ?: DEFAULT

    fun sanitize(slots: List<TileSlot>): List<TileSlot> =
        slots.distinct().filter { slot ->
            when (slot) {
                is TileSlot.Action -> slot.action in code
                TileSlot.Voice -> true
            }
        }.take(MAX)

    fun encode(slots: List<TileSlot>): String =
        sanitize(slots).joinToString(",") { it.code }

    /**
     * Null means unset, so the caller keeps [DEFAULT]. An empty string is a saved Tile with no
     * commands. A string with no known id is treated as unset, so a renamed id cannot blank the Tile.
     */
    fun decode(raw: String?): List<TileSlot>? {
        if (raw == null) return null
        if (raw.isEmpty()) return emptyList()
        val known = raw.split(',').mapNotNull { token ->
            when (token) {
                VOICE -> TileSlot.Voice
                else -> byCode[token]?.let { TileSlot.Action(it) }
            }
        }
        if (known.isEmpty()) return null
        return sanitize(known)
    }

    fun toggle(current: List<TileSlot>, slot: TileSlot): List<TileSlot> {
        if (slot is TileSlot.Action && slot.action !in code) return current
        if (slot in current) return current.filterNot { it == slot }
        if (current.size >= MAX) return current
        return current + slot
    }

    fun move(slots: List<TileSlot>, from: Int, to: Int): List<TileSlot> {
        if (from !in slots.indices || to !in slots.indices || from == to) return slots
        val next = slots.toMutableList()
        next.add(to, next.removeAt(from))
        return next
    }
}

/** The user's Tile. Nothing is written until the list actually changes, so a fresh install stays on [TileCommands.DEFAULT]. */
class TileCommandSelection(private val store: TileCommandStore) {
    fun selected(): List<TileSlot> = TileCommands.resolve(store.load())

    fun isUnchangedDefault(): Boolean = store.load() == null

    fun toggle(slot: TileSlot): List<TileSlot> = update(TileCommands.toggle(selected(), slot))

    fun toggle(action: QuickAction): List<TileSlot> = toggle(TileSlot.Action(action))

    fun move(from: Int, to: Int): List<TileSlot> = update(TileCommands.move(selected(), from, to))

    private fun update(next: List<TileSlot>): List<TileSlot> {
        val current = selected()
        if (next == current) return current
        val clean = TileCommands.sanitize(next)
        store.save(clean)
        return clean
    }
}
