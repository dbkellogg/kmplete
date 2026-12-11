plugins {
    id("kmplete.library")
}

kotlin {
    sourceSets {
        all {
            languageSettings.optIn("io.github.dbkellogg.kmplete.core.KmpleteInternalApi")
        }
        commonMain.dependencies {
            api(projects.kmpleteCore)
            implementation(libs.kotlinx.coroutines.core)
        }
        androidMain.dependencies {
            implementation(libs.firebase.messaging)
            implementation(libs.androidx.startup)
            implementation(libs.androidx.core)
            implementation(libs.androidx.activity)
            implementation(libs.kotlinx.coroutines.android)
        }
    }
}
