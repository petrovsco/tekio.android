package fyi.tekio.app

import android.app.Application
import fyi.tekio.api.Reads
import fyi.tekio.client.infrastructure.Serializer
import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.SyncRun
import kotlinx.serialization.KSerializer
import java.time.Instant

/** A test build's way to look around with no account: the views in fixtures/,
 *  which the API's own code wrote from invented rows. Nothing is sent. */
fun sampleReads(app: Application): Reads? = Sample { app.assets.open(it).bufferedReader().use { f -> f.readText() } }

class Sample(private val home: String = "home-plan", private val file: (String) -> String) : Reads {
    override val email = "sample data, nobody's"
    private val run = SyncRun(1, SyncRun.Status.OK, Instant.now().toString(), Instant.now().toString())

    private fun <T> view(name: String, of: KSerializer<T>): T =
        Serializer.kotlinxSerializationJson.decodeFromString(of, file("views/$name.json"))

    override fun home(date: String, lastNight: String): HomeView = view(home, HomeView.serializer())
    override fun lastSync(): SyncRun = run
    override fun askSync(): SyncRun = run
    override fun syncRun(id: Int): SyncRun = run
}
