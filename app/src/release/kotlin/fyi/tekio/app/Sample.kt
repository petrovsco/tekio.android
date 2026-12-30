package fyi.tekio.app

import android.app.Application
import fyi.tekio.api.Person

/** The app people install has no sample data. */
fun samplePerson(@Suppress("UNUSED_PARAMETER") app: Application): Person? = null
