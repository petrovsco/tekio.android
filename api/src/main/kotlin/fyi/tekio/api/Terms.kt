package fyi.tekio.api

import kotlinx.serialization.Serializable

/** The Terms of Service, in tekio.web's words: scripts/terms.sh takes them from
 *  there, so nothing is written twice. */
@Serializable
data class Terms(val from: String, val draft: Boolean, val updated: String, val sections: List<Part>) {
    @Serializable data class Part(val heading: String, val paragraphs: List<String>)

    companion object {
        fun load(): Terms {
            val text = Terms::class.java.getResourceAsStream("/fyi/tekio/terms.json")!!.bufferedReader().use { it.readText() }
            return Wire.json.decodeFromString(serializer(), text)
        }
    }
}
