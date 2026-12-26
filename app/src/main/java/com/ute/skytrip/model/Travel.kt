package com.ute.skytrip.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.text.Normalizer
import java.util.Locale
import kotlin.math.absoluteValue

val vietnamZone: ZoneId = ZoneId.of("Asia/Ho_Chi_Minh")
fun today(): LocalDate = LocalDate.now(vietnamZone)
fun now(): LocalDateTime = LocalDateTime.now(vietnamZone)
fun Long.vnd(): String = "%,d ₫".format(Locale.GERMANY, this)
fun LocalDate.shortDate(): String = format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
fun String.date(): LocalDate = LocalDate.parse(this)
fun String.dateLabel(): String = date().shortDate()

data class Airport(val code: String, val city: String, val name: String, val country: String = "VN") {
    val label: String get() = "$city ($code)"
}

data class Leg(val from: String, val to: String, val date: String) {
    val route: String get() = "${Catalog.airport(from).city} → ${Catalog.airport(to).city}"
}

enum class TripKind(val label: String) { ONE_WAY("Một chiều"), RETURN("Khứ hồi"), MULTI("Nhiều chặng") }
enum class Cabin(val label: String) { ECONOMY("Phổ thông"), BUSINESS("Thương gia") }

data class Search(
    val kind: TripKind = TripKind.ONE_WAY,
    val outbound: Leg = Leg("DAD", "HAN", today().plusDays(1).toString()),
    val second: Leg = Leg("HAN", "SGN", today().plusDays(4).toString()),
    val returnDate: String = today().plusDays(4).toString(),
    val adults: Int = 1,
    val children: Int = 0,
    val infants: Int = 0,
    val cabin: Cabin = Cabin.ECONOMY
) {
    val count get() = adults + children + infants
    val people get() = List(adults) { "Người lớn" } + List(children) { "Trẻ em" } + List(infants) { "Em bé" }
    val legs: List<Leg> get() = when (kind) {
        TripKind.ONE_WAY -> listOf(outbound)
        TripKind.RETURN -> listOf(outbound, Leg(outbound.to, outbound.from, returnDate))
        TripKind.MULTI -> listOf(outbound, second)
    }
    fun errors(): Map<String, String> = buildMap {
        legs.forEachIndexed { index, leg ->
            if (leg.from == leg.to) put("route$index", "Điểm đến phải khác điểm đi.")
            if (leg.date.date() < today()) put("date$index", "Chọn ngày từ hôm nay trở đi.")
        }
        if (legs.size > 1 && legs[1].date.date() < legs[0].date.date()) {
            put("date1", "Ngày chặng sau phải từ ngày đi trở đi.")
        }
        if (adults !in 1..6 || children < 0 || infants !in 0..adults || count !in 1..6) {
            put("people", "Chọn 1–6 khách, ít nhất 1 người lớn và tối đa 1 em bé mỗi người lớn.")
        }
    }
}

data class Airline(val code: String, val name: String, val aircraft: String, val carryOnKg: Int)

object Catalog {
    private val baseAirports = listOf(
        Airport("DAD", "Đà Nẵng", "Sân bay Quốc tế Đà Nẵng"),
        Airport("HAN", "Hà Nội", "Sân bay Quốc tế Nội Bài"),
        Airport("SGN", "TP. Hồ Chí Minh", "Sân bay Quốc tế Tân Sơn Nhất"),
        Airport("PQC", "Phú Quốc", "Sân bay Quốc tế Phú Quốc"),
        Airport("CXR", "Nha Trang", "Sân bay Quốc tế Cam Ranh"),
        Airport("BKK", "Bangkok", "Sân bay Quốc tế Suvarnabhumi", "TH"),
        Airport("SIN", "Singapore", "Sân bay Quốc tế Changi", "SG")
    )
    private val baseAirlines = listOf(
        Airline("VN", "Vietnam Airlines", "Airbus A321", 12),
        Airline("VJ", "Vietjet Air", "Airbus A320", 7),
        Airline("QH", "Bamboo Airways", "Airbus A321", 7)
    )

    @Volatile private var managedAirports: List<Airport> = emptyList()
    @Volatile private var managedAirlines: List<Airline> = emptyList()
    val airports: List<Airport> get() = (baseAirports + managedAirports).distinctBy { it.code }
    val airlines: List<Airline> get() = (baseAirlines + managedAirlines).distinctBy { it.code }
    fun replaceManagedCatalog(airports: List<Airport>, airlines: List<Airline>) {
        managedAirports = airports.filter { row -> baseAirports.none { it.code == row.code } }
        managedAirlines = airlines.filter { row -> baseAirlines.none { it.code == row.code } }
    }

    fun airport(code: String) = airports.firstOrNull { it.code == code } ?: Airport(code, code, code)
    fun airline(code: String) = airlines.firstOrNull { it.code == code } ?: Airline(code, code, "Aircraft", 7)
    fun domestic(leg: Leg) = airport(leg.from).country == "VN" && airport(leg.to).country == "VN"

