package com.ute.skytrip.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

const val MIN_ADULTS = 1
const val MAX_PASSENGERS = 6
const val MAX_BOOKING_ADVANCE_DAYS = 365L
const val MIN_CONNECTION_MINUTES = 60L

private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)
private val emailRegex = Regex("^[A-Za-z0-9+._%\\-]{1,256}@[A-Za-z0-9][A-Za-z0-9\\-]{0,64}(\\.[A-Za-z0-9][A-Za-z0-9\\-]{0,25})+$")

fun birthDate(value: String): LocalDate? = runCatching { LocalDate.parse(value.trim(), dateFormat) }.getOrNull()
fun normalizedPhone(value: String): String {
    val clean = value.filter { it.isDigit() }
    return if (value.trim().startsWith("+84")) "0" + clean.drop(2) else clean
}
fun nameError(value: String) = if (value.trim().length in 2..80 && value.any { it.isLetter() } &&
    value.all { it.isLetter() || it.isWhitespace() || it in "-.’'" }) null else "Nhập họ tên hợp lệ."
fun emailError(value: String) = if (emailRegex.matches(value.trim()) && value.length <= 150) null else "Nhập địa chỉ email hợp lệ."
fun phoneError(value: String) = if (normalizedPhone(value).matches(Regex("0[0-9]{9}"))) null else "Nhập số điện thoại Việt Nam gồm 10 chữ số."
fun passwordError(value: String) = if (value.length in 8..128 && value.any(Char::isDigit) && value.any(Char::isLetter)) null else "Dùng từ 8 đến 128 ký tự, gồm chữ và số."

fun routeError(
    from: String,
    to: String,
    supportedAirports: Set<String> = Catalog.airports.map { it.code.uppercase(Locale.ROOT) }.toSet()
): String? {
    val origin = from.trim().uppercase(Locale.ROOT)
    val destination = to.trim().uppercase(Locale.ROOT)
    return when {
        origin.isEmpty() -> "Vui lòng chọn điểm đi."
        destination.isEmpty() -> "Vui lòng chọn điểm đến."
        origin !in supportedAirports -> "Điểm đi ($origin) không hợp lệ hoặc chưa được hỗ trợ."
        destination !in supportedAirports -> "Điểm đến ($destination) không hợp lệ hoặc chưa được hỗ trợ."
        origin == destination -> "Điểm đến phải khác điểm đi."
        else -> null
    }
}

fun flightDateError(
    value: String,
    referenceDate: LocalDate = today(),
    maxAdvanceDays: Long = MAX_BOOKING_ADVANCE_DAYS
): String? {
    if (value.isBlank()) return "Vui lòng chọn ngày bay."
    val parsed = value.parseIsoDateOrNull() ?: return "Ngày bay không đúng định dạng hợp lệ."
    return when {
        parsed.isBefore(referenceDate) -> "Ngày bay phải từ hôm nay (${referenceDate.shortDate()}) trở đi."
        parsed.isAfter(referenceDate.plusDays(maxAdvanceDays)) -> "Chỉ hỗ trợ đặt chuyến trong vòng $maxAdvanceDays ngày tới."
        else -> null
    }
}

fun passengerCountErrors(adults: Int, children: Int, infants: Int): Map<String, String> = buildMap {
    if (adults < MIN_ADULTS) put("adults", "Cần ít nhất $MIN_ADULTS người lớn (từ 12 tuổi).")
    if (children < 0) put("children", "Số trẻ em không được nhỏ hơn 0.")
    if (infants < 0) put("infants", "Số em bé không được nhỏ hơn 0.")
    if (adults >= MIN_ADULTS && infants > adults) {
        put("infants", "Số em bé không được vượt quá số người lớn (tối đa $adults em bé).")
    }
    val total = adults.toLong() + children.toLong() + infants.toLong()
    if (adults >= MIN_ADULTS && children >= 0 && infants >= 0 && total !in 1L..MAX_PASSENGERS.toLong()) {
        put("people", "Tổng số hành khách phải từ 1 đến $MAX_PASSENGERS người.")
    }
}

fun passengerCountError(adults: Int, children: Int, infants: Int): String? {
    val errors = passengerCountErrors(adults, children, infants)
    return errors["adults"] ?: errors["children"] ?: errors["infants"] ?: errors["people"]
}

