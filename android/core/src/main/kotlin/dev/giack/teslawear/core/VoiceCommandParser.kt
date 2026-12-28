package dev.giack.teslawear.core

import dev.giack.teslawear.protocol.VehicleCommand
import java.text.Normalizer

/**
 * Explicit spoken commands. Unlike [QuickAction], these never toggle: "unlock" always unlocks.
 * High-impact actions need an on-screen hold before they are sent.
 */
enum class SpokenCommand {
    LOCK, UNLOCK, OPEN_FRUNK, OPEN_TRUNK,
    CLIMATE_ON, CLIMATE_OFF, DEFROST_ON, DEFROST_OFF,
    CHARGE_PORT_OPEN, CHARGE_PORT_CLOSE, FLASH, HONK;

    val vehicleCommand: VehicleCommand
        get() = when (this) {
            LOCK -> VehicleCommand.Lock
            UNLOCK -> VehicleCommand.Unlock
            OPEN_FRUNK -> VehicleCommand.OpenFrunk
            OPEN_TRUNK -> VehicleCommand.OpenTrunk
            CLIMATE_ON -> VehicleCommand.ClimateOn
            CLIMATE_OFF -> VehicleCommand.ClimateOff
            DEFROST_ON -> VehicleCommand.MaxDefrost(true)
            DEFROST_OFF -> VehicleCommand.MaxDefrost(false)
            CHARGE_PORT_OPEN -> VehicleCommand.ChargePortOpen
            CHARGE_PORT_CLOSE -> VehicleCommand.ChargePortClose
            FLASH -> VehicleCommand.FlashLights
            HONK -> VehicleCommand.Honk
        }

    val requiresConfirmation: Boolean
        get() = this == UNLOCK || this == OPEN_FRUNK || this == OPEN_TRUNK

    /** Path segment of `wearfortesla://command/<id>`. */
    val linkId: String
        get() = when (this) {
            LOCK -> "lock"
            UNLOCK -> "unlock"
            OPEN_FRUNK -> "frunk"
            OPEN_TRUNK -> "trunk"
            CLIMATE_ON -> "climate-on"
            CLIMATE_OFF -> "climate-off"
            DEFROST_ON -> "defrost"
            DEFROST_OFF -> "defrost-off"
            CHARGE_PORT_OPEN -> "charge-port-open"
            CHARGE_PORT_CLOSE -> "charge-port-close"
            FLASH -> "flash"
            HONK -> "honk"
        }

    companion object {
        fun fromLinkId(id: String): SpokenCommand? = entries.firstOrNull { it.linkId == id }
    }
}

/**
 * Deterministic on-device parser for English and Italian vehicle phrases.
 * Case, accents, punctuation and polite fillers are ignored. A bare verb, or two commands
 * in one utterance, is rejected so a misheard scrap cannot pick an action.
 */
object VoiceCommandParser {
    fun parse(raw: String): SpokenCommand? {
        val tokens = tokens(raw)
        if (tokens.isEmpty()) return null
        val hits = SpokenCommand.entries.mapNotNull { command ->
            val length = PHRASES.getValue(command).maxOfOrNull { phrase ->
                if (containsPhrase(tokens, phrase)) phrase.size else 0
            } ?: 0
            if (length > 0) command to length else null
        }
        if (hits.isEmpty()) return null
        val best = hits.maxOf { it.second }
        val winners = hits.filter { it.second == best }.map { it.first }
        return winners.singleOrNull()
    }

    internal fun tokens(raw: String): List<String> {
        val folded = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
            .replace(COMBINING, "")
            .replace(NON_WORD, " ")
            .trim()
            .replace(SPACES, " ")
        if (folded.isEmpty()) return emptyList()
        return folded.split(' ').filter { it.isNotEmpty() && it !in FILLERS }
    }

    private fun containsPhrase(tokens: List<String>, phrase: List<String>): Boolean {
        if (phrase.isEmpty() || phrase.size > tokens.size) return false
        outer@ for (i in 0..tokens.size - phrase.size) {
            for (j in phrase.indices) {
                if (tokens[i + j] != phrase[j]) continue@outer
            }
            return true
        }
        return false
    }

    private fun p(vararg words: String) = words.filter { it !in FILLERS }

    private val COMBINING = "\\p{M}+".toRegex()
    private val NON_WORD = "[^a-z0-9]+".toRegex()
    private val SPACES = "\\s+".toRegex()

