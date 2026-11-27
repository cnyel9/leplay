// The backdrop library of AndroidLiquidGlass by Kyant0 (Apache-2.0, see LICENSE),
// vendored as a module exactly as LeDocs carries it (itself adapted from ClearPDF).
// Only hand-port upstream fixes into it.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.kyant.backdrop"
    compileSdk = 37

    defaultConfig {
        // Upstream module declares 29; LePlay ships minSdk 24, and every effect in
        // the library is already gated per API level (blur 31+, lens/shaders 33+),
        // so the module follows the app floor.
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll("-Xcontext-parameters")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.19.0")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    // Pinned to 1.0.0, the version this module was written against (and the one
    // LeDocs uses): RoundedRectangularShape.cornerRadii() exists only there;
    // shapes 1.2.x replaced it with corners() and the module would not compile.
    implementation("io.github.kyant0:shapes:1.0.0")
}
