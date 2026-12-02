plugins {
    alias(libs.plugins.android.application) apply false
    // AGP 9 kompiluje Kotlina sam (wbudowany Kotlin); ten wpis tylko ustala wersję KGP = wersja
    // kompilatora Compose. Nie stosować tej wtyczki w module app.
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
