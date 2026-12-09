plugins {
    id("kmplete.library")
}

kotlin {
    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.startup)
            api(libs.androidx.activity)
            implementation(libs.kotlinx.coroutines.android)
        }
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
