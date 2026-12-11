package io.github.dbkellogg.kmplete.push

/**
 * Turning what Android hands over into [PushMessage]s. Plain maps in and out, so
 * the rules are host tests.
 */
internal object AndroidMessages {
    /** Extras Kmplete puts on the tap intent of a notification it showed itself. */
    const val ID = "io.github.dbkellogg.kmplete.push.id"
    const val TITLE = "io.github.dbkellogg.kmplete.push.title"
    const val BODY = "io.github.dbkellogg.kmplete.push.body"

    /** What FCM puts on the tap intent of a notification the system showed. */
    private const val FCM_ID = "google.message_id"

    /** Extras that FCM or Kmplete add, not the app's own data. */
    private fun isService(key: String) =
        key.startsWith("google.") || key.startsWith("gcm.") || key.startsWith("io.github.dbkellogg.kmplete.") ||
            key == "from" || key == "collapse_key"

    /**
     * The push behind a tap on a notification, from the intent's extras, or null
     * when the intent didn't come from one.
     */
    fun fromTapExtras(extras: Map<String, Any?>): PushMessage? {
        val id = extras[ID] as? String ?: extras[FCM_ID] as? String ?: return null
        return PushMessage(
            title = extras[TITLE] as? String,
            body = extras[BODY] as? String,
            data = extras.filterKeys { !isService(it) }.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap(),
            id = id,
        )
    }

    /** The extras for the tap intent of a notification Kmplete shows: the app's data, and the text. */
    fun tapExtras(message: PushMessage): Map<String, String> =
        buildMap {
            putAll(message.data)
            put(ID, message.id ?: "kmplete-${message.hashCode()}")
            message.title?.let { put(TITLE, it) }
            message.body?.let { put(BODY, it) }
        }
}
