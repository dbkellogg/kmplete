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

/** A checked-in file: as it is (null when missing), and as it should be (null when it shouldn't exist). */
internal data class FileState(
    val path: java.io.File,
    val now: String?,
    val wanted: String?,
) {
    val upToDate: Boolean get() = now == wanted
}

/** Info.plist, the entitlements and the list of what the plugin wrote: as they are, and as they should be. */
internal data class IosFiles(
    val plist: FileState,
    val entitlements: FileState?,
    val keys: FileState,
) {
    val all: List<FileState> get() = listOfNotNull(plist, entitlements, keys)
}

/** What the iOS tasks share: working out [IosFiles], or null when the plugin leaves iOS alone. */
public abstract class KmpleteIosTask : KmpleteTask() {
    @get:Input
    public abstract val plistValues: MapProperty<String, PlistValue>

    @get:Internal
    public abstract val infoPlist: RegularFileProperty

    @get:Internal
    public abstract val entitlementsFile: RegularFileProperty

    @get:Internal
    public abstract val keysFile: RegularFileProperty

    internal fun files(): IosFiles? {
        val plan = plan()
        if (!infoPlist.isPresent) return null
        val file = infoPlist.get().asFile
        if (!file.exists()) throw GradleException("kmplete.ios.infoPlist: $file doesn't exist")
        val plist = file.read()!!
        val keysPath = keysFile.get().asFile
        val keysOnDisk = keysPath.read()
        val tracked = KeysFile.parse(keysOnDisk.orEmpty())
        val merge = mergeInfoPlist(Plist.parse(plist, file.path), plan, plistValues.get(), tracked)

        val entitlementsPath = entitlementsFile.orNull?.asFile
        val needsEntitlements = plan.iosEntitlements.isNotEmpty()
        if (needsEntitlements && entitlementsPath == null) {
            throw GradleException(
                "The kmplete { } block turns on entitlements (${plan.iosEntitlements.keys.joinToString()}), " +
                    "but has no entitlements file: ios { entitlements = file(\"../iosApp/App.entitlements\") }, " +
                    "and set CODE_SIGN_ENTITLEMENTS to it in the Xcode project.",
            )
        }
        val entitlements =
            entitlementsPath?.let { path ->
                val now = path.read()
                if (now == null && !needsEntitlements) return@let null
                val merged = mergeEntitlements(now?.let { Plist.parse(it, path.path) } ?: EMPTY_PLIST, plan, tracked)
                FileState(path, now, Plist.write(merged.plist)) to merged.written
            }

        val written = merge.written + entitlements?.second.orEmpty()
        return IosFiles(
            plist = FileState(file, plist, Plist.write(merge.plist)),
            entitlements = entitlements?.first,
            keys = FileState(keysPath, keysOnDisk, KeysFile.write(written)),
        )
    }

    private fun java.io.File.read(): String? = takeIf { it.exists() }?.readText()?.replace("\r\n", "\n")
}

/** Writes the app's keys into its Info.plist and entitlements, and the list of them beside the build file. */
@DisableCachingByDefault(because = "Writes checked-in files in place")
public abstract class KmpleteSyncIosTask : KmpleteIosTask() {
    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    public fun run() {
        val f = files() ?: return
        for (state in f.all) {
            if (state.upToDate || state.wanted == null) continue
            state.path.parentFile?.mkdirs()
            state.path.writeText(state.wanted)
            logger.lifecycle("Kmplete updated ${state.path}")
        }
    }
}

/** Fails when Info.plist, the entitlements or the key list isn't what `kmpleteSyncIos` would write. */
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
        for ((state, plist) in listOf(f.plist to true, f.entitlements to true, f.keys to false)) {
            if (state == null || state.upToDate) continue
            problems += "${state.path} (${describe(state, plist)})"
        }
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Out of date: ${problems.joinToString("; ")}. Run ./gradlew ${syncTaskPath.get()} and commit the result.",
            )
        }
        marker.get().asFile.writeText("up to date\n")
    }

    private fun describe(
        state: FileState,
        plist: Boolean,
    ): String {
        if (state.now == null) return "missing"
        if (!plist) return "its list of keys differs"
        val before = Plist.parse(state.now, "").entries
        val after = Plist.parse(state.wanted!!, "").entries
        val changes =
            (before.keys + after.keys).sorted().mapNotNull { k ->
                when {
                    k !in before -> "add $k"
                    k !in after -> "remove $k"
                    before[k] != after[k] -> "change $k"
                    else -> null
                }
            }
        return if (changes.isEmpty()) "only its formatting differs" else changes.joinToString()
    }
}
