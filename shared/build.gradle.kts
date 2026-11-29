plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
}

compose.desktop {
    toolchain = "21"
}
