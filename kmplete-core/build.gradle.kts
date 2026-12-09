plugins {
    id("kmplete.library")
}

kotlin {
    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.startup)
        }
    }
}
