package com.ute.skytrip.ui

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.ute.skytrip.FlightFilter
import com.ute.skytrip.R
import com.ute.skytrip.Sort
import com.ute.skytrip.databinding.*
import com.ute.skytrip.model.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun Search.describePeople() = listOfNotNull(
    "$adults người lớn",
    "${children} trẻ em".takeIf { children > 0 },
    "${infants} em bé".takeIf { infants > 0 }
).joinToString(", ")

class HomeFragment : SkyFragment<FragmentHomeBinding>(FragmentHomeBinding::inflate) {
    private var submitted = false

    override fun bind(state: Bundle?) {
        submitted = state?.getBoolean("submitted") ?: false
        ui.oneWay.setOnClickListener { kind(TripKind.ONE_WAY) }
        ui.roundTrip.setOnClickListener { kind(TripKind.RETURN) }
        ui.multiTrip.setOnClickListener { kind(TripKind.MULTI) }
        ui.from.setOnClickListener { airport(0, true) }
        ui.to.setOnClickListener { airport(0, false) }
        ui.secondFrom.setOnClickListener { airport(1, true) }
        ui.secondTo.setOnClickListener { airport(1, false) }
        ui.swap.setOnClickListener { model.editSearch { s -> s.copy(outbound = s.outbound.copy(from = s.outbound.to, to = s.outbound.from)) } }
        ui.depart.setOnClickListener {
            val value = model.search.value
            chooseDate("Ngày đi", value.outbound.date.date(), today()) { day ->
                model.editSearch { s -> s.copy(
                    outbound = s.outbound.copy(date = day.toString()),
                    returnDate = maxOf(day, s.returnDate.date()).toString(),
                    second = s.second.copy(date = maxOf(day, s.second.date.date()).toString())
                ) }
            }
        }
        ui.returnDate.setOnClickListener {
            val current = model.search.value
            if (current.kind != TripKind.RETURN) kind(TripKind.RETURN)
            chooseDate("Ngày về", current.returnDate.date(), maxOf(today(), current.outbound.date.date())) { value ->
                model.editSearch { it.copy(returnDate = value.toString()) }
            }
        }
        ui.secondDate.setOnClickListener {
            val value = model.search.value
            chooseDate("Ngày chặng 2", value.second.date.date(), maxOf(today(), value.outbound.date.date())) { day ->
                model.editSearch { it.copy(second = it.second.copy(date = day.toString())) }
            }
        }
        ui.cabin.setOnClickListener {
            pick("Hạng ghế", Cabin.entries.map { it.label }) { selection -> model.editSearch { it.copy(cabin = Cabin.entries[selection]) } }
        }
        ui.people.setOnClickListener { choosePeople() }
        ui.search.setOnClickListener {
            submitted = true
            val value = model.search.value
            show(value)
            if (value.errors().isEmpty()) {
                model.startSearch()
                go(R.id.results, bundleOf("leg" to 0))
            }
        }
        ui.bannerAction.setOnClickListener { copy("mã ưu đãi", "SKYWELCOME") }
        ui.allDestinations.setOnClickListener { airport(0, false) }
        ui.allPromos.setOnClickListener { go(R.id.offers) }
        drawDestinations()
        drawPromotions()
        watch(model.search, ::show)
    }

    private fun kind(kind: TripKind) {
        model.editSearch { current -> current.copy(kind = kind) }
    }

    private fun openDestination(airport: Airport) {
        model.editSearch { s -> s.copy(outbound = s.outbound.copy(
            from = if (s.outbound.from == airport.code) s.outbound.to.takeIf { it != airport.code } ?: "SGN" else s.outbound.from,
            to = airport.code
        )) }
        ui.scroll.smoothScrollTo(0, 0)
    }

    private fun airport(index: Int, from: Boolean) {
        pick(if (from) "Chọn điểm đi" else "Chọn điểm đến", Catalog.airports.map { "${it.label}\n${it.name}" }) { position ->
            val code = Catalog.airports[position].code
            model.editSearch { s ->
                if (index == 0) {
                    val old = s.outbound
                    val leg = if (from) old.copy(from = code) else old.copy(to = code)
                    s.copy(outbound = leg, second = if (!from && s.second.from == old.to && s.second.to != code)
                        s.second.copy(from = code) else s.second)
                } else s.copy(second = if (from) s.second.copy(from = code) else s.second.copy(to = code))
            }
        }
    }

