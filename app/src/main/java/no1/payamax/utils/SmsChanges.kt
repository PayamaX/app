package no1.payamax.utils

import android.content.ContentResolver
import android.database.ContentObserver
import android.util.Log
import androidx.core.net.toUri
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach

/** One message causes several notifications; waiting this long handles them together. */
private const val SETTLE_MILLIS = 250L

/**
 * Emits once when collection starts and then whenever messages were received, sent, changed or
 * deleted, by this app or any other. Changes during the handling of one lead to a single next one.
 */
fun ContentResolver.smsChanges(): Flow<Unit> = callbackFlow {
    val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) {
            trySend(Unit)
        }
    }
    try {
        registerContentObserver("content://sms".toUri(), true, observer)
    } catch (e: SecurityException) {
        Log.w("SmsChanges", "Cannot watch messages without permission", e)
    }
    trySend(Unit)
    awaitClose { unregisterContentObserver(observer) }
}.conflate().onEach { delay(SETTLE_MILLIS) }
