package dev.homedroid

/** Explicit owner-authored context, never model-generated instructions or stored credentials. */
object AgentMemoryCore {
    const val MAX_CHARS = 4000
    fun validate(value: Any?): String {
        require(value is String && value.length <= MAX_CHARS && '\u0000' !in value) { "Invalid memory" }
        return value.trim()
    }
    fun requireLocal(useMemory: Boolean, local: Boolean) {
        require(!useMemory || local) { "Memory requires a local model" }
    }
}
