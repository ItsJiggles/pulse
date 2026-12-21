plugins {
    id("com.android.application")
}

android {
    namespace = "cfd.teddynunyah.pulse.xposed"
    compileSdk = 35

    defaultConfig {
        applicationId = "cfd.teddynunyah.pulse.xposed"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
    }

    sourceSets {
        getByName("main") {
            java.srcDirs("src/main/java", "../overlay/src")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
}
