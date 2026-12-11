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
            // The app delegate hands push registrations to KmpletePush, in Swift.
            export(projects.kmpletePush)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.kmpleteStorage)
            implementation(projects.kmpleteBiometrics)
            implementation(projects.kmpletePermissions)
            implementation(projects.kmpleteControls)
            api(projects.kmpletePush)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
        }
    }
}

// Every permission and text both apps need, in one place. The microphone is left
// out on purpose, to show what NotDeclared looks like.
kmplete {
    permissions {
        camera("Kmplete asks for the camera to show how permissions work.")
        location(
            whenInUse = "Kmplete asks for your location to show how permissions work.",
            always = "Kmplete asks for your location in the background to show how permissions work.",
        )
        notifications()
        photos("Kmplete asks for your photos to show how permissions work.")
    }
    biometrics("Kmplete uses Face ID to show how biometric sign-in works.")
    push(silent = true)
    ios {
        infoPlist = file("../iosApp/Info.plist")
        entitlements = file("../iosApp/KmpleteSample.entitlements")
    }
}
