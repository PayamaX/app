package no1.payamax

import no1.payamax.access.ExpertRequiredPermissions
import no1.payamax.access.RequiredPermissions
import org.koin.dsl.module

private val expertModule = module {
    single<RequiredPermissions> { ExpertRequiredPermissions() }
}

class ExpertPaxApp : PaxApp() {
    /** Koin keeps the last definition of a type, so expert's come after the shared ones. */
    override val modules = super.modules + expertModule
}