fun searchErrors(
    search: Search,
    referenceDate: LocalDate = today(),
    supportedAirports: Set<String> = Catalog.airports.map { it.code.uppercase(Locale.ROOT) }.toSet()
): Map<String, String> = buildMap {
    val legs = search.legs
    legs.forEachIndexed { index, leg ->
        routeError(leg.from, leg.to, supportedAirports)?.let { put("route$index", it) }
        flightDateError(leg.date, referenceDate)?.let { put("date$index", it) }
    }
    if (legs.size > 1 && "date1" !in this) {
        val firstDate = legs[0].date.parseIsoDateOrNull()
        val secondDate = legs[1].date.parseIsoDateOrNull()
        if (firstDate != null && secondDate != null && secondDate.isBefore(firstDate)) {
            put(
                "date1",
                if (search.kind == TripKind.RETURN) "Ngày về phải từ ngày đi trở đi."
                else "Ngày chặng sau phải từ ngày đi trở đi."
            )
        }
    }
    passengerCountError(search.adults, search.children, search.infants)?.let { put("people", it) }
}

fun flightSelectionError(
    search: Search,
    legIndex: Int,
    flight: Flight,
    fare: Fare,
    previousSelection: Selection? = null,
    referenceDate: LocalDate = today(),
    referenceTime: LocalDateTime = now(),
    occupiedSeats: Set<String> = emptySet(),
    supportedAirports: Set<String> = Catalog.airports.map { it.code.uppercase(Locale.ROOT) }.toSet()
): String? {
    val searchProblems = searchErrors(search, referenceDate, supportedAirports)
    if (searchProblems.isNotEmpty()) return searchProblems.values.first()
    val expectedLeg = search.legs.getOrNull(legIndex) ?: return "Chặng bay không hợp lệ."
    val expectedFrom = expectedLeg.from.trim().uppercase(Locale.ROOT)
    val expectedTo = expectedLeg.to.trim().uppercase(Locale.ROOT)
    val flightFrom = flight.leg.from.trim().uppercase(Locale.ROOT)
    val flightTo = flight.leg.to.trim().uppercase(Locale.ROOT)
    if (flightFrom != expectedFrom || flightTo != expectedTo) {
        return "Điểm đi hoặc điểm đến của chuyến bay không khớp với yêu cầu tìm kiếm."
    }
    val expectedDate = expectedLeg.date.parseIsoDateOrNull() ?: return "Ngày bay không hợp lệ."
    val takeoff = runCatching { flight.takeoff }.getOrNull() ?: return "Giờ khởi hành chuyến bay không hợp lệ."
    val landing = runCatching { flight.landing }.getOrNull() ?: return "Giờ hạ cánh chuyến bay không hợp lệ."
    if (flight.leg.date.trim() != expectedLeg.date.trim() || takeoff.toLocalDate() != expectedDate) {
        return "Ngày bay của chuyến ${flight.number} không khớp với ngày đã chọn."
    }
    if (!takeoff.isAfter(referenceTime)) {
        return "Chuyến bay ${flight.number} đã qua giờ khởi hành. Vui lòng chọn chuyến khác."
    }
    if (!landing.isAfter(takeoff)) {
        return "Thời gian bay của chuyến ${flight.number} không hợp lệ."
    }
    if (fare !in Fare.forCabin(search.cabin)) {
        return "Hạng vé không khớp với hạng ghế đã chọn."
    }
    if (previousSelection != null) {
        val prevLanding = runCatching { previousSelection.flight.landing }.getOrNull()
            ?: return "Chuyến bay chặng trước không hợp lệ."
        if (takeoff.isBefore(prevLanding.plusMinutes(MIN_CONNECTION_MINUTES))) {
            return "Chặng sau phải khởi hành sau khi chặng trước hạ cánh ít nhất $MIN_CONNECTION_MINUTES phút."
        }
    }
    val availableSeatCount = (cabinSeats(fare) - blockedSeats(flight, fare) - occupiedSeats).size
    if (availableSeatCount < search.seatedCount) {
        return "Chuyến ${flight.number} chỉ còn $availableSeatCount ghế trống, không đủ cho ${search.seatedCount} hành khách."
    }
    return null
}

