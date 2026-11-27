plugins {
    id("com.android.application") version "8.7.3"
    id("org.jetbrains.kotlin.android") version "2.0.21"
}

android {
    namespace = "org.librebuds"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.librebuds"
        minSdk = 29
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        create("simulation") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".simulation"
            matchingFallbacks += "debug"
        }
    }

    sourceSets {
        for (variant in listOf("debug", "release")) {
            getByName(variant) {
                java.srcDir("src/physical/java")
                manifest.srcFile("src/physical/AndroidManifest.xml")
            }
        }
    }

    testOptions.unitTests.isIncludeAndroidResources = true

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    add("testSimulationImplementation", "org.robolectric:robolectric:4.15.1")
}
