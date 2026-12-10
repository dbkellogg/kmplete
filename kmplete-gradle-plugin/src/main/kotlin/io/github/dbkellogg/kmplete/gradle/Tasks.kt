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
/** Info.plist and the list of keys the plugin wrote into it: as they are, and as they should be. */
internal data class IosFiles(
    val plist: String,
    val wantedPlist: String,
    val keys: String?,
    val wantedKeys: String,
)

/** What the iOS tasks share: working out [IosFiles], or null when the plugin leaves iOS alone. */
public abstract class KmpleteIosTask : KmpleteTask() {
    @get:Input
    public abstract val plistValues: MapProperty<String, PlistValue>

    @get:Internal
    public abstract val infoPlist: RegularFileProperty

    @get:Internal
    public abstract val keysFile: RegularFileProperty

    internal fun files(): IosFiles? {
        val plan = plan()
        if (!infoPlist.isPresent) return null
        val file = infoPlist.get().asFile
        if (!file.exists()) throw GradleException("kmplete.ios.infoPlist: $file doesn't exist")
        val plist = file.readText().replace("\r\n", "\n")
        val keysOnDisk = keysFile.get().asFile.takeIf { it.exists() }?.readText()?.replace("\r\n", "\n")
        val merge = mergeInfoPlist(Plist.parse(plist, file.path), plan, plistValues.get(), KeysFile.parse(keysOnDisk.orEmpty()))
        return IosFiles(plist, Plist.write(merge.plist), keysOnDisk, KeysFile.write(merge.written))
    }
}

/** Writes the app's keys into its Info.plist, and the list of them beside the build file. */
@DisableCachingByDefault(because = "Writes checked-in files in place")
public abstract class KmpleteSyncIosTask : KmpleteIosTask() {
    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    public fun run() {
        val f = files() ?: return
        if (f.plist != f.wantedPlist) {
            infoPlist.get().asFile.writeText(f.wantedPlist)
            logger.lifecycle("Kmplete updated ${infoPlist.get().asFile}")
        }
        if (f.keys != f.wantedKeys) {
            keysFile.get().asFile.writeText(f.wantedKeys)
            logger.lifecycle("Kmplete updated ${keysFile.get().asFile}")
        }
    }
}

/** Fails when Info.plist or the key list isn't what `kmpleteSyncIos` would write. */
@DisableCachingByDefault(because = "Quick, and reads checked-in files")
public abstract class KmpleteCheckIosTask : KmpleteIosTask() {
    // The files themselves, so a hand edit makes the check run again.
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    public abstract val checkedInFiles: ConfigurableFileCollection

    @get:OutputFile
    public abstract val marker: RegularFileProperty

    @get:Internal
    public abstract val syncTaskPath: org.gradle.api.provider.Property<String>

    @TaskAction
    public fun run() {
        val f = files() ?: return marker.get().asFile.writeText("no Info.plist\n")
        val problems = mutableListOf<String>()
        if (f.plist != f.wantedPlist) {
            val before = Plist.parse(f.plist, "").entries
            val after = Plist.parse(f.wantedPlist, "").entries
            val changes =
                (before.keys + after.keys).sorted().mapNotNull { k ->
                    when {
                        k !in before -> "add $k"
                        k !in after -> "remove $k"
                        before[k] != after[k] -> "change $k"
                        else -> null
                    }
                }
            problems += "${infoPlist.get().asFile} (${if (changes.isEmpty()) "only its formatting differs" else changes.joinToString()})"
        }
        if (f.keys != f.wantedKeys) {
            problems += "${keysFile.get().asFile} (${if (f.keys == null) "missing" else "its list of keys differs"})"
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Out of date: ${problems.joinToString("; ")}. Run ./gradlew ${syncTaskPath.get()} and commit the result.",
            )
        }
        marker.get().asFile.writeText("up to date\n")
    }
}
