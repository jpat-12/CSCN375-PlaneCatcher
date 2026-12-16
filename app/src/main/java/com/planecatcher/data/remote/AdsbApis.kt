package com.planecatcher.data.remote

import com.planecatcher.core.model.Aircraft
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * adsb.fi open data API (primary source). Free for non-commercial use, about 1 request per second.
 * https://github.com/adsbfi/opendata
 */
interface AdsbFiApi {
    @GET("api/v2/lat/{lat}/lon/{lon}/dist/{radius}")
    suspend fun point(
        @Path("lat") lat: Double,
        @Path("lon") lon: Double,
        @Path("radius") radiusNm: Int,
    ): PointResponse

    companion object {
        const val BASE_URL = "https://opendata.adsb.fi/"
    }
}

/** adsb.lol API (backup source). Same readsb data format. https://api.adsb.lol/docs */
interface AdsbLolApi {
    @GET("v2/point/{lat}/{lon}/{radius}")
    suspend fun point(
        @Path("lat") lat: Double,
        @Path("lon") lon: Double,
        @Path("radius") radiusNm: Int,
    ): PointResponse

    /** R17: origin and destination airports by callsign (crowd-sourced route database). */
    @POST("api/0/routeset")
    suspend fun routeset(@Body body: RouteSetRequest): List<RouteDto>

    companion object {
        const val BASE_URL = "https://api.adsb.lol/"
    }
}

/** adsb.lol calls the list "ac"; adsb.fi calls it "aircraft". */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class PointResponse(
    @JsonNames("aircraft") val ac: List<AircraftDto> = emptyList(),
)

@Serializable
data class AircraftDto(
    val hex: String,
    val flight: String? = null,
    @SerialName("r") val registration: String? = null,
    @SerialName("t") val typeCode: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
    /** Barometric altitude in feet, or the string "ground". */
    @SerialName("alt_baro") val altBaro: JsonElement? = null,
    @SerialName("gs") val groundSpeedKt: Double? = null,
    val track: Double? = null,
    /** Bit 0 set means military. */
    val dbFlags: Int? = null,
) {
    fun toAircraft(): Aircraft? {
        val la = lat ?: return null
        val lo = lon ?: return null
        val alt = altBaro as? JsonPrimitive
        val onGround = alt?.isString == true && alt.content.equals("ground", ignoreCase = true)
        return Aircraft(
            hex = hex.trim().lowercase().removePrefix("~"),
            callsign = flight?.trim()?.takeIf { it.isNotEmpty() },
            registration = registration?.trim()?.takeIf { it.isNotEmpty() },
            typeCode = typeCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() },
            lat = la,
            lon = lo,
            altitudeFt = if (onGround) 0 else alt?.intOrNull,
            onGround = onGround,
            speedKt = groundSpeedKt,
            headingDeg = track,
            isMilitary = (dbFlags ?: 0) and 1 == 1,
        )
    }
}

/** R17: request body for adsb.lol's routeset; lat/lng let it pick the plausible leg. */
@Serializable
data class RouteSetRequest(val planes: List<RoutePlane>)

@Serializable
data class RoutePlane(val callsign: String, val lat: Double, val lng: Double)

/** R17: one route answer. Fields are optional because the database is crowd-sourced. */
@Serializable
data class RouteDto(
    val callsign: String? = null,
    @SerialName("_airport_codes_iata") val iataCodes: String? = null,
    @SerialName("airport_codes") val icaoCodes: String? = null,
    @SerialName("_airports") val airports: List<RouteAirportDto> = emptyList(),
    /** true/false or 1/0 depending on the API version. */
    val plausible: JsonElement? = null,
) {
    val isPlausible: Boolean
        get() = (plausible as? JsonPrimitive)?.let { p ->
            p.content.equals("true", ignoreCase = true) || (p.intOrNull ?: 0) > 0
        } ?: false
}

@Serializable
data class RouteAirportDto(
    val iata: String? = null,
    val icao: String? = null,
    val name: String? = null,
    val location: String? = null,
)
