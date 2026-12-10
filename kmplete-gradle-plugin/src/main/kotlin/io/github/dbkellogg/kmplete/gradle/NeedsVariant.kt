package io.github.dbkellogg.kmplete.gradle

import org.gradle.api.artifacts.Configuration
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.file.FileCollection
import org.gradle.api.model.ObjectFactory

/**
 * How a Kmplete module publishes its `kmplete-needs.json`: as one more variant of
 * the module, with these attributes. Gradle module metadata carries it, so the
 * plugin finds it the same way for project dependencies and published ones.
 *
 * The producing side lives in the repo's build-logic (kmplete.library), which
 * repeats these values; the functional tests check the two agree.
 */
public object NeedsVariant {
    public val ATTRIBUTE: Attribute<String> = Attribute.of("io.github.dbkellogg.kmplete.needs", String::class.java)
    public const val VERSION: String = "v1"
    public const val USAGE: String = "kmplete-needs"

    /**
     * The needs files of every module in [graph] that has one. Others, like
     * kotlinx, are skipped: Gradle reselects each component's variant by these
     * attributes, and the view is lenient.
     */
    internal fun files(
        graph: Configuration,
        objects: ObjectFactory,
    ): FileCollection =
        graph.incoming
            .artifactView {
                withVariantReselection()
                lenient(true)
                attributes {
                    attribute(ATTRIBUTE, VERSION)
                    attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage::class.java, USAGE))
                    attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category::class.java, USAGE))
                }
            }.files
}
