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
            implementation(libs.androidx.startup)
            implementation(libs.androidx.core)
            implementation(libs.kotlinx.coroutines.android)
        }
    }
}
