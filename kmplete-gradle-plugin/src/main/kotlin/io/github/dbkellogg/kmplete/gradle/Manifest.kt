package io.github.dbkellogg.kmplete.gradle

import org.w3c.dom.Element
import java.io.StringWriter
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

internal object Manifest {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    /**
     * Adds a `<uses-permission>` for each of [permissions] the manifest doesn't
     * already have, before `<application>` as Android's own tools place them.
     */
    fun addPermissions(
        manifest: String,
        permissions: List<AndroidPermission>,
    ): String {
        val factory =
            DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            }
        val doc = factory.newDocumentBuilder().parse(manifest.byteInputStream())
        val root = doc.documentElement
        val elements = (0 until root.childNodes.length).map { root.childNodes.item(it) }.filterIsInstance<Element>()
        val present =
            elements
                .filter { it.tagName == "uses-permission" }
                .map { it.getAttributeNS(ANDROID_NS, "name") }
                .toSet()
        val before = elements.firstOrNull { it.tagName == "application" }
        val prefix = root.lookupPrefix(ANDROID_NS) ?: "android"
        for (p in permissions) {
            if (p.name in present) continue
            val e = doc.createElement("uses-permission")
            e.setAttributeNS(ANDROID_NS, "$prefix:name", p.name)
            p.maxSdk?.let { e.setAttributeNS(ANDROID_NS, "$prefix:maxSdkVersion", it.toString()) }
            root.insertBefore(e, before)
        }
        val out = StringWriter()
        TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        }.transform(DOMSource(doc), StreamResult(out))
        return out.toString()
    }
}
