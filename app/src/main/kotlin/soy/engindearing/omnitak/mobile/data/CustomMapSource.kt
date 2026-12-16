package soy.engindearing.omnitak.mobile.data

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader

/**
 * An ATAK map source: the `<customMapSource>` XML file ATAK keeps in its imagery folder and takes
 * from data packages.
 *
 * ```
 * <customMapSource>
 *   <name>Team map</name>
 *   <minZoom>0</minZoom>
 *   <maxZoom>17</maxZoom>
 *   <tileType>png</tileType>
 *   <url>https://maps.example/tiles/{$z}/{$x}/{$y}.png</url>
 * </customMapSource>
 * ```
 */
data class CustomMapSource(
    val name: String,
    /** The tile template as the file gives it (ATAK writes `{$z}/{$x}/{$y}`). */
    val url: String,
    val minZoom: Int?,
    val maxZoom: Int?,
) {
    companion object {
        /** A map source is a few hundred bytes. */
        const val MAX_BYTES = 64 * 1024

        /** The map source in [xml], or null when it isn't a `<customMapSource>` with a url. */
        fun parse(xml: String): CustomMapSource? = runCatching {
            val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }.newPullParser()
            parser.setInput(StringReader(xml))
            var root: String? = null
            // The root's own elements, by name, with their text (the first of each name).
            val values = mutableMapOf<String, String>()
            var key: String? = null
            val text = StringBuilder()
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> when (parser.depth) {
                        1 -> {
                            root = parser.name
                            if (root != "customMapSource") return null
                        }
                        2 -> {
                            key = parser.name
                            text.setLength(0)
                        }
                    }
                    XmlPullParser.TEXT -> if (parser.depth == 2 && key != null) text.append(parser.text)
                    XmlPullParser.END_TAG -> if (parser.depth == 2) {
                        key?.let { if (it !in values) values[it] = text.toString().trim() }
                        key = null
                    }
                }
                parser.next()
            }
            if (root != "customMapSource") return null
            val url = values["url"]?.takeIf { it.isNotBlank() } ?: return null
            CustomMapSource(
                name = values["name"]?.takeIf { it.isNotBlank() } ?: "Map",
                url = url,
                minZoom = values["minZoom"]?.toIntOrNull(),
                maxZoom = values["maxZoom"]?.toIntOrNull(),
            )
        }.getOrNull()
    }
}
