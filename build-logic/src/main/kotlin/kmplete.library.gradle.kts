/*
 * The shared setup for every published Kmplete module: the targets, the Android
 * settings, explicit API mode and Maven publishing. A module's own build file then
 * only lists its dependencies.
 */
import org.gradle.accessors.dm.LibrariesForLibs

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("com.vanniktech.maven.publish")
}

val libs = the<LibrariesForLibs>()

kotlin {
    // A library's public surface is a promise: every public declaration has to say so.
    explicitApi()

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    android {
        // kmplete-storage -> io.github.dbkellogg.kmplete.storage
        namespace = "io.github.dbkellogg.kmplete." + project.name.removePrefix("kmplete-")
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        withHostTest {}
        // In the "test" tree, so device tests see commonTest: the shared contract
        // tests run against the real Keystore too.
        withDeviceTestBuilder { sourceSetTreeName = "test" }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.ext.junit)
            implementation(kotlin("test-junit"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

mavenPublishing {
    publishToMavenCentral()
    // Signing needs the key, which only the release job has. Local and CI
    // builds publish to mavenLocal unsigned.
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
}

// iOS tests run on the simulator as an app, so they can use the Keychain and
// anything else that needs an app's container or entitlements. See IosSimulatorAppTest.
val iosTestBinary = kotlin.iosSimulatorArm64().binaries.getTest("DEBUG")
val testEntitlements = rootProject.file("gradle/ios/test-entitlements.plist")
iosTestBinary.linkerOpts("-sectcreate", "__TEXT", "__entitlements", testEntitlements.absolutePath)
iosTestBinary.linkTaskProvider.configure { inputs.file(testEntitlements) }

val simulatorLock =
    gradle.sharedServices.registerIfAbsent("kmpleteSimulator", SimulatorLock::class) {
        maxParallelUsages.set(1)
    }

val iosAppTest =
    tasks.register<IosSimulatorAppTest>("iosSimulatorArm64AppTest") {
        group = "verification"
        description = "Runs the iOS tests on the simulator, inside an app."
        dependsOn(iosTestBinary.linkTaskProvider)
        val kexe = iosTestBinary.outputFile
        testExecutable.set(kexe)
        // Must match application-identifier in the entitlements (minus the team prefix).
        bundleId.set("io.github.dbkellogg.kmplete.tests")
        simulator.set(providers.gradleProperty("kmplete.simulator").orElse("booted"))
        outputDir.set(layout.buildDirectory.dir("ios-app-test"))
        usesService(simulatorLock)
        onlyIf("macOS only") { System.getProperty("os.name").startsWith("Mac") }
        onlyIf("the module has iOS tests") { kexe.exists() }
    }

// Kotlin's own runner starts the binary as a bare process, where the Keychain
// isn't available; the app runner replaces it.
tasks.named("iosSimulatorArm64Test") { enabled = false }
tasks.named("allTests") { dependsOn(iosAppTest) }
tasks.named("check") { dependsOn(iosAppTest) }

// A module's needs from the app (kmplete-needs.json, read by the Kmplete Gradle
// plugin), published as one more variant of the module. These attributes must
// match the plugin's NeedsVariant; its functional tests check that they do.
val needsFile = layout.projectDirectory.file("kmplete-needs.json")
if (needsFile.asFile.exists()) {
    val needsElements =
        configurations.consumable("kmpleteNeedsElements") {
            attributes {
                attribute(Attribute.of("io.github.dbkellogg.kmplete.needs", String::class.java), "v1")
                attribute(Usage.USAGE_ATTRIBUTE, objects.named("kmplete-needs"))
                attribute(Category.CATEGORY_ATTRIBUTE, objects.named("kmplete-needs"))
            }
            outgoing.artifact(needsFile)
        }
    // KGP's own adhoc component: its variants land in the module's root .module file.
    components.matching { it.name == "adhocKotlin" }.configureEach {
        (this as AdhocComponentWithVariants).addVariantsFromConfiguration(needsElements.get()) { mapToOptional() }
    }
}
