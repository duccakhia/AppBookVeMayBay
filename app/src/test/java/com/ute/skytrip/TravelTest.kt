package com.ute.skytrip

import com.ute.skytrip.model.*
import org.junit.Assert.*
import org.junit.Test

class TravelTest {
    @Test fun flightSearchMatchesDestinationAndNumberWithoutVietnameseAccents() {
        val flight = Catalog.flights(Leg("DAD", "HAN", today().plusDays(5).toString())).first()
        assertTrue(flight.matchesSearch("Hà Nội"))
        assertTrue(flight.matchesSearch("  ha noi  "))
        assertTrue(flight.matchesSearch("HAN"))
        assertTrue(flight.matchesSearch(flight.number.lowercase().replace(" ", "")))
        assertTrue(flight.matchesSearch(""))
        assertFalse(flight.matchesSearch("Phú Quốc"))

        val danang = flight.copy(leg = flight.leg.copy(to = "DAD"))
        assertTrue(danang.matchesSearch("da nang"))
    }

    @Test fun keywordCombinesWithOtherFilters() {
        val flights = Catalog.flights(Leg("DAD", "HAN", today().plusDays(5).toString()))
        val target = flights.first { it.airlineCode == "VJ" }
        val result = FlightFilter(query = target.number.replace(" ", ""), airlines = setOf("VJ"))
            .apply(flights, Fare.SAVER)
        assertEquals(listOf(target), result)
        assertTrue(FlightFilter(query = target.number, airlines = setOf("VN")).apply(flights, Fare.SAVER).isEmpty())
        assertTrue(FlightFilter(query = "khong co").apply(flights, Fare.SAVER).isEmpty())
    }

    @Test fun roundTripUsesReversedAirportsAndRejectsEarlierReturn() {
        val day = today().plusDays(4)
        val search = Search(kind = TripKind.RETURN, outbound = Leg("DAD", "HAN", day.toString()),
            returnDate = day.minusDays(1).toString())
        assertEquals("HAN", search.legs[1].from)
        assertEquals("DAD", search.legs[1].to)
        assertTrue(search.errors().containsKey("date1"))
        assertTrue(search.copy(returnDate = day.toString()).errors().isEmpty())
    }

    @Test fun multiCityQueriesEachRouteWithItsOwnDate() {
        val day = today().plusDays(4)
        val search = Search(kind = TripKind.MULTI, outbound = Leg("DAD", "HAN", day.toString()),
            second = Leg("HAN", "SGN", day.plusDays(3).toString()))
        assertTrue(search.errors().isEmpty())
        val flights = search.legs.map { Catalog.flights(it).first() }
        assertNotEquals(flights[0].leg, flights[1].leg)
        assertTrue(flights[1].takeoff.isAfter(flights[0].landing))
    }

    @Test fun quoteAddsBagsAndSeatFeesAndCapsDiscount() {
        val flight = Catalog.flights(Leg("DAD", "HAN", today().plusDays(5).toString())).first()
        val selection = Selection(flight, Fare.SAVER, listOf("11A", "14A"), listOf(20, 0))
        val result = Pricing.quote(listOf(selection), listOf("Người lớn", "Người lớn"), "BAYTHU2024")
        assertEquals(Pricing.base(flight, Fare.SAVER) * 2, result.fare)
        assertEquals(800_000L, result.tax)
        assertEquals(240_000L, result.baggage)
        assertEquals(90_000L, result.seats)
        assertEquals(250_000L, result.discount)
        assertEquals(result.fare + 880_000L, result.total)
    }

    @Test fun filterCanReturnAnEmptyListAndSortByPrice() {
        val flights = Catalog.flights(Leg("DAD", "HAN", today().plusDays(5).toString()))
        val sorted = FlightFilter(direct = true, sort = Sort.PRICE).apply(flights, Fare.SAVER)
        assertTrue(sorted.all { it.stops == 0 })
        assertEquals(sorted.map { it.nominalPrice }.sorted(), sorted.map { it.nominalPrice })
        assertTrue(FlightFilter(maxPrice = 1).apply(flights, Fare.SAVER).isEmpty())
    }
}
