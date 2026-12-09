import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import javax.inject.Inject

/**
 * Runs a Kotlin/Native test binary on the iOS simulator *as an app*.
 *
 * Kotlin's own `iosSimulatorArm64Test` starts the binary as a bare process
 * (`simctl spawn`). That process has no app container and no entitlements, so
 * the Keychain refuses it (errSecNotAvailable, then errSecMissingEntitlement).
 * This task wraps the binary in a minimal .app bundle, installs it, launches it,
 * and reads the test results from its console. The binary is linked with an
 * `__entitlements` section, which is how Xcode gives simulator builds their
 * entitlements.
 */
abstract class IosSimulatorAppTest @Inject constructor(
    private val exec: ExecOperations,
) : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val testExecutable: RegularFileProperty

    @get:Input
    abstract val bundleId: Property<String>

    /** A simulator UDID or name, or `booted` for whichever one is running. */
    @get:Input
    abstract val simulator: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun test() {
        val out = outputDir.get().asFile
        val app = out.resolve("KmpleteTests.app")
        app.deleteRecursively()
        app.mkdirs()
        val executable = app.resolve("KmpleteTests")
        testExecutable.get().asFile.copyTo(executable)
        executable.setExecutable(true)
        app.resolve("Info.plist").writeText(infoPlist(bundleId.get()))

        val sim = simulator.get()
        command("codesign", "--force", "--sign", "-", app.path)
        command("xcrun", "simctl", "install", sim, app.path)

        val console = ByteArrayOutputStream()
        try {
            exec.exec {
                commandLine(
                    "xcrun", "simctl", "launch", "--console-pty", "--terminate-running-process",
                    sim, bundleId.get(),
                )
                standardOutput = console
                errorOutput = console
                isIgnoreExitValue = true
            }
        } finally {
            exec.exec {
                commandLine("xcrun", "simctl", "uninstall", sim, bundleId.get())
                isIgnoreExitValue = true
            }
        }

        val log = console.toString(Charsets.UTF_8).replace("\r", "")
        out.resolve("test-output.txt").writeText(log)

        val passed = Regex("""^\[ {2}PASSED {2}] (\d+) tests?""", RegexOption.MULTILINE).find(log)
        val failed =
            Regex("""^\[ {2}FAILED {2}] (\S+)(?: \(\d+ ms\))?$""", RegexOption.MULTILINE)
                .findAll(log).map { it.groupValues[1] }.toSortedSet()
        if (failed.isNotEmpty() || passed == null) {
            throw GradleException(
                buildString {
                    append("iOS simulator tests failed")
                    if (failed.isNotEmpty()) append(":\n").append(failed.joinToString("\n") { "  $it" })
                    if (passed == null) append(" (no test summary: did the app start?)")
                    append("\nFull output: ").append(out.resolve("test-output.txt"))
                },
            )
        }
        logger.lifecycle("iOS simulator: ${passed.groupValues[1]} tests passed")
    }

    private fun command(vararg args: String) {
        exec.exec { commandLine(*args) }
    }

    private fun infoPlist(bundleId: String) =
        """
        <?xml version="1.0" encoding="UTF-8"?>
        <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
        <plist version="1.0">
        <dict>
            <key>CFBundleIdentifier</key><string>$bundleId</string>
            <key>CFBundleExecutable</key><string>KmpleteTests</string>
            <key>CFBundleName</key><string>KmpleteTests</string>
            <key>CFBundlePackageType</key><string>APPL</string>
            <key>CFBundleVersion</key><string>1</string>
            <key>CFBundleShortVersionString</key><string>1.0</string>
            <key>MinimumOSVersion</key><string>16.0</string>
            <key>CFBundleSupportedPlatforms</key><array><string>iPhoneSimulator</string></array>
        </dict>
        </plist>
        """.trimIndent()
}
