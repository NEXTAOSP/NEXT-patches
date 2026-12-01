plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "org.auroraos.aurorakit"
    compileSdk = 36

    defaultConfig {
        minSdk = 34
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.compose.material.icons)
    api(libs.activity.compose)
    api(libs.lifecycle.runtime.compose)

    // Haze 只允许出现在 AuroraKit；应用侧统一走 auroraGlass()/FloatingBottomBar() 包装层
    api(libs.haze)
    api(libs.haze.materials)
}
