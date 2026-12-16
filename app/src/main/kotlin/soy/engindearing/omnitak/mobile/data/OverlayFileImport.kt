package soy.engindearing.omnitak.mobile.data

import java.io.File

/**
 * One file into the map's overlays, chosen by its name: an MBTiles or GeoPackage tile set, a
 * GeoTIFF, a GeoPDF, a KMZ image overlay, or KML/KMZ vectors. The Overlays sheet's file picker
 * and a data package's files both come through here, so a file is imported the same way whichever
 * way it arrived.
 */
object OverlayFileImport {

    /** What an import added, for the caller to zoom to. */
    sealed interface Added {
        /** A KML vector overlay. */
        data class Vector(val overlay: KmlVectorOverlay) : Added

        /** An image or tile overlay covering [north], [south], [east], [west]. */
        data class Area(val north: Double, val south: Double, val east: Double, val west: Double) : Added

        /** A tile set that says nothing about where it is. */
        data object Somewhere : Added
    }

    /** The result of [import]: what was added, or why nothing was. */
    sealed interface Result {
        data class Ok(val added: Added) : Result
        data class Failed(val reason: String) : Result
    }

    private val EXTENSIONS = setOf("kml", "kmz", "mbtiles", "gpkg", "tif", "tiff", "pdf")

    /** Whether a file of this name goes to the overlays. */
    fun handles(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** Import [file] as the overlay its [name] says it is. Reads and writes files: call it off the main thread. */
    suspend fun import(
        file: File,
        name: String,
        kml: KmlVectorOverlayStore,
        tiles: MBTilesOverlayStore,
        raster: RasterOverlayStore,
    ): Result {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".mbtiles") || lower.endsWith(".gpkg") -> {
                val ok = if (lower.endsWith(".gpkg")) tiles.importGPKG(file, name) else tiles.importMBTiles(file, name)
                if (!ok) return failed(tiles.lastError.value, name)
                val added = tiles.overlays.value.lastOrNull()
                Result.Ok(
                    if (added != null && added.hasBounds) Added.Area(added.north, added.south, added.east, added.west)
                    else Added.Somewhere,
                )
            }
            lower.endsWith(".tif") || lower.endsWith(".tiff") ->
                if (raster.importGeoTIFF(file, name)) lastRaster(raster) else failed(raster.lastError.value, name)
            lower.endsWith(".pdf") ->
                if (raster.importGeoPDF(file, name)) lastRaster(raster) else failed(raster.lastError.value, name)
            // A KMZ is an image overlay when it holds a GroundOverlay, vectors otherwise.
            lower.endsWith(".kmz") && raster.importGroundOverlay(file, name) -> lastRaster(raster)
            else -> {
                val before = kml.overlays.value.size
                kml.importKml(file, name)
                val after = kml.overlays.value
                if (after.size > before) Result.Ok(Added.Vector(after.last())) else failed(kml.lastError.value, name)
            }
        }
    }

    private fun lastRaster(raster: RasterOverlayStore): Result =
        raster.overlays.value.lastOrNull()
            ?.let { Result.Ok(Added.Area(it.north, it.south, it.east, it.west)) }
            ?: Result.Ok(Added.Somewhere)

    private fun failed(reason: String?, name: String): Result =
        Result.Failed(reason ?: "$name could not be imported")
}