    /** Polite extras only. Nouns such as "auto" stay, because "apri auto" is unlock. */
    private val FILLERS = setOf(
        "please", "pls", "kindly", "hey", "ok", "okay", "now", "just",
        "can", "could", "would", "you", "will",
        "per", "favore", "puoi", "potresti", "grazie", "subito", "adesso",
        "the", "a", "an", "my",
        "il", "lo", "la", "i", "gli", "le", "un", "una", "uno", "l",
        "di", "del", "della", "dei", "delle",
    )

    private val PHRASES: Map<SpokenCommand, List<List<String>>> = mapOf(
        SpokenCommand.LOCK to listOf(
            p("lock"), p("lock", "car"), p("lock", "the", "car"),
            p("blocca"), p("blocca", "auto"), p("blocca", "macchina"),
            p("chiudi", "auto"), p("chiudi", "macchina"), p("chiudi", "la", "macchina"),
        ),
        SpokenCommand.UNLOCK to listOf(
            p("unlock"), p("unlock", "car"), p("unlock", "the", "car"),
            p("sblocca"), p("sblocca", "auto"), p("sblocca", "macchina"),
            p("apri", "auto"), p("apri", "macchina"), p("apri", "la", "macchina"),
        ),
        SpokenCommand.OPEN_FRUNK to listOf(
            p("frunk"), p("open", "frunk"), p("open", "the", "frunk"), p("front", "trunk"),
            p("apri", "frunk"), p("cofano", "anteriore"), p("apri", "cofano", "anteriore"),
            p("apri", "cofano"),
        ),
        SpokenCommand.OPEN_TRUNK to listOf(
            p("trunk"), p("boot"), p("open", "trunk"), p("open", "the", "trunk"),
            p("baule"), p("bagagliaio"), p("apri", "baule"), p("apri", "bagagliaio"),
            p("apri", "il", "baule"), p("apri", "il", "bagagliaio"),
        ),
        SpokenCommand.CLIMATE_ON to listOf(
            p("start", "climate"), p("climate", "on"), p("turn", "on", "climate"),
            p("turn", "climate", "on"), p("start", "hvac"),
            p("accendi", "clima"), p("avvia", "clima"), p("clima", "on"),
            p("accendere", "clima"), p("accendi", "il", "clima"),
        ),
        SpokenCommand.CLIMATE_OFF to listOf(
            p("stop", "climate"), p("climate", "off"), p("turn", "off", "climate"),
            p("turn", "climate", "off"),
            p("spegni", "clima"), p("clima", "off"), p("spegni", "il", "clima"),
        ),
        SpokenCommand.DEFROST_ON to listOf(
            p("defrost"), p("max", "defrost"), p("start", "defrost"),
            p("sbrina"), p("sbrinatore"), p("sbrinamento"), p("attiva", "sbrinamento"),
            p("sbrina", "auto"),
        ),
        SpokenCommand.DEFROST_OFF to listOf(
            p("stop", "defrost"), p("defrost", "off"),
            p("spegni", "sbrina"), p("spegni", "sbrinatore"), p("disattiva", "sbrinamento"),
        ),
        SpokenCommand.CHARGE_PORT_OPEN to listOf(
            p("open", "charge", "port"), p("open", "charging", "port"), p("open", "the", "charge", "port"),
            p("apri", "sportello", "ricarica"), p("apri", "porta", "ricarica"),
            p("apri", "sportello", "di", "ricarica"), p("apri", "porta", "di", "ricarica"),
            p("sportello", "ricarica"), p("porta", "di", "ricarica"),
        ),
        SpokenCommand.CHARGE_PORT_CLOSE to listOf(
            p("close", "charge", "port"), p("close", "charging", "port"), p("close", "the", "charge", "port"),
            p("chiudi", "sportello", "ricarica"), p("chiudi", "porta", "ricarica"),
            p("chiudi", "sportello", "di", "ricarica"), p("chiudi", "porta", "di", "ricarica"),
        ),
        SpokenCommand.FLASH to listOf(
            p("flash"), p("flash", "lights"), p("flash", "the", "lights"),
            p("lampeggia"), p("lampeggia", "luci"), p("fai", "lampeggiare"),
        ),
        SpokenCommand.HONK to listOf(
            p("honk"), p("horn"), p("honk", "horn"), p("honk", "the", "horn"),
            p("clacson"), p("suona"), p("suona", "clacson"), p("suona", "il", "clacson"),
        ),
    )
}
