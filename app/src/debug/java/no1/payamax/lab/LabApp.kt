package no1.payamax.lab

import no1.payamax.PaxApp
import no1.payamax.composables.MenuItemProvider
import org.koin.dsl.module

/** The application of the debug build, which adds the Lab to the app. */
class LabApp : PaxApp() {
    // Koin takes the last definition of a type, so these replace the common ones.
    override val modules get() = super.modules + labModule
}

internal val labModule = module {
    single<MenuItemProvider> { LabMenuItemProvider() }
}
