import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
}

group = "org.wif-format"
version = "0.1.0-SNAPSHOT"

kotlin {
    explicitApi()
    compilerOptions { optIn.add("org.wifformat.json.InternalWifApi") }

    jvm {
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    android {
        namespace = "org.wifformat.wifyarn"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    iosArm64()
    iosSimulatorArm64()
    macosArm64()
    macosX64()

    js { browser(); nodejs() }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            implementation(project(":wif-json"))
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}
