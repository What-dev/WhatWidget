plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.whatdev.whatwidget"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.whatdev.whatwidget"
        // ColorOS 16/17 lock screen widget pipeline requires Android 16+.
        minSdk = 36
        targetSdk = 37
        versionCode = 12
        versionName = "1.6.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles("proguard-rules.pro")
            signingConfig = signingConfigs["debug"]
        }
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        resources {
            merges += "META-INF/xposed/*"
            excludes += "**"
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
    }
}

dependencies {
    compileOnly(libs.libxposed.api)
    implementation(libs.libxposed.service)
    implementation(libs.coui.ui)
    implementation(libs.coui.blur)
    implementation(libs.activity.compose)
    implementation(libs.androidx.core)
}
