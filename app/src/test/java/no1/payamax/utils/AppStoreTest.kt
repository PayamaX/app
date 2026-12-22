package no1.payamax.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppStoreTest {

    @Test
    fun `when PaX was installed by Google Play, then the store is Google Play`() {
        // Arrange
        val installer = "com.android.vending"

        // Act
        val store = AppStore.fromInstaller(installer)

        // Assert
        assertEquals(AppStore.GooglePlay, store)
    }

    @Test
    fun `when PaX was installed by Bazaar, then the store is Bazaar`() {
        // Arrange
        val installer = "com.farsitel.bazaar"

        // Act
        val store = AppStore.fromInstaller(installer)

        // Assert
        assertEquals(AppStore.CafeBazaar, store)
    }

    @Test
    fun `when PaX was installed by adb or another app, then no store is known`() {
        // Arrange
        val installers = listOf(null, "com.google.android.packageinstaller", "com.sec.android.app.samsungapps")

        // Act
        val stores = installers.map { AppStore.fromInstaller(it) }

        // Assert
        stores.forEach { assertNull(it) }
    }

    @Test
    fun `when rating from Bazaar, then Bazaar's comment form opens first and its web page is the fallback`() {
        // Arrange
        val store = AppStore.CafeBazaar

        // Act
        val targets = rateTargets(store)

        // Assert
        assertEquals(
            listOf(
                LinkTarget("android.intent.action.EDIT", "bazaar://details?id=no1.payamax", "com.farsitel.bazaar"),
                LinkTarget("android.intent.action.VIEW", "https://cafebazaar.ir/app/no1.payamax"),
            ),
            targets
        )
    }

    @Test
    fun `when rating from Google Play, then the Play app opens first and its web page is the fallback`() {
        // Arrange
        val store = AppStore.GooglePlay

        // Act
        val targets = rateTargets(store)

        // Assert
        assertEquals(
            listOf(
                LinkTarget("android.intent.action.VIEW", "market://details?id=no1.payamax", "com.android.vending"),
                LinkTarget("android.intent.action.VIEW", "https://play.google.com/store/apps/details?id=no1.payamax"),
            ),
            targets
        )
    }

    @Test
    fun `when no store is known, then rating opens the website's download section`() {
        // Arrange
        val store: AppStore? = null

        // Act
        val targets = rateTargets(store)

        // Assert
        assertEquals(listOf(LinkTarget("android.intent.action.VIEW", "https://www.pax.no1.ir/#download")), targets)
    }

    @Test
    fun `when this is a debug build, then the store links still use the published app id`() {
        // Arrange
        val store = AppStore.GooglePlay

        // Act
        val uri = rateTargets(store).first().uri

        // Assert
        assertEquals("market://details?id=no1.payamax", uri)
    }
}
