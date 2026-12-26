package com.ute.skytrip

import com.ute.skytrip.model.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class SearchBookingValidationTest {
    private val refDate = LocalDate.of(2026, 12, 26)
    private val refTime = refDate.atTime(8, 0)

    private fun validPerson(name: String = "Lê Minh Đức", birth: String = "15/08/2000") =
        Person(name = name, birth = birth, gender = "Nam", nationality = "Việt Nam")

    private fun validContact() = Contact(
        name = "Lê Minh Đức",
        email = "leminhduc@skytrip.vn",
        phone = "0905123456"
    )

    // --- 1. Kiểm tra điểm đi và điểm đến ---

    @Test
    fun routeValidationRejectsBlankUnknownAndSameAirports() {
        assertNull(routeError("DAD", "HAN"))
        assertNull(routeError("dad", "han"))

        assertNotNull(routeError("", "HAN"))
        assertNotNull(routeError("DAD", "   "))
        assertNotNull(routeError("XXX", "HAN"))
        assertNotNull(routeError("DAD", "ZZZ"))
        assertEquals("Điểm đến phải khác điểm đi.", routeError("DAD", "DAD"))
        assertEquals("Điểm đến phải khác điểm đi.", routeError("dad", "DAD"))
    }

    @Test
    fun searchValidatesRoutesAcrossOneWayRoundTripAndMultiCity() {
        val depart = refDate.plusDays(3).toString()
        val secondDay = refDate.plusDays(6).toString()

        val sameOneWay = Search(
            kind = TripKind.ONE_WAY,
            outbound = Leg("DAD", "DAD", depart)
        )
        assertTrue(sameOneWay.errors(refDate).containsKey("route0"))
        assertTrue(Catalog.flights(sameOneWay.outbound, refTime).isEmpty())

        val unknownOrigin = Search(
            kind = TripKind.RETURN,
            outbound = Leg("ABC", "HAN", depart),
            returnDate = secondDay
        )
        val unknownErrors = unknownOrigin.errors(refDate)
        assertTrue(unknownErrors.containsKey("route0"))
        assertTrue(unknownErrors.containsKey("route1"))

        val invalidMultiSecondLeg = Search(
            kind = TripKind.MULTI,
            outbound = Leg("DAD", "HAN", depart),
            second = Leg("SGN", "SGN", secondDay)
        )
        val multiErrors = invalidMultiSecondLeg.errors(refDate)
        assertFalse(multiErrors.containsKey("route0"))
        assertTrue(multiErrors.containsKey("route1"))
    }

    // --- 2. Kiểm tra ngày bay ---

    @Test
    fun flightDateValidationChecksFormatPastAndAdvanceLimit() {
        assertNull(flightDateError(refDate.toString(), refDate))
        assertNull(flightDateError(refDate.plusDays(1).toString(), refDate))
        assertNull(flightDateError(refDate.plusDays(MAX_BOOKING_ADVANCE_DAYS).toString(), refDate))

        assertNotNull(flightDateError("", refDate))
        assertNotNull(flightDateError("26/12/2026", refDate))
        assertNotNull(flightDateError("2026-02-30", refDate))
        assertNotNull(flightDateError(refDate.minusDays(1).toString(), refDate))
        assertNotNull(flightDateError(refDate.plusDays(MAX_BOOKING_ADVANCE_DAYS + 1).toString(), refDate))
    }

    @Test
    fun searchRejectsInvalidOrOutOfOrderDatesWithoutCrashing() {
        val day = refDate.plusDays(5)

        val malformed = Search(outbound = Leg("DAD", "HAN", "2026-02-30"))
        assertTrue(malformed.errors(refDate).containsKey("date0"))
        assertTrue(Catalog.flights(malformed.outbound, refTime).isEmpty())

        val pastDate = Search(outbound = Leg("DAD", "HAN", refDate.minusDays(2).toString()))
        assertTrue(pastDate.errors(refDate).containsKey("date0"))

        val tooFarDate = Search(outbound = Leg("DAD", "HAN", refDate.plusDays(400).toString()))
        assertTrue(tooFarDate.errors(refDate).containsKey("date0"))

        val earlierReturn = Search(
            kind = TripKind.RETURN,
            outbound = Leg("DAD", "HAN", day.toString()),
            returnDate = day.minusDays(1).toString()
        )
        assertTrue(earlierReturn.errors(refDate).containsKey("date1"))

        val earlierSecondLeg = Search(
            kind = TripKind.MULTI,
            outbound = Leg("DAD", "HAN", day.toString()),
            second = Leg("HAN", "SGN", day.minusDays(2).toString())
        )
        assertTrue(earlierSecondLeg.errors(refDate).containsKey("date1"))
    }

    // --- 3. Kiểm tra số hành khách ---

    @Test
    fun passengerCountValidationEnforcesAdultsInfantsNonNegativeAndMaxLimit() {
        assertTrue(passengerCountErrors(1, 0, 0).isEmpty())
        assertTrue(passengerCountErrors(2, 2, 2).isEmpty())
        assertTrue(passengerCountErrors(6, 0, 0).isEmpty())
        assertTrue(passengerCountErrors(1, 5, 0).isEmpty())

        assertTrue(passengerCountErrors(0, 0, 0).containsKey("adults"))
        assertTrue(passengerCountErrors(0, 2, 0).containsKey("adults"))
        assertTrue(passengerCountErrors(-1, 0, 0).containsKey("adults"))
        assertTrue(passengerCountErrors(1, -1, 0).containsKey("children"))
        assertTrue(passengerCountErrors(1, 0, -1).containsKey("infants"))
        assertTrue(passengerCountErrors(1, 0, 2).containsKey("infants"))
        assertTrue(passengerCountErrors(2, 1, 3).containsKey("infants"))
        assertTrue(passengerCountErrors(4, 3, 0).containsKey("people"))
        assertTrue(passengerCountErrors(3, 2, 2).containsKey("people"))
        assertTrue(passengerCountErrors(Int.MAX_VALUE, 1, 0).containsKey("people"))

        val invalidNegativeSearch = Search(
            outbound = Leg("DAD", "HAN", refDate.plusDays(2).toString()),
            adults = -1,
            children = -2,
            infants = -1
        )
        assertTrue(invalidNegativeSearch.people.isEmpty())
        assertTrue(invalidNegativeSearch.errors(refDate).containsKey("people"))
    }

    // --- 4. Kiểm tra đặt vé ---

    @Test
    fun bookingValidationAcceptsValidOneWayAndRoundTripDrafts() {
        val departDay = refDate.plusDays(5)
        val returnDay = refDate.plusDays(8)
        val search = Search(
            kind = TripKind.RETURN,
            outbound = Leg("DAD", "HAN", departDay.toString()),
            returnDate = returnDay.toString(),
            adults = 1,
            children = 1,
            infants = 1
        )
        val outFlight = Catalog.flights(search.legs[0], refTime).first()
        val backFlight = Catalog.flights(search.legs[1], refTime).first()
        val selections = listOf(
            Selection(outFlight, Fare.STANDARD, listOf("", "", ""), listOf(0, 0, 0)),
            Selection(backFlight, Fare.STANDARD, listOf("", "", ""), listOf(0, 0, 0))
        )
        val people = listOf(
            validPerson("Lê Minh Đức", "15/08/2000"),
            validPerson("Lê Minh Anh", "10/05/2018"),
            validPerson("Lê Bảo An", "10/05/2025")
        )
        val draft = Draft(
            key = "booking-valid-1",
            search = search,
            selected = selections,
            people = people,
            contact = validContact(),
            accepted = true
        )
        assertTrue(bookingErrors(draft, requireAccepted = true, referenceDate = refDate, referenceTime = refTime).isEmpty())
    }

    @Test
    fun bookingValidationRejectsMismatchedRouteDateDepartedAndShortConnection() {
        val day = refDate.plusDays(4)
        val search = Search(
            kind = TripKind.RETURN,
            outbound = Leg("DAD", "HAN", day.toString()),
            returnDate = day.toString(),
            adults = 1
        )
        val outFlights = Catalog.flights(search.legs[0], refTime)
        val backFlights = Catalog.flights(search.legs[1], refTime)
        val lateOut = outFlights.maxBy { it.takeoff }
        val earlyBack = backFlights.minBy { it.takeoff }

        val shortConnectionDraft = Draft(
            key = "booking-conn",
            search = search,
            selected = listOf(
                Selection(lateOut, Fare.SAVER, listOf(""), listOf(0)),
                Selection(earlyBack, Fare.SAVER, listOf(""), listOf(0))
            ),
            people = listOf(validPerson()),
            contact = validContact(),
            accepted = true
        )
        val connErrors = bookingErrors(shortConnectionDraft, referenceDate = refDate, referenceTime = refTime)
        assertTrue(connErrors.containsKey("flight1"))

        val wrongRouteFlight = Catalog.flights(Leg("SGN", "HAN", day.toString()), refTime).first()
        val oneWaySearch = Search(outbound = Leg("DAD", "HAN", day.toString()))
        val wrongRouteDraft = Draft(
            key = "booking-route",
            search = oneWaySearch,
            selected = listOf(Selection(wrongRouteFlight, Fare.SAVER, listOf(""), listOf(0))),
            people = listOf(validPerson()),
            contact = validContact(),
            accepted = true
        )
        assertTrue(bookingErrors(wrongRouteDraft, referenceDate = refDate, referenceTime = refTime).containsKey("flight0"))

        val validOutFlight = outFlights.first()
        val departedDraft = Draft(
            key = "booking-departed",
            search = oneWaySearch,
            selected = listOf(Selection(validOutFlight, Fare.SAVER, listOf(""), listOf(0))),
            people = listOf(validPerson()),
            contact = validContact(),
            accepted = true
        )
        val afterDeparture = validOutFlight.takeoff.plusMinutes(1)
        assertTrue(bookingErrors(departedDraft, referenceDate = refDate, referenceTime = afterDeparture).containsKey("flight0"))
    }

    @Test
    fun bookingValidationRejectsSeatShortagePassengerMismatchDuplicatesAndUnacceptedTerms() {
        val day = refDate.plusDays(6)
        val search = Search(
            outbound = Leg("DAD", "HAN", day.toString()),
            adults = 2,
            children = 0,
            infants = 1
        )
        val flight = Catalog.flights(search.outbound, refTime).first()
        val selection = Selection(flight, Fare.SAVER, listOf("", "", ""), listOf(0, 0, 0))
        val validPeople = listOf(
            validPerson("Lê Minh Đức", "15/08/2000"),
            validPerson("Nguyễn Văn Bình", "20/03/1998"),
            validPerson("Lê Gia Hân", "10/06/2025")
        )
        val baseDraft = Draft(
            key = "booking-checks",
            search = search,
            selected = listOf(selection),
            people = validPeople,
            contact = validContact(),
            accepted = true
        )

        // Not enough seats for 2 seated passengers (only 1 free seat left)
        val freeSeats = cabinSeats(Fare.SAVER) - blockedSeats(flight, Fare.SAVER)
        val almostFullOccupied = freeSeats.drop(1).toSet()
        val seatError = bookingErrors(
            baseDraft,
            referenceDate = refDate,
            referenceTime = refTime,
            occupiedSeatsByFlightKey = mapOf(flight.key to almostFullOccupied)
        )
        assertTrue(seatError.containsKey("seat"))

        // Exactly 2 free seats is enough for 2 adults + 1 infant on lap
        val exactOccupied = freeSeats.drop(2).toSet()
        assertTrue(
            bookingErrors(
                baseDraft,
                referenceDate = refDate,
                referenceTime = refTime,
                occupiedSeatsByFlightKey = mapOf(flight.key to exactOccupied)
            ).isEmpty()
        )

        // Missing passenger profile compared to search count
        val wrongPeopleCount = baseDraft.copy(people = validPeople.take(2))
        assertTrue(bookingErrors(wrongPeopleCount, referenceDate = refDate, referenceTime = refTime).containsKey("people"))

        // Duplicate passenger in same booking
        val duplicatePeople = baseDraft.copy(people = listOf(validPeople[0], validPeople[0], validPeople[2]))
        assertTrue(bookingErrors(duplicatePeople, referenceDate = refDate, referenceTime = refTime).containsKey("person1"))

        // Unaccepted terms
        val unaccepted = baseDraft.copy(accepted = false)
        assertTrue(bookingErrors(unaccepted, requireAccepted = true, referenceDate = refDate, referenceTime = refTime).containsKey("terms"))
        assertTrue(bookingErrors(unaccepted, requireAccepted = false, referenceDate = refDate, referenceTime = refTime).isEmpty())
    }
}