    fun flights(leg: Leg, after: LocalDateTime? = now()): List<Flight> {
        if (!domestic(leg) && listOf(leg.from, leg.to).none { it in listOf("HAN", "SGN", "DAD") }) return emptyList()
        val routeOffset = if (leg.from == "DAD" && leg.to == "HAN") 0 else
            (leg.from + leg.to).hashCode().absoluteValue % 60 + 1
        val intl = !domestic(leg)
        val weekdayCharge = when (leg.date.date().dayOfWeek.value) {
            5, 7 -> 170_000L
            6 -> 90_000L
            else -> (leg.date.date().dayOfMonth % 4) * 25_000L
        }
        val schedules = listOf(
            Schedule("VN", 168, 375, 80, 1_250_000, 0),
            Schedule("VJ", 512, 510, 85, 1_050_000, 0),
            Schedule("QH", 104, 880, 80, 1_320_000, 0),
            Schedule("VN", 174, 1150, 80, 1_490_000, 0),
            Schedule("VJ", 558, 590, 175, 920_000, 1)
        )
        return schedules.filter { !intl || it.airline != "QH" }.map { slot ->
            val day = leg.date.date()
            val departure = day.atStartOfDay().plusMinutes((slot.minute + routeOffset % 28).toLong())
            val duration = slot.duration + routeOffset % 20 + if (intl) 75 else 0
            Flight(
                leg, slot.airline, "${slot.airline} ${slot.number + routeOffset}", departure.toString(),
                departure.plusMinutes(duration.toLong()).toString(), duration, slot.stops,
                slot.price + weekdayCharge + if (intl) 1_950_000 else routeOffset * 2_000L,
                if (intl) "T2" else "T1", "0${slot.number % 7 + 1}"
            )
        }.filter { after == null || it.takeoff.isAfter(after) }
    }

    private data class Schedule(val airline: String, val number: Int, val minute: Int, val duration: Int, val price: Long, val stops: Int)
}

