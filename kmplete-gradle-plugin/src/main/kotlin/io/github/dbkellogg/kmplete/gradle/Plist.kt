package io.github.dbkellogg.kmplete.gradle

import org.w3c.dom.Element
import java.io.Serializable
import java.util.Base64
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

/**
 * A property list value. Written back in exactly the form Xcode and `plutil`
 * write (checked against both), so Xcode touching the file leaves no diff.
 */
public sealed interface PlistValue : Serializable {
    public data class Str(
        val value: String,
    ) : PlistValue

    public data class Bool(
        val value: Boolean,
    ) : PlistValue

    public data class Integer(
        val value: Long,
    ) : PlistValue

    /** Reals and dates are kept as the file wrote them. */
    public data class Raw(
        val tag: String,
        val text: String,
    ) : PlistValue

    public class Data(
        public val bytes: ByteArray,
    ) : PlistValue {
        override fun equals(other: Any?): Boolean = other is Data && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = bytes.contentHashCode()
    }

    public data class Arr(
        val items: List<PlistValue>,
    ) : PlistValue

    public data class Dict(
        val entries: Map<String, PlistValue>,
    ) : PlistValue
}

internal object Plist {
    private const val HEADER =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
            "<!DOCTYPE plist PUBLIC \"-//Apple//DTD PLIST 1.0//EN\" \"http://www.apple.com/DTDs/PropertyList-1.0.dtd\">\n" +
            "<plist version=\"1.0\">\n"

    /** Reads an XML property list whose top value is a dictionary. */
    fun parse(
        text: String,
        source: String,
    ): PlistValue.Dict {
        if (text.startsWith("bplist")) {
            throw IllegalArgumentException("$source is a binary property list; convert it with `plutil -convert xml1 $source`")
        }
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                // Info.plist has a DOCTYPE, so it can't be refused; nothing outside the file is read.
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
                isExpandEntityReferences = false
                isValidating = false
            }
        val doc = factory.newDocumentBuilder().parse(text.byteInputStream())
        val top = children(doc.documentElement).singleOrNull()
        require(top != null && top.tagName == "dict") { "$source: the top value isn't a dictionary" }
        return read(top) as PlistValue.Dict
    }

    fun write(dict: PlistValue.Dict): String =
        buildString {
            append(HEADER)
            write(this, dict, 0)
            append("</plist>\n")
        }

    private fun children(e: Element): List<Element> =
        (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>()

    private fun read(e: Element): PlistValue =
        when (e.tagName) {
            "dict" -> {
                val kids = children(e)
                require(kids.size % 2 == 0) { "a <dict> has a key without a value" }
                PlistValue.Dict(kids.chunked(2).associate { (k, v) -> k.textContent to read(v) })
            }
            "array" -> PlistValue.Arr(children(e).map(::read))
            "string" -> PlistValue.Str(e.textContent)
            "true" -> PlistValue.Bool(true)
            "false" -> PlistValue.Bool(false)
            "integer" -> PlistValue.Integer(e.textContent.trim().toLong())
            "data" -> PlistValue.Data(Base64.getMimeDecoder().decode(e.textContent.filterNot(Char::isWhitespace)))
            "real", "date" -> PlistValue.Raw(e.tagName, e.textContent.trim())
            else -> throw IllegalArgumentException("unknown property list element <${e.tagName}>")
        }

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun write(
        out: StringBuilder,
        value: PlistValue,
        depth: Int,
    ) {
        val pad = "\t".repeat(depth)
        out.append(pad)
        when (value) {
            is PlistValue.Str -> out.append("<string>").append(escape(value.value)).append("</string>\n")
            is PlistValue.Bool -> out.append(if (value.value) "<true/>\n" else "<false/>\n")
            is PlistValue.Integer -> out.append("<integer>").append(value.value).append("</integer>\n")
            is PlistValue.Raw -> out.append("<${value.tag}>").append(escape(value.text)).append("</${value.tag}>\n")
            is PlistValue.Data -> {
                // Apple wraps base64 at 76 columns, counting each tab as 8.
                val width = (76 - 8 * depth).coerceAtLeast(4)
                out.append("<data>\n")
                Base64.getEncoder().encodeToString(value.bytes).chunked(width).forEach {
                    out.append(pad).append(it).append('\n')
                }
                out.append(pad).append("</data>\n")
            }
            is PlistValue.Arr ->
                if (value.items.isEmpty()) {
                    out.append("<array/>\n")
                } else {
                    out.append("<array>\n")
                    value.items.forEach { write(out, it, depth + 1) }
                    out.append(pad).append("</array>\n")
                }
            is PlistValue.Dict ->
                if (value.entries.isEmpty()) {
                    out.append("<dict/>\n")
                } else {
                    out.append("<dict>\n")
                    // Apple sorts keys by their bytes, which String order matches for these.
                    value.entries.toSortedMap().forEach { (k, v) ->
                        out.append(pad).append("\t<key>").append(escape(k)).append("</key>\n")
                        write(out, v, depth + 1)
                    }
                    out.append(pad).append("</dict>\n")
                }
        }
    }
}

internal class Merge(
    val plist: PlistValue.Dict,
    /** Every key the plugin wrote: what the key list should say now. */
    val written: Set<String>,
)

/**
 * Info.plist after the plan: the plan's texts and the app's own `plist()` keys set.
 * A key the plugin wrote before ([tracked]) or that some module names
 * ([Plan.knownIosKeys]) is removed once nothing asks for it. Every other key is kept.
 */
internal fun mergeInfoPlist(
    existing: PlistValue.Dict,
    plan: Plan,
    extra: Map<String, PlistValue>,
    tracked: Set<String>,
): Merge {
    val written = plan.iosTexts.keys + extra.keys
    val entries = existing.entries.toMutableMap()
    ((plan.knownIosKeys + tracked) - written).forEach(entries::remove)
    plan.iosTexts.forEach { (k, v) -> entries[k] = PlistValue.Str(v) }
    entries.putAll(extra)
    return Merge(PlistValue.Dict(entries), written.toSortedSet())
}

/**
 * The list of Info.plist keys the plugin wrote, kept beside the build file so the
 * plugin can remove a key once the `kmplete { }` block stops asking for it. It
 * can't live next to Info.plist: Xcode copies files there into the app.
 */
internal object KeysFile {
    private const val HEADER =
        "# Info.plist keys written by the Kmplete Gradle plugin, so it can remove them\n" +
            "# when they leave the kmplete { } block. Written by kmpleteSyncIos: commit it.\n"

    fun parse(text: String): Set<String> =
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()

    fun write(keys: Set<String>): String = HEADER + keys.sorted().joinToString("") { "$it\n" }
}