    private fun choosePeople() {
        val current = model.search.value
        val edit = FragmentFiltersBinding.inflate(layoutInflater)
        val view = DialogPeopleBinding.inflate(layoutInflater)
        view.adults.setText(current.adults.toString())
        view.children.setText(current.children.toString())
        view.infants.setText(current.infants.toString())
        val dialog = com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext())
            .setTitle("Hành khách").setView(view.root).setNegativeButton("Hủy", null).setPositiveButton("Xác nhận", null).show()
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val counts = listOf(view.adults, view.children, view.infants).map { it.value().toIntOrNull() ?: -1 }
            val expected = current.copy(adults = counts[0], children = counts[1], infants = counts[2])
            val invalid = expected.errors()["people"]
            view.adultsBox.error = invalid
            if (invalid == null) {
                model.editSearch { it.copy(adults = counts[0], children = counts[1], infants = counts[2]) }
                dialog.dismiss()
            }
        }
    }

    private fun show(s: Search) {
        ui.oneWay.selected(s.kind == TripKind.ONE_WAY)
        ui.roundTrip.selected(s.kind == TripKind.RETURN)
        ui.multiTrip.selected(s.kind == TripKind.MULTI)
        ui.returnDate.isVisible = s.kind != TripKind.MULTI
        ui.secondLeg.isVisible = s.kind == TripKind.MULTI
        val from = Catalog.airport(s.outbound.from)
        val to = Catalog.airport(s.outbound.to)
        ui.fromValue.text = from.label
        ui.fromMeta.text = from.name
        ui.toValue.text = to.label
        ui.toMeta.text = to.name
        ui.departValue.text = s.outbound.date.dateLabel()
        ui.departMeta.text = weekday(s.outbound.date.date())
        ui.returnDateValue.text = if (s.kind == TripKind.RETURN) s.returnDate.dateLabel() else "+ Thêm ngày về"
        ui.returnDateMeta.text = if (s.kind == TripKind.RETURN) weekday(s.returnDate.date()) else "Khứ hồi"
        val secondFrom = Catalog.airport(s.second.from)
        val secondTo = Catalog.airport(s.second.to)
        ui.secondFromValue.text = secondFrom.label
        ui.secondFromMeta.text = secondFrom.name
        ui.secondToValue.text = secondTo.label
        ui.secondToMeta.text = secondTo.name
        ui.secondDateValue.text = s.second.date.dateLabel()
        ui.secondDateMeta.text = weekday(s.second.date.date())
        ui.peopleValue.text = "${s.count} hành khách"
        ui.peopleMeta.text = s.describePeople()
        ui.cabinValue.text = s.cabin.label
        ui.cabinMeta.text = if (s.cabin == Cabin.ECONOMY) "Economy Class" else "Business Class"
        val errors = if (submitted) s.errors() else emptyMap()
        error(ui.routeError, errors["route0"])
        error(ui.dateError, errors["date0"] ?: errors["date1"].takeIf { s.kind == TripKind.RETURN })
        error(ui.secondError, errors["route1"] ?: errors["date1"])
        error(ui.peopleError, errors["people"])
    }

    private fun drawDestinations() {
        val tiles = listOf(
            Triple("HAN", R.drawable.destination_han, 850_000L), Triple("SGN", R.drawable.destination_sgn, 920_000L),
            Triple("PQC", R.drawable.destination_pqc, 990_000L), Triple("DAD", R.drawable.destination_dad, 890_000L),
            Triple("CXR", R.drawable.destination_cxr, 970_000L)
        )
        for ((code, photo, price) in tiles) {
            val airport = Catalog.airport(code)
            val tile = RowDestinationBinding.inflate(layoutInflater, ui.destinations, true)
            tile.photo.setImageResource(photo)
            tile.photoKicker.text = code
            tile.photoTitle.text = airport.city
            tile.photoBody.isVisible = false
            tile.price.text = price.vnd()
            tile.root.setOnClickListener { openDestination(airport) }
        }
    }

    private fun drawPromotions() {
        for (promo in Pricing.promotions.filter { it.code in setOf("BAYTHU2024", "VIETJETPROMO") }) {
            val row = RowPromoBinding.inflate(layoutInflater, ui.promoList, true)
            row.showPromo(promo)
            row.root.setOnClickListener { go(R.id.offer, bundleOf("code" to promo.code)) }
            row.apply.setOnClickListener {
                model.suggestedPromo = promo.code
                if (owner > 0) execute(row.apply) { repo.preferences.savePromo(owner, promo.code); message("Đã lưu ${promo.code}.") }
                else copy("mã ưu đãi", promo.code)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("submitted", submitted)
        super.onSaveInstanceState(outState)
    }
}

private fun weekday(value: LocalDate): String = value.format(DateTimeFormatter.ofPattern("EEEE", Locale.forLanguageTag("vi-VN")))
private fun dayAndMonth(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("dd/MM"))

class ResultsFragment : SkyFragment<FragmentResultsBinding>(FragmentResultsBinding::inflate) {
    private val index get() = arguments?.getInt("leg") ?: 0
    private data class ResultRow(val flight: Flight, val fare: Fare)
    private var available: List<Flight> = emptyList()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun bind(state: Bundle?) {
        val rows = Rows(RowFlightBinding::inflate, { row: ResultRow -> row.flight.key }) { binding, row ->
            binding.routeCard.showFlight(row.flight, row.fare)
            binding.price.text = (row.flight.nominalPrice + row.fare.extra).vnd()
            binding.select.setOnClickListener { go(R.id.fare, bundleOf("leg" to index, "flight" to repo.gson.toJson(row.flight))) }
        }
        ui.list.use(rows)
        ui.flightSearch.setText(model.filters.value.query)
        ui.flightSearch.setSelection(ui.flightSearch.text?.length ?: 0)
        ui.flightSearch.doAfterTextChanged {
            val query = it?.toString().orEmpty()
            if (query != model.filters.value.query) model.setFilters(model.filters.value.copy(query = query))
        }
        ui.chooseDestination.setOnClickListener {
            val search = model.draft.value?.search ?: return@setOnClickListener
            if (index != 0 && search.kind != TripKind.MULTI) {
                message("Điểm đến chiều về là điểm đi của chiều đi.")
                return@setOnClickListener
            }
            val leg = search.legs[index]
            val airports = Catalog.airports.filter { it.code != leg.from }
            pick("Chọn điểm đến", airports.map { it.label }) { position ->
                model.changeDestination(index, airports[position].code)
                ui.flightSearch.setText("")
            }
        }
        ui.chooseFlight.setOnClickListener {
            val flights = available.distinctBy { it.number }
            if (flights.isEmpty()) {
                message("Chưa có chuyến bay để chọn.")
                return@setOnClickListener
            }
            pick("Chọn mã chuyến", listOf("Tất cả mã chuyến") + flights.map { "${it.number} · ${it.airline.name}" }) { position ->
                ui.flightSearch.setText(if (position == 0) "" else flights[position - 1].number)
                ui.flightSearch.setSelection(ui.flightSearch.text?.length ?: 0)
                hideKeyboard()
            }
        }
        ui.filter.setOnClickListener { go(R.id.filters, bundleOf("leg" to index)) }
        ui.sort.setOnClickListener {
            pick("Sắp xếp chuyến bay", Sort.entries.map { it.label }) { picked ->
                model.setFilters(model.filters.value.copy(sort = Sort.entries[picked]))
            }
        }
        ui.direct.setOnClickListener { model.setFilters(model.filters.value.let { it.copy(direct = !it.direct) }) }
        ui.compare.setOnClickListener { comparePrices() }
        ui.clear.setOnClickListener {
            ui.flightSearch.setText("")
            model.setFilters(FlightFilter())
        }
        ui.backToSearch.setOnClickListener { go(R.id.home, remove = R.id.home) }
        watch(combine(model.draft, model.filters) { d, filter -> d to filter }.flatMapLatest { (draft, filter) ->
            val leg = draft?.search?.legs?.getOrNull(index)
            if (leg == null) flowOf(Triple(draft, filter, emptyList<Flight>()))
            else model.availableFlights(leg).combine(flowOf(filter)) { flights, active -> Triple(draft, active, flights) }
        }) { (draft, filter, flights) ->
            available = flights
            if (draft == null || index !in draft.search.legs.indices) {
                error(ui.empty, "Phiên tìm kiếm đã hết. Hãy tìm lại chuyến bay.")
                ui.emptyActions.isVisible = true
                return@watch
            }
            val leg = draft.search.legs[index]
            val fare = Fare.forCabin(draft.search.cabin).first()
            ui.leg.text = if (draft.search.legs.size == 1) "CHUYẾN BAY MỘT CHIỀU"
                else if (draft.search.kind == TripKind.RETURN) if (index == 0) "CHIỀU ĐI" else "CHIỀU VỀ"
                else "CHẶNG ${index + 1}/${draft.search.legs.size}"
            ui.route.text = "${Catalog.airport(leg.from).label} → ${Catalog.airport(leg.to).label}"
            ui.chooseDestination.text = "Đến: ${Catalog.airport(leg.to).code}"
            ui.subtitle.text = "${leg.date.dateLabel()} · ${draft.search.count} khách · ${draft.search.cabin.label}"
            ui.filter.text = if (filter.active == 0) "Bộ lọc" else "Bộ lọc (${filter.active})"
            ui.filter.selected(filter.active > 0)
            ui.direct.selected(filter.direct)
            ui.sort.text = filter.sort.label
            val result = filter.apply(flights, fare)
            rows.submitList(result.map { ResultRow(it, fare) })
            ui.count.text = "${result.size} chuyến bay"
            error(ui.empty, if (result.isEmpty()) "Không tìm thấy chuyến bay phù hợp. Hãy sửa từ khóa, đổi ngày hoặc đặt lại bộ lọc." else null)
            ui.emptyActions.isVisible = result.isEmpty()
            ui.list.isVisible = result.isNotEmpty()
            dateStrip(draft, leg)
        }
    }

    private fun validDates(draft: Draft, leg: Leg): List<LocalDate> {
        val current = leg.date.date()
        val earliest = if (index == 0) today() else maxOf(today(), draft.search.legs[0].date.date())
        val latest = if (index == 0) draft.search.legs.getOrNull(1)?.date?.date() else null
        return (-1L..4L).map { current.plusDays(it) }.filter { it >= earliest && (latest == null || it <= latest) }
    }

    private fun dateStrip(draft: Draft, leg: Leg) {
        ui.dates.removeAllViews()
        val fare = Fare.forCabin(draft.search.cabin).first()
        for (day in validDates(draft, leg)) {
            val tile = ComponentPillBinding.inflate(layoutInflater, ui.dates, true)
            val cost = Catalog.flights(leg.copy(date = day.toString())).minOfOrNull { it.nominalPrice + fare.extra }
            tile.root.text = "${dayAndMonth(day)}\n${cost?.vnd() ?: "Hết chuyến"}"
            tile.root.selected(day.toString() == leg.date)
            tile.root.setOnClickListener { model.changeDate(index, day.toString()) }
        }
    }

    private fun comparePrices() {
        val draft = model.draft.value ?: return
        val leg = draft.search.legs[index]
        val dates = validDates(draft, leg)
        val fare = Fare.forCabin(draft.search.cabin).first()
        pick("So sánh giá theo ngày · mỗi khách", dates.map { d ->
            val price = Catalog.flights(leg.copy(date = d.toString())).minOfOrNull { it.nominalPrice + fare.extra }
            "${d.shortDate()} · ${price?.vnd() ?: "Không có chuyến"}"
        }) { model.changeDate(index, dates[it].toString()) }
    }
}

class FiltersFragment : SkyFragment<FragmentFiltersBinding>(FragmentFiltersBinding::inflate) {
    private var selectedSort = Sort.RECOMMENDED

    override fun bind(state: Bundle?) {
        val index = arguments?.getInt("leg") ?: 0
        ui.route.text = model.draft.value?.search?.legs?.getOrNull(index)?.route.orEmpty()
        apply(model.filters.value, state == null)
        if (state != null) makeSort(Sort.valueOf(state.getString("sort") ?: Sort.RECOMMENDED.name))
        ui.reset.setOnClickListener { apply(FlightFilter(), true) }
        ui.apply.setOnClickListener {
            val cap = ui.maxPrice.text?.toString().orEmpty()
            val max = cap.toLongOrNull()
            if (cap.isNotEmpty() && (max == null || max <= 0)) {
                ui.maxPriceBox.error = "Nhập số tiền dương."
                return@setOnClickListener
            }
            model.setFilters(FlightFilter(
                airlines = listOf("VN" to ui.vn, "VJ" to ui.vj, "QH" to ui.qh).filter { it.second.isChecked }.map { it.first }.toSet(),
                periods = listOf(1 to ui.morning, 2 to ui.afternoon, 3 to ui.evening).filter { it.second.isChecked }.map { it.first }.toSet(),
                direct = ui.direct.isChecked, maxPrice = max, sort = selectedSort,
                query = model.filters.value.query
            ))
            back()
        }
    }

    private fun apply(filter: FlightFilter, fields: Boolean) {
        if (fields) {
            ui.maxPrice.setText(filter.maxPrice?.toString().orEmpty())
            ui.maxPriceBox.error = null
            ui.vn.isChecked = "VN" in filter.airlines
            ui.vj.isChecked = "VJ" in filter.airlines
            ui.qh.isChecked = "QH" in filter.airlines
            ui.morning.isChecked = 1 in filter.periods
            ui.afternoon.isChecked = 2 in filter.periods
            ui.evening.isChecked = 3 in filter.periods
            ui.direct.isChecked = filter.direct
        }
        makeSort(filter.sort)
    }

    private fun makeSort(sort: Sort) {
        selectedSort = sort
        ui.sortOptions.radios(Sort.entries.map { it.label }, sort.ordinal) { selectedSort = Sort.entries[it] }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("sort", selectedSort.name)
        super.onSaveInstanceState(outState)
    }
}

class FareFragment : SkyFragment<FragmentFareBinding>(FragmentFareBinding::inflate) {
    private var picked = 0

    override fun bind(state: Bundle?) {
        val draft = model.draft.value ?: return
        val flight = repo.gson.fromJson(requireArguments().getString("flight"), Flight::class.java)
        val index = requireArguments().getInt("leg")
        val fares = Fare.forCabin(draft.search.cabin)
        val existing = draft.selected.getOrNull(index)?.takeIf { it.flight.key == flight.key }?.fare
        picked = state?.getInt("fare") ?: fares.indexOf(existing).coerceAtLeast(0)
        val cards = fares.map { fare ->
            RowFareBinding.inflate(layoutInflater, ui.fares, true).apply {
                tag.text = when (fare) {
                    Fare.SAVER -> "TIẾT KIỆM NHẤT"
                    Fare.STANDARD -> "LỰA CHỌN PHỔ BIẾN"
                    Fare.FLEX -> "LINH HOẠT TỐI ĐA"
                    Fare.BUSINESS -> "TRẢI NGHIỆM THƯƠNG GIA"
                }
                name.text = fare.label
                description.text = fare.shortLabel
                price.text = (Pricing.base(flight, fare) + 400_000).vnd()
                benefits.text = listOf(
                    "✓ Hành lý xách tay ${flight.airline.carryOnKg} kg",
                    if (fare.checkedKg > 0) "✓ Ký gửi ${fare.checkedKg} kg" else "• Chưa bao gồm hành lý ký gửi",
                    if (fare.changeFee == 0L) "✓ Miễn phí đổi chuyến, có thể có chênh lệch" else "• Phí đổi ${fare.changeFee.vnd()} + chênh lệch",
                    fare.refundFee?.let { "• Phí hoàn ${it.vnd()}" } ?: "• Vé không hỗ trợ hoàn tiền"
                ).joinToString("\n")
                root.setOnClickListener { select.performClick() }
            }
        }
        fun selectStyle() {
            cards.forEachIndexed { position, card ->
                card.select.text = if (position == picked) "✓  Đang chọn gói này" else "Chọn gói này"
                card.select.selected(position == picked)
            }
        }
        cards.forEachIndexed { position, binding -> binding.select.setOnClickListener {
            picked = position
            selectStyle()
            update(flight, fares, draft)
        } }
        selectStyle()
        update(flight, fares, draft)
        ui.compare.setOnClickListener {
            alert("So sánh các gói vé", fares.joinToString("\n\n") {
                "${it.label} · ${(flight.nominalPrice + it.extra).vnd()}\nKý gửi ${it.checkedKg} kg · Phí đổi ${it.changeFee.vnd()}"
            })
        }
        ui.next.setOnClickListener {
            model.pickFlight(index, flight, fares[picked])
            val steps = model.draft.value?.selected?.size ?: return@setOnClickListener
            if (steps < draft.search.legs.size) {
                model.setFilters(FlightFilter())
                go(R.id.results, bundleOf("leg" to steps))
            } else go(R.id.travelers)
        }
    }

    private fun update(flight: Flight, fares: List<Fare>, draft: Draft) {
        val fare = fares[picked]
        ui.routeCard.showFlight(flight, fare)
        ui.fareCaption.text = "Mức giá đã gồm thuế và phí · ${draft.search.describePeople()}"
        ui.total.text = Pricing.quote(listOf(Selection(flight, fare, emptyList(), emptyList())), draft.search.people).total.vnd()
        ui.summaryLabel.text = "Giá chặng này · ${draft.search.count} khách"
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("fare", picked)
        super.onSaveInstanceState(outState)
    }
}
