package io.github.dbkellogg.kmplete.gradle

/**
 * What the app's config files should hold, worked out from the modules' needs and
 * the `kmplete { }` block. Pure, so every rule is a unit test.
 */
internal data class Plan(
    val androidPermissions: List<AndroidPermission>,
    /** Info.plist key to text, for every usage text the app should have. */
    val iosTexts: Map<String, String>,
    /**
     * Every Info.plist key some module's needs name. A known key the plan doesn't
     * include is removed from Info.plist: the app turned that feature off.
     */
    val knownIosKeys: Set<String>,
)

internal class KmpleteConfigException(
    val problems: List<String>,
) : RuntimeException(
        "The kmplete { } block doesn't match what the Kmplete modules need:\n" +
            problems.joinToString("\n") { "  - $it" },
    )

internal object Planner {
    /**
     * @param enabled feature id to the iOS text the app gave for it ("" when none).
     * @param extraAndroid the app's own permissions from `android { permission(...) }`.
     * @throws KmpleteConfigException listing every problem at once.
     */
    fun plan(
        modules: List<ModuleNeeds>,
        enabled: Map<String, String>,
        extraAndroid: List<AndroidPermission> = emptyList(),
    ): Plan {
        val problems = mutableListOf<String>()

        // The same feature from two modules must mean the same thing.
        val offered = linkedMapOf<String, Pair<String, Feature>>()
        for (module in modules.sortedBy { it.module }) {
            for (feature in module.features) {
                val earlier = offered[feature.id]
                if (earlier == null) {
                    offered[feature.id] = module.module to feature
                } else if (earlier.second != feature) {
                    problems += "${earlier.first} and ${module.module} both offer \"${feature.id}\", differently"
                }
            }
        }

        for ((id, text) in enabled) {
            val (module, feature) = offered[id] ?: run {
                val found = modules.map { it.module }.sorted()
                problems +=
                    "\"$id\" is turned on, but no Kmplete module in the dependencies offers it" +
                    if (found.isEmpty()) " (none found)" else " (found: ${found.joinToString()})"
                null
            } ?: continue
            if (feature.iosUsageKey != null && text.isBlank()) {
                problems += "$module needs the text iOS shows for ${feature.iosUsageKey}: ${feature.dsl}"
            }
            for (other in feature.requires) {
                if (other !in enabled) {
                    val how = offered[other]?.second?.dsl ?: "turn on \"$other\""
                    problems += "\"$id\" needs \"$other\" on as well: $how"
                }
            }
        }

        for ((id, pair) in offered) {
            val (module, feature) = pair
            if (feature.required && id !in enabled) {
                problems += "$module needs \"$id\": ${feature.dsl}"
            }
        }

        if (problems.isNotEmpty()) throw KmpleteConfigException(problems)

        val features = enabled.keys.sorted().map { offered.getValue(it).second }
        val android =
            (features.flatMap { it.androidPermissions } + extraAndroid)
                .groupBy { it.name }
                // Asked for both with and without a ceiling: no ceiling wins.
                .map { (name, all) -> AndroidPermission(name, if (all.any { it.maxSdk == null }) null else all.maxOf { it.maxSdk!! }) }
                .sortedBy { it.name }
        val texts =
            features
                .filter { it.iosUsageKey != null }
                .associate { it.iosUsageKey!! to enabled.getValue(it.id) }
                .toSortedMap()
        val known = offered.values.mapNotNull { it.second.iosUsageKey }.toSortedSet()
        return Plan(android, texts, known)
    }
}
