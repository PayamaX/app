package no1.payamax.utils

import android.content.Context
import android.content.Intent
import no1.payamax.BuildConfig

/** Opens the Lab, whose code is only in the debug build (`src/debug`); null in every other build. */
fun labIntent(context: Context): Intent? =
    if (BuildConfig.DEBUG) Intent().setClassName(context, "no1.payamax.lab.LabActivity") else null
