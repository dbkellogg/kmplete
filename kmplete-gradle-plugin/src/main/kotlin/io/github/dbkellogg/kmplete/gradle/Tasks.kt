package io.github.dbkellogg.kmplete.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/** What every Kmplete task reads: the modules' needs and the `kmplete { }` block. */
public abstract class KmpleteTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val needsFiles: ConfigurableFileCollection

    @get:Input
    public abstract val features: MapProperty<String, String>

    @get:Input
    public abstract val extraAndroidPermissions: ListProperty<AndroidPermission>

    internal fun plan(): Plan {
        val modules = needsFiles.files.map(NeedsFormat::read).distinctBy { it.module }
        return try {
            Planner.plan(modules, features.get(), extraAndroidPermissions.get())
        } catch (e: KmpleteConfigException) {
            throw GradleException(e.message!!)
        }
    }
}

/** Adds the app's permissions to a variant's merged manifest. */
@CacheableTask
public abstract class KmpleteManifestTask : KmpleteTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val mergedManifest: RegularFileProperty

    @get:OutputFile
    public abstract val updatedManifest: RegularFileProperty

    @TaskAction
    public fun run() {
        val text = mergedManifest.get().asFile.readText()
        updatedManifest.get().asFile.writeText(Manifest.addPermissions(text, plan().androidPermissions))
    }
}

/** Info.plist as the plan says it should be, or null when the plugin leaves iOS alone. */
public abstract class KmpleteIosTask : KmpleteTask() {
    @get:Input
    public abstract val plistValues: MapProperty<String, PlistValue>

    @get:Internal
    public abstract val infoPlist: RegularFileProperty

    /** The file's text now, line endings aside, and what it should be. */
    internal fun texts(): Pair<String, String>? {
        val plan = plan()
        if (!infoPlist.isPresent) return null
        val file = infoPlist.get().asFile
        if (!file.exists()) throw GradleException("kmplete.ios.infoPlist: $file doesn't exist")
        val current = file.readText().replace("\r\n", "\n")
        val merged = mergeInfoPlist(Plist.parse(current, file.path), plan, plistValues.get())
        return current to Plist.write(merged)
    }
}

/** Writes the app's keys into its Info.plist. */
@DisableCachingByDefault(because = "Writes a checked-in file in place")
public abstract class KmpleteSyncIosTask : KmpleteIosTask() {
    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    public fun run() {
        val (current, wanted) = texts() ?: return
        if (current != wanted) {
            infoPlist.get().asFile.writeText(wanted)
            logger.lifecycle("Kmplete updated ${infoPlist.get().asFile}")
        }
    }
}

/** Fails when Info.plist isn't what `kmpleteSyncIos` would write. */
@DisableCachingByDefault(because = "Quick, and reads a checked-in file")
public abstract class KmpleteCheckIosTask : KmpleteIosTask() {
    // The file itself, so a hand edit makes the check run again.
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val infoPlistContents: ConfigurableFileCollection

    @get:OutputFile
    public abstract val marker: RegularFileProperty

    @get:Internal
    public abstract val syncTaskPath: org.gradle.api.provider.Property<String>

    @TaskAction
    public fun run() {
        val (current, wanted) = texts() ?: return marker.get().asFile.writeText("no Info.plist\n")
        if (current != wanted) {
            val before = Plist.parse(current, "").entries
            val after = Plist.parse(wanted, "").entries
            val changes =
                (before.keys + after.keys).sorted().mapNotNull { k ->
                    when {
                        k !in before -> "add $k"
                        k !in after -> "remove $k"
                        before[k] != after[k] -> "change $k"
                        else -> null
                    }
                }
            val what = if (changes.isEmpty()) "only its formatting differs" else changes.joinToString()
            throw GradleException(
                "${infoPlist.get().asFile} is out of date ($what). Run ./gradlew ${syncTaskPath.get()} and commit it.",
            )
        }
        marker.get().asFile.writeText("up to date\n")
    }
}
