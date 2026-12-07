plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

tasks.register("assemblePreview") {
    group = "build"
    description = "Compile all core modules and assemble mockDebug preview APK"
    dependsOn(
        ":core:model:compileKotlin",
        ":core:common:compileKotlin",
        ":core:campus:compileKotlin",
        ":core:importer:compileKotlin",
        ":core:designsystem:compileDebugKotlin",
        ":app:assembleMockDebug",
    )
}
