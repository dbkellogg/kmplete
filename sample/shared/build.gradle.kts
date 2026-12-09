plugins {
    id("kmplete.sample-shared")
}

kotlin {
    android {
        namespace = "io.github.dbkellogg.kmplete.sample.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "SampleShared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.kmpleteStorage)
            implementation(projects.kmpleteBiometrics)
            implementation(projects.kmpletePermissions)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
        }
    }
}
