package io.github.dbkellogg.kmplete.core

/**
 * Marks declarations that are public only so other Kmplete modules can use them.
 * They can change in any release; apps should not call them.
 */
@RequiresOptIn(
    message = "Kmplete internal API: it is public only for other Kmplete modules and can change in any release.",
    level = RequiresOptIn.Level.ERROR,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
public annotation class KmpleteInternalApi
