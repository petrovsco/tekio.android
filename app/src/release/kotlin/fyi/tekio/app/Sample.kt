package fyi.tekio.app

import android.app.Application
import fyi.tekio.api.Reads

/** The app people install has no sample data. */
fun sampleReads(@Suppress("UNUSED_PARAMETER") app: Application): Reads? = null
