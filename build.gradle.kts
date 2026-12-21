plugins {
    // Los plugins se cargan una sola vez aquí y los módulos los aplican
    // con `apply false` ya resueltos (mismo patrón que Clikyamor).
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kotlinAndroid) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.jetbrainsCompose) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlinx.serialization) apply false
}
