package fyi.tekio.api

import fyi.tekio.client.infrastructure.Serializer
import kotlinx.serialization.json.Json

/** The JSON the app and the API speak. A field left empty is left out: the
 *  API takes "no temperature" as an absent field and refuses a null one. */
object Wire {
    init {
        Serializer.kotlinxSerializationJsonConfiguration = { encodeDefaults = false }
    }

    val json: Json get() = Serializer.kotlinxSerializationJson
}
