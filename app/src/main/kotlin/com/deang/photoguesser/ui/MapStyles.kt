package com.deang.photoguesser.ui

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourcePolicy
import org.osmdroid.util.MapTileIndex

/**
 * Esri ArcGIS Online tile services (no API key): satellite imagery plus a transparent labels layer
 * (country borders, cities, places) drawn on top, like a "hybrid" map.
 * Attribution shown on the map: "Esri, Maxar, Earthstar Geographics".
 * Esri's URL order is z/y/x (not x/y), hence the custom sources.
 */
private class EsriTileSource(name: String, service: String, maxZoom: Int) : OnlineTileSourceBase(
    name, 0, maxZoom, 256, "",
    arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/$service/MapServer/tile/"),
    "Esri, Maxar, Earthstar Geographics",
    TileSourcePolicy(2, TileSourcePolicy.FLAG_NO_BULK or TileSourcePolicy.FLAG_NO_PREVENTIVE or TileSourcePolicy.FLAG_USER_AGENT_MEANINGFUL or TileSourcePolicy.FLAG_USER_AGENT_NORMALIZED),
) {
    override fun getTileURLString(index: Long): String =
        baseUrl + "${MapTileIndex.getZoom(index)}/${MapTileIndex.getY(index)}/${MapTileIndex.getX(index)}"
}

object MapStyles {
    val Satellite: OnlineTileSourceBase = EsriTileSource("EsriWorldImagery", "World_Imagery", 19)
    val Labels: OnlineTileSourceBase = EsriTileSource("EsriWorldPlaces", "Reference/World_Boundaries_and_Places", 19)
    const val ATTRIBUTION = "© Esri, Maxar, Earthstar Geographics"
}
