package soy.engindearing.omnitak.mobile.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

/**
 * A data package's `MANIFEST/manifest.xml`, read the way ATAK reads it (ATAK-CIV's
 * MissionPackageManifest, MissionPackageConfiguration and MissionPackageContent):
 *
 * ```
 * <MissionPackageManifest version="2">
 *   <Configuration>
 *     <Parameter name="uid" value="…"/>
 *     <Parameter name="name" value="…"/>
 *     <Parameter name="onReceiveImport" value="true"/>
 *     <Parameter name="onReceiveDelete" value="false"/>
 *   </Configuration>
 *   <Contents>
 *     <Content ignore="false" zipEntry="5f3c…/marker.cot">
 *       <Parameter name="uid" value="…"/>
 *     </Content>
 *   </Contents>
 * </MissionPackageManifest>
 * ```
 *
 * ATAK unpacks only the entries the manifest lists and doesn't ignore; a zip with no manifest has
 * all of its entries read instead (its PlainZipExtractor).
 */
data class DataPackageManifest(
    val uid: String?,
    val name: String?,
    /** ATAK's default is true: the files are imported, not only unpacked. */
    val onReceiveImport: Boolean,
    /** ATAK's default is false: the received .zip is kept. */
    val onReceiveDelete: Boolean,
    val contents: List<Content>,
) {
    data class Content(
        val zipEntry: String,
        val ignore: Boolean,
        val parameters: Map<String, String>,
    ) {
        /** ATAK's MissionPackageContent.isCoT: an `isCoT` parameter of "true", or a name ending in .cot. */
        val isCoT: Boolean
            get() = parameters[PARAM_IS_COT].toBoolean() || zipEntry.lowercase().endsWith(".cot")
    }

    companion object {
        /** Where ATAK puts the manifest in the zip. */
        const val ZIP_ENTRY = "MANIFEST/manifest.xml"

        /** A manifest is a few KB; anything this big is not one. */
        const val MAX_BYTES = 1024 * 1024

        private const val PARAM_IS_COT = "isCoT"

        /** Whether a zip entry's name is the manifest's (case is ignored, as some tools write it lower case). */
        fun isManifestEntry(name: String): Boolean = name.equals(ZIP_ENTRY, ignoreCase = true)

        /** The manifest in [xml], or null when it isn't a MissionPackageManifest. */
        fun parse(xml: String): DataPackageManifest? = runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var sawRoot = false
            var inConfiguration = false
            val configuration = mutableMapOf<String, String>()
            val contents = mutableListOf<Content>()
            var content: Pair<String, Boolean>? = null
            var contentParams = mutableMapOf<String, String>()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "MissionPackageManifest" -> sawRoot = true
                        "Configuration" -> inConfiguration = true
                        "Content" -> {
                            val entry = parser.getAttributeValue(null, "zipEntry")
                            content = entry?.takeIf { it.isNotBlank() }?.let {
                                it to parser.getAttributeValue(null, "ignore").toBoolean()
                            }
                            contentParams = mutableMapOf()
                        }
                        "Parameter" -> {
                            val name = parser.getAttributeValue(null, "name")
                            val value = parser.getAttributeValue(null, "value")
                            if (!name.isNullOrBlank() && value != null) {
                                when {
                                    content != null -> contentParams[name] = value
                                    inConfiguration -> configuration[name] = value
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "Configuration" -> inConfiguration = false
                        "Content" -> {
                            content?.let { (entry, ignore) -> contents += Content(entry, ignore, contentParams.toMap()) }
                            content = null
                        }
                    }
                }
                parser.next()
            }
            if (!sawRoot) return null
            DataPackageManifest(
                uid = configuration["uid"],
                name = configuration["name"],
                // As ATAK's Boolean.parseBoolean: present means "true" in any case, else false.
                onReceiveImport = configuration["onReceiveImport"]?.toBoolean() ?: true,
                onReceiveDelete = configuration["onReceiveDelete"]?.toBoolean() ?: false,
                contents = contents,
            )
        }.getOrNull()
    }
}
