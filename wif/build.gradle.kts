import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
}

group = "org.wif-format"
version = "0.1.0-SNAPSHOT"

kotlin {
    explicitApi()

    jvm {
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    android {
        namespace = "org.wifformat"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    // `./gradlew :wif:assembleWIFXCFramework` builds a framework Swift apps can link.
    val xcf = XCFramework("WIF")
    listOf(iosArm64(), iosSimulatorArm64(), macosArm64(), macosX64()).forEach {
        it.binaries.framework {
            baseName = "WIF"
            xcf.add(this)
        }
    }

    js { browser(); nodejs() }

    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
    }
}

// The corpus tests always read the samples in src/jvmTest/resources/samples. To also run them over a
// larger folder of drafts: ./gradlew :wif:jvmTest -Pwif.corpus=/path/to/drafts
//
// WifMalformedTest compares each file in src/jvmTest/resources/malformed with its expected results.
// After a deliberate change, regenerate them with: ./gradlew :wif:jvmTest -Pwif.updateExpected
tasks.named<Test>("jvmTest") {
    providers.gradleProperty("wif.corpus").orNull?.let {
        systemProperty("wif.corpus", rootProject.file(it).absolutePath)
    }
    val malformed = file("src/jvmTest/resources/malformed")
    systemProperty("wif.malformed", malformed.absolutePath)
    inputs.dir(malformed)
    if (providers.gradleProperty("wif.updateExpected").isPresent) {
        systemProperty("wif.updateExpected", "true")
        outputs.upToDateWhen { false }
    }
}
