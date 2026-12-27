package no1.payamax.access

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequiredPermissionsTest {
    @Test
    fun `when PaX must be the default SMS app, then it asks for that, contacts and phone only`() {
        // Arrange
        val required = RequiredPermissions(mustBeDefaultSmsApp = true)

        // Act
        val all = required.all

        // Assert
        assertEquals(listOf(AppPermission.DefaultSmsApp, AppPermission.Contacts, AppPermission.Phone), all)
        assertTrue(required.canChangePayamaks)
    }

    @Test
    fun `when PaX can't be the default SMS app, then it asks for the payamak permissions instead`() {
        // Arrange
        val required = RequiredPermissions(mustBeDefaultSmsApp = false)

        // Act
        val all = required.all

        // Assert
        assertEquals(listOf(AppPermission.Payamaks, AppPermission.Contacts, AppPermission.Phone), all)
        assertFalse(required.canChangePayamaks)
    }

    @Test
    fun `the payamak permissions are to read, receive and send`() {
        // Act
        val permissions = AppPermission.Payamaks.manifestPermissions.toSet()

        // Assert
        assertEquals(
            setOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS, Manifest.permission.SEND_SMS),
            permissions
        )
    }
}
