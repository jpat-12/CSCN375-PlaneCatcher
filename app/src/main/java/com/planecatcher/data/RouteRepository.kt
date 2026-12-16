package com.planecatcher.data

import android.util.LruCache
import com.planecatcher.core.model.Aircraft
import com.planecatcher.data.remote.AdsbLolApi
import com.planecatcher.data.remote.RouteAirportDto
import com.planecatcher.data.remote.RouteDto
import com.planecatcher.data.remote.RoutePlane
import com.planecatcher.data.remote.RouteSetRequest
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/** R17: an airport as shown on screen, e.g. code "ATL" and city "Atlanta". */
data class RouteAirport(val code: String, val city: String?)

/** R17: where a flight is coming from and going to. [confirmed] is false when the route doesn't fit the plane's position. */
data class FlightRoute(val from: RouteAirport, val to: RouteAirport, val confirmed: Boolean) {
    val label: String get() = "${from.text} → ${to.text}"
    private val RouteAirport.text get() = if (city.isNullOrBlank()) code else "$code $city"
}

/** R17: looks up flight routes by callsign with an in-memory cache (including "no route"). */
@Singleton
class RouteRepository @Inject constructor(private val api: AdsbLolApi) {
    private object None
    private val cache = LruCache<String, Any>(300)

    fun cached(callsign: String?): FlightRoute? = callsign?.trim()?.uppercase()?.let { cache.get(it) as? FlightRoute }

    suspend fun routeFor(aircraft: Aircraft): FlightRoute? {
        val callsign = aircraft.callsign?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        when (val hit = cache.get(callsign)) {
            is FlightRoute -> return hit
            None -> return null
        }
        return try {
            val pos = aircraft.position
            val dto = api.routeset(RouteSetRequest(listOf(RoutePlane(callsign, pos.lat, pos.lon))))
                .firstOrNull { it.callsign.equals(callsign, ignoreCase = true) }
            val route = dto?.toRoute()
            cache.put(callsign, route ?: None)
            route
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // Don't cache failures; a later attempt may succeed.
        }
    }
}

private fun RouteDto.toRoute(): FlightRoute? {
    val codes = (iataCodes ?: icaoCodes)?.split('-')?.filter { it.isNotBlank() }.orEmpty()
    val ends: List<RouteAirport> = when {
        airports.size >= 2 -> listOf(airports.first().toAirport(), airports.last().toAirport())
        codes.size >= 2 -> listOf(RouteAirport(codes.first(), null), RouteAirport(codes.last(), null))
        else -> return null
    }
    if (ends.any { it.code.isBlank() || it.code == "unknown" }) return null
    return FlightRoute(ends[0], ends[1], isPlausible)
}

private fun RouteAirportDto.toAirport() = RouteAirport(
    code = iata?.takeIf { it.isNotBlank() } ?: icao.orEmpty(),
    city = location?.takeIf { it.isNotBlank() } ?: name,
)
