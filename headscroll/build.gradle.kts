plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

tasks.register("coreTest") {
    description = "Lance les tests unitaires du module core (CommandDetector, calibration, etc.)."
    dependsOn(gradle.includedBuild("core").task(":test"))
}
