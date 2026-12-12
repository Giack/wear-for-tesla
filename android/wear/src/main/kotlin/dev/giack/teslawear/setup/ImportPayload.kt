package dev.giack.teslawear.setup

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.InputStream

/** Reads the JSON that `setup.sh push-watch` streams to [SecretsImportProvider]. */
object ImportPayload {
    /** The real payload is under 1 KB; anything this big is not from setup.sh. */
    const val MAX_BYTES = 16 * 1024

    /** Values of the provider's status row, read by setup.sh. */
    const val NONE = "none"
    const val PENDING = "pending"
    const val OK = "ok"

    /** The exception's class only: its message could quote part of the payload. */
    fun failed(e: Throwable) = "failed:${e.javaClass.simpleName}"

    fun read(input: InputStream): JsonObject {
        val bytes = input.readNBytes(MAX_BYTES + 1)
        require(bytes.isNotEmpty()) { "empty payload" }
        require(bytes.size <= MAX_BYTES) { "payload over $MAX_BYTES bytes" }
        val element = runCatching { Json.parseToJsonElement(bytes.decodeToString()) }
            .getOrElse { throw IllegalArgumentException("payload is not JSON") }
        return element as? JsonObject ?: throw IllegalArgumentException("payload is not a JSON object")
    }
}
