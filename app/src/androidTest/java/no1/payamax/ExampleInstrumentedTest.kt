package no1.payamax

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test, which will execute on an Android device.
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
@RunWith(AndroidJUnit4::class)
class ExampleInstrumentedTest {
    @Test
    fun whenTheAppRuns_thenItsPackageIsTheBuildTypesOne() {
        // Arrange
        val instrumentation = InstrumentationRegistry.getInstrumentation()

        // Act
        val appContext = instrumentation.targetContext

        // Assert
        // Differs by build type: debug builds end in ".debug".
        assertEquals(BuildConfig.APPLICATION_ID, appContext.packageName)
    }
}