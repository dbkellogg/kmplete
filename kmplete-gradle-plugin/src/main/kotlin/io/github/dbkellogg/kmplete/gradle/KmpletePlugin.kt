package io.github.dbkellogg.kmplete.gradle

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.Variant
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * `id("io.github.dbkellogg.kmplete")`, applied in the module that depends on the
 * Kmplete modules (in a KMP app, the shared module). It:
 *
 * - adds the app's Android permissions to the module's merged manifest, which
 *   Android's manifest merger carries into the app;
 * - keeps the app's Info.plist and entitlements up to date (`kmpleteSyncIos`) and checks them
 *   (`kmpleteCheckIos`, part of `check` and of the Xcode framework build);
 * - fails the build, naming the fix, when a Kmplete module needs something the
 *   `kmplete { }` block doesn't give it.
 */
public class KmpletePlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("kmplete", KmpleteExtension::class.java)
        extension.ios.keysFile.convention(project.layout.projectDirectory.file("kmplete-info-plist-keys.txt"))

        fun KmpleteTask.readBlock() {
            features.set(extension.features)
            extraAndroidPermissions.set(extension.android.permissions)
        }

        // Every native target's main dependencies: where an iOS app's modules are.
        val nativeNeeds =
            project.files(
                project.provider {
                    project.configurations
                        .filter { it.name.endsWith("CompileKlibraries") && !it.name.contains("Test") }
                        .map { NeedsVariant.files(it, project.objects) }
                },
            )

        fun KmpleteIosTask.readIos() {
            readBlock()
            group = "kmplete"
            needsFiles.from(nativeNeeds)
            infoPlist.set(extension.ios.infoPlist)
            entitlementsFile.set(extension.ios.entitlements)
            keysFile.set(extension.ios.keysFile)
            plistValues.set(extension.ios.plistValues)
        }

        val sync =
            project.tasks.register("kmpleteSyncIos", KmpleteSyncIosTask::class.java) {
                description = "Writes the kmplete { } block's keys into the app's Info.plist and entitlements."
                readIos()
            }
        val check =
            project.tasks.register("kmpleteCheckIos", KmpleteCheckIosTask::class.java) {
                description = "Fails when the app's Info.plist or entitlements aren't what kmpleteSyncIos would write."
                readIos()
                syncTaskPath.set(sync.map { it.path })
                checkedInFiles.from(extension.ios.infoPlist.map { listOf(it) }.orElse(emptyList()))
                checkedInFiles.from(extension.ios.entitlements.map { listOf(it) }.orElse(emptyList()))
                checkedInFiles.from(extension.ios.keysFile)
                marker.set(project.layout.buildDirectory.file("kmplete/check-ios.txt"))
                // `kmpleteSyncIos kmpleteCheckIos` in one build checks what the sync wrote.
                mustRunAfter(sync)
            }
        project.tasks.matching { it.name == "check" }.configureEach { dependsOn(check) }
        // Xcode's build of the Kotlin framework: a stale Info.plist stops it there.
        project.tasks
            .matching { it.name.startsWith("embedAndSignAppleFrameworkForXcode") || it.name.startsWith("syncFramework") }
            .configureEach { dependsOn(check) }

        val androidPlugins =
            listOf("com.android.application", "com.android.library", "com.android.kotlin.multiplatform.library")
        var androidWired = false
        androidPlugins.forEach { id ->
            project.pluginManager.withPlugin(id) {
                if (androidWired) return@withPlugin
                androidWired = true
                @Suppress("UNCHECKED_CAST")
                val components = project.extensions.getByType(AndroidComponentsExtension::class.java) as AndroidComponentsExtension<*, *, Variant>
                components.onVariants(components.selector().all()) { variant ->
                    val name = "kmplete" + variant.name.replaceFirstChar(Char::uppercase) + "Manifest"
                    val task =
                        project.tasks.register(name, KmpleteManifestTask::class.java) {
                            group = "kmplete"
                            description = "Adds the kmplete { } block's permissions to the ${variant.name} manifest."
                            readBlock()
                            needsFiles.from(NeedsVariant.files(variant.runtimeConfiguration, project.objects))
                        }
                    variant.artifacts
                        .use(task)
                        .wiredWithFiles(KmpleteManifestTask::mergedManifest, KmpleteManifestTask::updatedManifest)
                        .toTransform(SingleArtifact.MERGED_MANIFEST)
                }
            }
        }
    }
}
