import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters

/**
 * The simulator, as a resource only one [IosSimulatorAppTest] uses at a time:
 * every module installs the same test app, and launching one ends the other.
 */
abstract class SimulatorLock : BuildService<BuildServiceParameters.None>
