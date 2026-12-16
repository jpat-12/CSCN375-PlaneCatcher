package com.planecatcher.core.events

import com.planecatcher.core.geo.Geo
import com.planecatcher.core.model.GeoPoint
import java.time.LocalDate
import java.time.Month

/**
 * R13: well-known yearly airshows and when they usually happen. Exact dates change every year,
 * so the app shows "usually in <month>" and links to a search for this year's dates.
 */
data class Airshow(val name: String, val place: String, val location: GeoPoint, val usualMonth: Month, val timing: String)

data class NearbyAirshow(val show: Airshow, val distanceMiles: Double, val nextMonthStart: LocalDate)

object Airshows {
    val all = listOf(
        Airshow("EAA AirVenture Oshkosh", "Oshkosh, WI", GeoPoint(43.9844, -88.5570), Month.JULY, "late July"),
        Airshow("SUN 'n FUN Aerospace Expo", "Lakeland, FL", GeoPoint(27.9889, -82.0186), Month.APRIL, "spring"),
        Airshow("NAS Oceana Air Show", "Virginia Beach, VA", GeoPoint(36.8207, -76.0335), Month.SEPTEMBER, "September"),
        Airshow("Culpeper Air Fest", "Culpeper, VA", GeoPoint(38.5266, -77.8589), Month.OCTOBER, "October"),
        Airshow("Chicago Air and Water Show", "Chicago, IL", GeoPoint(41.9170, -87.6280), Month.AUGUST, "August"),
        Airshow("Cleveland National Air Show", "Cleveland, OH", GeoPoint(41.5175, -81.6836), Month.SEPTEMBER, "Labor Day weekend"),
        Airshow("Dayton Air Show", "Dayton, OH", GeoPoint(39.9024, -84.2194), Month.JUNE, "June"),
        Airshow("Thunder Over Louisville", "Louisville, KY", GeoPoint(38.2600, -85.7500), Month.APRIL, "April"),
        Airshow("Bethpage Air Show at Jones Beach", "Wantagh, NY", GeoPoint(40.5960, -73.5100), Month.MAY, "Memorial Day weekend"),
        Airshow("Wings Over Houston", "Houston, TX", GeoPoint(29.6073, -95.1588), Month.OCTOBER, "October"),
        Airshow("MCAS Miramar Air Show", "San Diego, CA", GeoPoint(32.8684, -117.1428), Month.SEPTEMBER, "early autumn"),
        Airshow("San Francisco Fleet Week", "San Francisco, CA", GeoPoint(37.8080, -122.4177), Month.OCTOBER, "October"),
        Airshow("Abbotsford International Airshow", "Abbotsford, BC", GeoPoint(49.0253, -122.3608), Month.AUGUST, "August"),
        Airshow("Canadian International Air Show", "Toronto, ON", GeoPoint(43.6330, -79.4200), Month.SEPTEMBER, "Labour Day weekend"),
        Airshow("Royal International Air Tattoo", "Fairford, UK", GeoPoint(51.6822, -1.7900), Month.JULY, "July"),
    )

    /** Shows within [maxMiles] of [center], soonest first, then nearest. */
    fun nearby(center: GeoPoint, today: LocalDate, maxMiles: Double = 400.0): List<NearbyAirshow> =
        all.map { s ->
            val thisYear = LocalDate.of(today.year, s.usualMonth, 1)
            // Still "upcoming" during its usual month.
            val next = if (today.month.value > s.usualMonth.value) thisYear.plusYears(1) else thisYear
            NearbyAirshow(s, Geo.distanceMiles(center, s.location), next)
        }
            .filter { it.distanceMiles <= maxMiles }
            .sortedWith(compareBy<NearbyAirshow> { it.nextMonthStart }.thenBy { it.distanceMiles })
}
