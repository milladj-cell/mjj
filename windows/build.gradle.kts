plugins {
    alias(libs.plugins.jvm)
    alias(libs.plugins.compose)
}

kotlin {
    jvmToolchain(21)
}

repositories {
    mavenCentral()
    google()
    maven("https://maven.pkg.jetbrains.space/kotlin/p/wasm/experimental")
}

dependencies {
    // Shared with Android/Linux
    implementation(project(":shared"))

    // Compose for Desktop
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutines.swing)

// Download Xray during build
tasks.register("downloadXray") { 
    doLast {
        val xrayUrl = "https://github.com/XTLS/Xray-core-1/releases/download/v1.8.8/Xray-windows-64.zip"
        val targetFile = file("build/xray-windows-64.zip")
        if (!targetFile.exists()) {
            download(xrayUrl, targetFile)
        }
    }
}

    // Xray core (Windows)
    implementation("com.palazik.xray:xray-windows-amd64:26.10.31")
}
