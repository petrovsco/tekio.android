package fyi.tekio.api

import fyi.tekio.client.models.HomeView
import fyi.tekio.client.models.SyncRun

/** Everything the app draws or asks for once somebody is signed in. [Tekio]
 *  answers it from the API; a test build's sample data answers it from files. */
interface Reads {
    /** The address signed in with, or null when nobody knows it. */
    val email: String?

    /** Everything Home prints, for the person's own day and last night. */
    fun home(date: String = Days.today(), lastNight: String = Days.lastNight()): HomeView

    /** The newest Garmin sync that brought data in, or null with none ever. */
    fun lastSync(): SyncRun?

    /** Asks Garmin again. The daily limit comes back as a [Refused]. */
    fun askSync(): SyncRun

    /** One sync, to follow it to its end. */
    fun syncRun(id: Int): SyncRun
}