fun bookingItineraryErrors(
    draft: Draft,
    referenceDate: LocalDate = today(),
    referenceTime: LocalDateTime = now(),
    occupiedSeatsByFlightKey: Map<String, Set<String>> = emptyMap(),
    supportedAirports: Set<String> = Catalog.airports.map { it.code.uppercase(Locale.ROOT) }.toSet()
): Map<String, String> = buildMap {
    putAll(searchErrors(draft.search, referenceDate, supportedAirports))
    if (isNotEmpty()) return@buildMap

    val expectedLegs = draft.search.legs
    if (draft.selected.isEmpty()) {
        put("flights", "Vui lòng chọn chuyến bay trước khi đặt vé.")
        return@buildMap
    }
    if (draft.selected.size != expectedLegs.size) {
        put("flights", "Chưa chọn đủ ${expectedLegs.size} chặng bay cho hành trình.")
        return@buildMap
    }

    draft.selected.forEachIndexed { index, selection ->
        val previous = draft.selected.getOrNull(index - 1)
        val occupied = occupiedSeatsByFlightKey[selection.flight.key].orEmpty()
        flightSelectionError(
            search = draft.search,
            legIndex = index,
            flight = selection.flight,
            fare = selection.fare,
            previousSelection = previous,
            referenceDate = referenceDate,
            referenceTime = referenceTime,
            occupiedSeats = occupied,
            supportedAirports = supportedAirports
        )?.let { message ->
            val key = if (message.contains("ghế trống")) "seat" else "flight$index"
            put(key, message)
        }
        if (selection.seats.size != draft.search.count || selection.bags.size != draft.search.count) {
            put("people", "Dữ liệu ghế hoặc hành lý không khớp với số hành khách (${draft.search.count}).")
        }
    }
}

fun bookingErrors(
    draft: Draft,
    requireAccepted: Boolean = true,
    referenceDate: LocalDate = today(),
    referenceTime: LocalDateTime = now(),
    occupiedSeatsByFlightKey: Map<String, Set<String>> = emptyMap(),
    supportedAirports: Set<String> = Catalog.airports.map { it.code.uppercase(Locale.ROOT) }.toSet()
): Map<String, String> = buildMap {
    putAll(bookingItineraryErrors(draft, referenceDate, referenceTime, occupiedSeatsByFlightKey, supportedAirports))
    if (isNotEmpty()) return@buildMap

    val categories = draft.search.people
    if (draft.people.size != categories.size) {
        put("people", "Số hồ sơ hành khách (${draft.people.size}) không khớp với số hành khách đã chọn (${categories.size}).")
        return@buildMap
    }

    contactErrors(draft.contact).forEach { (key, value) -> put("contact_$key", value) }

    val firstDate = draft.selected.first().flight.leg.date.parseIsoDateOrNull() ?: referenceDate
    val lastDate = draft.selected.last().flight.leg.date.parseIsoDateOrNull() ?: firstDate
    val seenPassengers = mutableSetOf<Pair<String, String>>()
    draft.people.forEachIndexed { index, person ->
        val errors = personErrors(person, categories[index], firstDate, lastDate)
        if (errors.isNotEmpty()) {
            put("person$index", "Hành khách ${index + 1} (${categories[index]}): ${errors.values.first()}")
        } else {
            val identity = person.name.trim().lowercase(Locale.ROOT) to person.birth.trim()
            if (!seenPassengers.add(identity)) {
                put("person$index", "Hành khách ${index + 1} bị trùng thông tin với hành khách khác.")
            }
        }
    }

    if (requireAccepted && !draft.accepted) {
        put("terms", "Bạn cần đồng ý với điều kiện đặt vé.")
    }
}

fun personErrors(person: Person, category: String? = null, first: LocalDate = today(), last: LocalDate = first): Map<String, String> = buildMap {
    nameError(person.name)?.let { put("name", it) }
    val birth = birthDate(person.birth)
    when {
        birth == null || birth.isAfter(today()) || birth.isBefore(today().minusYears(120)) -> put("birth", "Nhập ngày sinh hợp lệ theo ngày/tháng/năm.")
        category == "Người lớn" && Period.between(birth, first).years < 12 -> put("birth", "Người lớn phải đủ 12 tuổi vào ngày khởi hành.")
        category == "Trẻ em" && (Period.between(birth, first).years < 2 || Period.between(birth, last).years >= 12) -> put("birth", "Trẻ em phải từ 2 đến dưới 12 tuổi trong suốt hành trình.")
        category == "Em bé" && Period.between(birth, last).years >= 2 -> put("birth", "Em bé phải dưới 2 tuổi trong suốt hành trình.")
    }
    if (person.nationality.trim().length !in 2..40) put("nationality", "Nhập quốc tịch.")
    if (person.document.isNotBlank() && !person.document.matches(Regex("[A-Za-z0-9]{6,20}"))) {
        put("document", "Dùng 6–20 chữ cái hoặc chữ số.")
    }
}

fun contactErrors(contact: Contact): Map<String, String> = buildMap {
    nameError(contact.name)?.let { put("name", it) }
    emailError(contact.email)?.let { put("email", it) }
    phoneError(contact.phone)?.let { put("phone", it) }
}
