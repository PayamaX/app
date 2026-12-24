package no1.payamax.services

/** Where [DeliveryTracker] keeps what it knows, so reports arriving after the app was closed still count. */
interface DeliveryStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
    fun keys(): Set<String>
}