data class Flight(
    val leg: Leg,
    val airlineCode: String,
    val number: String,
    val departure: String,
    val arrival: String,
    val minutes: Int,
    val stops: Int,
    val nominalPrice: Long,
    val terminal: String,
    val gate: String
) {
    val airline get() = Catalog.airline(airlineCode)
    val key get() = "${leg.from}-${leg.to}-${leg.date}-$number"
    val takeoff: LocalDateTime get() = LocalDateTime.parse(departure)
    val landing: LocalDateTime get() = LocalDateTime.parse(arrival)
    val depTime get() = takeoff.format(clock)
    val arrTime get() = landing.format(clock) + if (landing.toLocalDate() != takeoff.toLocalDate()) " +1" else ""
    val boardTime get() = takeoff.minusMinutes(40).format(clock)
    val duration get() = "${minutes / 60}g ${minutes % 60}p"
    val stopLabel get() = if (stops == 0) "Bay thẳng" else "$stops điểm dừng"

    private companion object {
        val clock: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

private fun String.searchText(): String = Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "")
    .replace('đ', 'd')
    .trim()
    .replace(Regex("\\s+"), " ")

fun Flight.matchesSearch(query: String): Boolean {
    val term = query.searchText()
    if (term.isEmpty()) return true
    val destination = Catalog.airport(leg.to)
    val destinationText = "${destination.city} ${destination.code} ${destination.name}".searchText()
    val compactTerm = term.filter { it.isLetterOrDigit() }
    val compactNumber = number.searchText().filter { it.isLetterOrDigit() }
    return destinationText.contains(term) || (compactTerm.isNotEmpty() && compactNumber.contains(compactTerm))
}

enum class Fare(
    val label: String, val shortLabel: String, val extra: Long, val checkedKg: Int,
    val changeFee: Long, val refundFee: Long?
) {
    SAVER("Phổ thông Tiết kiệm", "Eco Saver", 0, 0, 360_000, null),
    STANDARD("Phổ thông Tiêu chuẩn", "Eco Standard", 300_000, 23, 180_000, 500_000),
    FLEX("Phổ thông Linh hoạt", "Eco Flex", 700_000, 32, 0, 150_000),
    BUSINESS("Thương gia", "Business", 1_900_000, 40, 0, 150_000);

    companion object {
        fun forCabin(cabin: Cabin) = if (cabin == Cabin.BUSINESS) listOf(BUSINESS) else entries.dropLast(1)
    }
}

data class Person(
    val name: String = "",
    val birth: String = "",
    val gender: String = "Khác",
    val nationality: String = "Việt Nam",
    val documentType: String = "CCCD",
    val document: String = ""
)

data class Contact(val name: String = "", val email: String = "", val phone: String = "")
data class Bag(val kg: Int, val price: Long)

val bagOptions = listOf(Bag(0, 0), Bag(15, 180_000), Bag(20, 240_000), Bag(25, 320_000), Bag(30, 400_000))

data class Selection(
    val flight: Flight,
    val fare: Fare,
    val seats: List<String>,
    val bags: List<Int>
)

data class Draft(
    val key: String,
    val search: Search,
    val selected: List<Selection> = emptyList(),
    val people: List<Person> = List(search.count) { Person() },
    val contact: Contact = Contact(),
    val coupon: String = "",
    val payment: String = "Ví điện tử",
    val accepted: Boolean = false,
    val orderCode: String? = null
)

data class TicketData(
    val selections: List<Selection>,
    val people: List<Person>,
    val categories: List<String>,
    val contact: Contact,
    val coupon: String,
    val payment: String,
    val price: Price,
    val checkedIn: List<Int> = emptyList(),
    val services: List<String> = emptyList()
) {
    fun ticketNumber(pnr: String, index: Int): String =
        "738-" + (((pnr.hashCode().toLong() and 0xffffffffL) * 10 + index) % 10_000_000_000).toString().padStart(10, '0')
}

data class Price(
    val fare: Long,
    val tax: Long,
    val baggage: Long,
    val seats: Long,
    val discount: Long,
    val flightChangeAdjustment: Long = 0
) {
    val total get() = fare + tax + baggage + seats - discount + flightChangeAdjustment
}

data class Promotion(val code: String, val title: String, val description: String, val label: String)

object Pricing {
    val promotions = listOf(
        Promotion("BAYTHU2024", "Ưu đãi vé bay nội địa", "Giảm 15% tiền vé cơ bản, tối đa 250.000 ₫, cho hành trình nội địa.", "Nội địa"),
        Promotion("FLYASIA", "Khám phá châu Á cùng SkyTrip", "Giảm 300.000 ₫ cho một hành trình khứ hồi quốc tế từ 3.500.000 ₫.", "Quốc tế"),
        Promotion("SKYWELCOME", "Chuyến bay đầu tiên", "Giảm 100.000 ₫ cho đơn từ 1.000.000 ₫ trong bản demo.", "Tân thủ"),
        Promotion("VIETJETPROMO", "Ưu đãi Vietjet Air", "Giảm 100.000 ₫ cho đơn từ 1.200.000 ₫ có chuyến bay Vietjet Air.", "Nội địa")
    )

    fun seatFee(seat: String, fare: Fare): Long =
        if ((seat.startsWith("11") || seat.startsWith("12")) && fare !in listOf(Fare.FLEX, Fare.BUSINESS)) 90_000 else 0

    fun base(flight: Flight, fare: Fare): Long = flight.nominalPrice - 400_000 + fare.extra

    fun quote(selections: List<Selection>, categories: List<String>, code: String = ""): Price {
        val fare = selections.sumOf { selection ->
            val base = base(selection.flight, selection.fare)
            categories.sumOf { type -> when (type) {
                "Em bé" -> base / 10
                "Trẻ em" -> base * 3 / 4
                else -> base
            } }
        }
        val tax = selections.size * categories.sumOf { if (it == "Em bé") 100_000L else 400_000L }
        val bags = selections.sumOf { s -> s.bags.sumOf { kg -> bagOptions.first { it.kg == kg }.price } }
        val seats = selections.sumOf { s -> s.seats.sumOf { seatFee(it, s.fare) } }
        val subtotal = fare + tax + bags + seats
        val first = selections.firstOrNull()?.flight?.leg
        val last = selections.lastOrNull()?.flight?.leg
        val discount = when (code) {
            "BAYTHU2024" -> if (selections.isNotEmpty() && selections.all { Catalog.domestic(it.flight.leg) }) minOf(250_000, fare * 15 / 100) else 0
            "FLYASIA" -> if (selections.size == 2 && first != null && last != null && first.from == last.to &&
                first.to == last.from && !Catalog.domestic(first) && subtotal >= 3_500_000) 300_000 else 0
            "SKYWELCOME" -> if (subtotal >= 1_000_000) 100_000 else 0
            "VIETJETPROMO" -> if (subtotal >= 1_200_000 && selections.any { it.flight.airlineCode == "VJ" }) 100_000 else 0
            else -> 0
        }
        return Price(fare, tax, bags, seats, discount)
    }
}

fun cabinSeats(fare: Fare): List<String> {
    val rows = if (fare == Fare.BUSINESS) 1..4 else 11..20
    val columns = if (fare == Fare.BUSINESS) "ACDF" else "ABCDEF"
    return rows.flatMap { row -> columns.map { "$row$it" } }
}

fun blockedSeats(flight: Flight, fare: Fare): Set<String> = cabinSeats(fare)
    .filterIndexed { index, _ -> (index + flight.number.hashCode().absoluteValue % 9) % 9 in listOf(3, 5) }
    .toSet()
