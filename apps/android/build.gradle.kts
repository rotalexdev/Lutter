
plugins {
    alias(rootLibs.plugins.android.application)
    alias(libs.plugins.paparazzi)

    alias(rootLibs.plugins.compose)
    alias(rootLibs.plugins.compose.compiler)
}

android {
    namespace = "dev.rotalex.lutter.androidapp"
    compileSdk = rootLibs.versions.androidCompileSdk.get().toInt()

    defaultConfig {
        applicationId = "dev.rotalex.lutter"
        minSdk = rootLibs.versions.androidMinSdk.get().toInt()
        targetSdk = rootLibs.versions.androidTargetSdk.get().toInt()

        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "0.1.0"
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.toVersion(rootLibs.versions.jvmTarget.get())
        targetCompatibility = JavaVersion.toVersion(rootLibs.versions.jvmTarget.get())
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    packaging {
        resources {

            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/io.netty.versions.properties"
            excludes += "META-INF/INDEX.LIST"
        }
    }

    sourceSets.getByName("main") {

        assets.srcDir("../desktop/src/commonMain/resources")
    }
}

dependencies {
    implementation(project(":apps:editor"))

    implementation(project(":tools:mcp"))
    implementation(libs.ktor.server.cio)
    implementation(project(":core:builtins-compose"))
    implementation(project(":core:runtime"))
    implementation(project(":core:serialization"))

    implementation(libs.androidx.activity.compose)
    implementation(compose.ui)
    implementation(compose.foundation)
    implementation(compose.material3)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.test.manifest)

    testImplementation("org.jetbrains.kotlin:kotlin-test:${rootLibs.versions.kotlin.get()}")
}
