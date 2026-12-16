package com.planecatcher.core

import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.model.Tier
import com.planecatcher.core.tier.TierTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** R39: types seen on the phone that showed only a code. */
class CatalogTest {
    @Test
    fun reported_types_have_names() {
        assertEquals("Boeing 717-200", AircraftCatalog.lookup("B712")?.fullName)
        assertEquals("Embraer Praetor 500", AircraftCatalog.lookup("e550")?.fullName)
        assertEquals("Cirrus SR20", AircraftCatalog.lookup("SR20")?.fullName)
    }

    @Test
    fun bizjet_is_no_longer_common() {
        assertEquals(Tier.RARE, TierTable.categoryOnly.classify("E550", false))
    }

    @Test
    fun codes_are_unique() {
        val dupes = AircraftCatalog.all.groupBy { it.code }.filterValues { it.size > 1 }.keys
        assertEquals(emptySet<String>(), dupes)
        assertNotNull(AircraftCatalog.lookup("B52"))
    }
}
