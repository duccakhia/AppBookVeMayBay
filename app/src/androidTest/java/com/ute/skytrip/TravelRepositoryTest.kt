package com.ute.skytrip

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ute.skytrip.data.Booking
import com.ute.skytrip.data.SkyException
import com.ute.skytrip.data.SkyRepository
import com.ute.skytrip.model.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class TravelRepositoryTest {
    private val context: Context by lazy {
        val testStorage = ApplicationProvider.getApplicationContext<Context>().createDeviceProtectedStorageContext()
        object : ContextWrapper(testStorage) {
            override fun getApplicationContext(): Context = this
        }
    }

    @Test fun bookingRoundTripIsIdempotentAndPersistsAcrossRepoReopen() = runBlocking {
        val repo = SkyRepository(context)
        repo.seedDemo()
        val suffix = UUID.randomUUID().toString().take(8)
        val email = "test-$suffix@skytrip.vn"
        val contact = Contact("Nguyễn Kiểm Thử", email, "091" + System.currentTimeMillis().toString().takeLast(7))
        val password = "SkyTrip-2026"
        repo.register(contact, password, SkyRepository.DEMO_OTP)
        val owner = repo.preferences.accountId.first { it > 0 }
        repo.preferences.signOut()
        repo.signIn(email, password)
        assertEquals(owner, repo.preferences.accountId.first())
        val person = Person(contact.name, "01/01/1990", "Nam")
        repo.savePassenger(owner, 0, person)
        val saved = repo.passengers(owner).first().single()
        repo.savePassenger(owner, saved.id, person.copy(name = "Nguyễn Văn Kiểm Thử"))
        assertEquals("Nguyễn Văn Kiểm Thử", repo.getPassenger(owner, saved.id)?.name)

        val first = today().plusDays(10)
        val search = Search(kind = TripKind.RETURN, outbound = Leg("DAD", "HAN", first.toString()), returnDate = first.plusDays(4).toString())
        val selections = search.legs.map { leg ->
            val flight = Catalog.flights(leg).first()
            val seat = (cabinSeats(Fare.SAVER) - blockedSeats(flight, Fare.SAVER) - repo.occupied(flight))
                .first { Pricing.seatFee(it, Fare.SAVER) > 0L }
            Selection(flight, Fare.SAVER, listOf(seat), listOf(20))
        }
        val request = Draft(UUID.randomUUID().toString(), search, selections, listOf(person), contact,
            "BAYTHU2024", accepted = true)
        val expected = Pricing.quote(selections, search.people, request.coupon)
        val (a, b) = coroutineScope {
            val firstCall = async { repo.confirm(owner, request) }
            val repeated = async { repo.confirm(owner, request) }
            firstCall.await() to repeated.await()
        }
        assertEquals(a.code, b.code)
        val reopened = SkyRepository(context)
        val savedOrder = requireNotNull(reopened.booking(owner, a.code).first())
        val ticket = reopened.decode(savedOrder)
        assertEquals(search.legs, ticket.selections.map { it.flight.leg })
        assertEquals(expected, ticket.price)
        assertEquals(person, ticket.people.single())
        assertEquals(selections.first().seats, ticket.selections.first().seats)
        assertEquals(1, reopened.bookings(owner).first().size)

        val conflict = runCatching { reopened.confirm(owner, request.copy(key = UUID.randomUUID().toString())) }.exceptionOrNull()
        assertEquals("seat", (conflict as? SkyException)?.field)
        reopened.cancel(owner, a.code, "Kiểm thử")
        assertEquals(Booking.CANCELLED, reopened.booking(owner, a.code).first()?.status)
        assertTrue(selections.first().seats.none { it in reopened.occupied(selections.first().flight) })
        reopened.deletePassenger(owner, saved.id)
        assertTrue(reopened.passengers(owner).first().isEmpty())
        reopened.preferences.signOut()
    }

    @Test fun demoCheckInUsesOrderAndCannotDuplicateState() = runBlocking {
        val repo = SkyRepository(context)
        repo.seedDemo()
        repo.signIn(SkyRepository.DEMO_EMAIL, SkyRepository.DEMO_PASSWORD)
        val owner = repo.preferences.accountId.first { it > 0 }
        val row = requireNotNull(repo.booking(owner, "SK789VN").first())
        val payload = repo.decode(row)
        if (repo.checkInOpen(payload.selections.first().flight) || 0 in payload.checkedIn) {
            repo.checkIn(owner, row.code, 0)
            repo.checkIn(owner, row.code, 0)
            val revised = repo.decode(requireNotNull(repo.booking(owner, row.code).first()))
            assertEquals(listOf(0), revised.checkedIn)
            assertEquals(payload.people, revised.people)
            assertEquals(payload.selections, revised.selections)
        } else assertTrue(runCatching { repo.checkIn(owner, row.code, 0) }.exceptionOrNull() is SkyException)
        repo.preferences.signOut()
    }

    @Test fun changeAndRefundUseCurrentFlightAndPaidAmount() = runBlocking {
        val repo = SkyRepository(context)
        repo.seedDemo()
        repo.signIn(SkyRepository.DEMO_EMAIL, SkyRepository.DEMO_PASSWORD)
        val owner = repo.preferences.accountId.first { it > 0 }
        val leg = Leg("SGN", "HAN", today().plusDays(30).toString())
        val first = Catalog.flights(leg).first()
        val search = Search(outbound = leg)
        val draft = Draft(UUID.randomUUID().toString(), search,
            listOf(Selection(first, Fare.STANDARD, listOf(""), listOf(0))),
            listOf(Person("Nguyễn Văn An", "15/08/1990", "Nam")),
            Contact("Nguyễn Văn An", SkyRepository.DEMO_EMAIL, SkyRepository.DEMO_PHONE), accepted = true)
        val booking = repo.confirm(owner, draft)
        val original = repo.decode(booking)
        val alternative = repo.changeChoices(original, 0).first()
        val (_, charge) = repo.changePrice(original, 0, alternative)
        repo.changeFlight(owner, booking.code, 0, alternative)
        val updated = repo.decode(requireNotNull(repo.booking(owner, booking.code).first()))
        assertEquals(alternative.key, updated.selections.single().flight.key)
        assertEquals(original.price.total + charge, updated.price.total)
        repo.addBaggage(owner, booking.code, 0, 0, 20)
        val withBag = repo.decode(requireNotNull(repo.booking(owner, booking.code).first()))
        assertEquals(20, withBag.selections.single().bags.single())
        assertEquals(updated.price.total + 240_000L, withBag.price.total)
        assertEquals(withBag.price.total - 500_000L, repo.refundAmount(withBag))
        repo.refund(owner, booking.code, "Kiểm thử")
        val refunded = requireNotNull(repo.booking(owner, booking.code).first())
        assertEquals(Booking.REFUNDED, refunded.status)
        assertFalse(repo.canManage(refunded, repo.decode(refunded)))
        repo.preferences.signOut()
    }
}
