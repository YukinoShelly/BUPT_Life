plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

tasks.register("qa") {
    group = "verification"
    description = "Run unit tests and assemble mockDebug preview APK"
    dependsOn(
        ":core:model:test",
        ":core:common:test",
        ":core:campus:test",
        ":core:importer:test",
        ":core:designsystem:testDebugUnitTest",
        ":app:testMockDebugUnitTest",
        ":app:assembleMockDebug",
    )
}
