package com.ute.skytrip.ui

import android.os.Bundle
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import com.ute.skytrip.R
import com.ute.skytrip.databinding.*
import com.ute.skytrip.model.*
import kotlinx.coroutines.flow.distinctUntilChangedBy
import java.util.Locale

class TravelersFragment : SkyFragment<FragmentTravelersBinding>(FragmentTravelersBinding::inflate) {
    override fun bind(state: Bundle?) {
        val draft = model.draft.value ?: return
        val contact = draft.contact
        ui.name.setText(contact.name)
        ui.email.setText(contact.email)
        ui.phone.setText(contact.phone)
        val fields = mapOf("name" to ui.nameBox, "email" to ui.emailBox, "phone" to ui.phoneBox)
        ui.name.doAfterTextChanged { fields.getValue("name").error = null; model.editContact(readContact()) }
        ui.email.doAfterTextChanged { fields.getValue("email").error = null; model.editContact(readContact()) }
        ui.phone.doAfterTextChanged { fields.getValue("phone").error = null; model.editContact(readContact()) }
        ui.directory.setOnClickListener {
            if (signedIn(R.id.passengers)) go(R.id.passengers)
        }
        ui.bags.setOnClickListener { go(R.id.bags) }
        ui.seats.setOnClickListener { go(R.id.seat) }
        ui.next.setOnClickListener {
            val current = model.draft.value ?: return@setOnClickListener
            val itineraryErrors = bookingItineraryErrors(current)
            if (itineraryErrors.isNotEmpty()) {
                val firstError = itineraryErrors.values.first()
                error(ui.passengerError, firstError)
                message(firstError)
                return@setOnClickListener
            }
            val contactErrors = contactErrors(readContact())
            fields.forEach { (key, box) -> box.error = contactErrors[key] }
            val firstDate = current.search.legs.first().date.parseIsoDateOrNull() ?: today()
            val lastDate = current.search.legs.last().date.parseIsoDateOrNull() ?: firstDate
            val invalid = current.people.indices.firstOrNull { personErrors(
                current.people[it], current.search.people[it], firstDate, lastDate
            ).isNotEmpty() }
            error(ui.passengerError, invalid?.let { "Kiểm tra thông tin hành khách ${it + 1}." })
            if (contactErrors.isNotEmpty()) {
                ui.scroll.smoothScrollTo(0, 0)
                return@setOnClickListener
            }
            if (invalid != null) {
                ui.passengerRows.getChildAt(invalid)?.let { ui.scroll.smoothScrollTo(0, ui.passengerRows.top + it.top) }
                return@setOnClickListener
            }
            model.editContact(readContact())
            if (signedIn(R.id.payment)) go(R.id.payment)
        }
        watch(model.draft.distinctUntilChangedBy { it?.copy(contact = Contact()) }) { current ->
            if (current == null) return@watch
            ui.routes.showRoutes(current.selected, true)
            ui.travelerHint.text = "${current.search.count} hành khách · Điền đúng thông tin trên giấy tờ tùy thân"
            ui.passengerRows.removeAllViews()
            current.people.forEachIndexed { index, person ->
                val item = RowTravelerBinding.inflate(layoutInflater, ui.passengerRows, true)
                item.label.text = "HÀNH KHÁCH ${index + 1} · ${current.search.people[index]}"
                item.name.text = person.name.ifBlank { "Chưa có thông tin" }
                item.detail.text = listOf(person.birth, person.gender.takeIf { person.name.isNotBlank() }.orEmpty(),
                    person.nationality.takeIf { person.name.isNotBlank() }.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
                item.detail.isVisible = item.detail.text.isNotEmpty()
                item.edit.text = if (person.name.isBlank()) "Nhập thông tin" else "Chỉnh sửa"
                item.edit.setOnClickListener { go(R.id.passenger, bundleOf("slot" to index, "title" to "Hành khách ${index + 1}")) }
                item.choose.setOnClickListener { pickSaved(index) }
            }
            val bagText = current.selected.mapIndexed { index, selected ->
                "Chặng ${index + 1} · ${selected.fare.checkedKg} kg theo vé / khách" +
                    if (selected.bags.sum() > 0) " · +${selected.bags.sum()} kg mua thêm" else ""
            }
            ui.bagSummary.text = bagText.joinToString("\n")
            ui.seatSummary.text = current.selected.mapIndexed { index, s ->
                "Chặng ${index + 1} · " + s.seats.filter { it.isNotBlank() }.joinToString(", ").ifBlank { "Tự xếp ghế khi xuất vé" }
            }.joinToString("\n")
            ui.total.text = Pricing.quote(current.selected, current.search.people, current.coupon).total.vnd()
            val firstDate = current.search.legs.first().date.parseIsoDateOrNull() ?: today()
            val lastDate = current.search.legs.last().date.parseIsoDateOrNull() ?: firstDate
            if (bookingItineraryErrors(current).isEmpty() && current.people.zip(current.search.people).none { (p, type) ->
                personErrors(p, type, firstDate, lastDate).isNotEmpty()
            }) error(ui.passengerError, null)
        }
    }

    private fun readContact() = Contact(ui.name.value(), ui.email.value(), ui.phone.value())

    private fun pickSaved(index: Int) {
        if (!signedIn()) return
        val current = model.draft.value ?: return
        val firstDate = current.search.legs.first().date.parseIsoDateOrNull() ?: today()
        val lastDate = current.search.legs.last().date.parseIsoDateOrNull() ?: firstDate
        val available = model.user.value.passengers.filter { personErrors(
            it.person, current.search.people[index], firstDate, lastDate
        ).isEmpty() && current.people.withIndex().none { p -> p.index != index && p.value.name.equals(it.name, true) && p.value.birth == it.birth } }
        if (available.isEmpty()) {
            alert("Danh bạ hành khách", "Chưa có hồ sơ phù hợp. Bạn có thể nhập thông tin cho hành khách này.", "Nhập thông tin") {
                go(R.id.passenger, bundleOf("slot" to index, "title" to "Hành khách ${index + 1}"))
            }
            return
        }
        pick("Chọn hành khách đã lưu", available.map { "${it.name} · ${it.birth}" }) { slot ->
            model.editDraft { draft -> draft.copy(people = draft.people.toMutableList().apply { set(index, available[slot].person) }) }
        }
    }
}

class SeatFragment : SkyFragment<FragmentSeatBinding>(FragmentSeatBinding::inflate) {
    private var legIndex = 0
    private var passengerIndex = 0

    override fun bind(state: Bundle?) {
        val draft = model.draft.value ?: return
        legIndex = state?.getInt("leg") ?: 0
        passengerIndex = state?.getInt("passenger") ?: 0
        ui.leg.isVisible = draft.selected.size > 1
        ui.leg.setOnClickListener { pick("Chọn chặng", draft.selected.map { it.flight.leg.route }) { legIndex = it; refresh() } }
        ui.passenger.setOnClickListener {
            val indexes = draft.search.people.indices.filter { draft.search.people[it] != "Em bé" }
            pick("Chọn hành khách", indexes.map { draft.people[it].name.ifBlank { "Hành khách ${it + 1}" } }) {
                passengerIndex = indexes[it]
                refresh()
            }
        }
        ui.done.setOnClickListener { back() }
        ui.automatic.setOnClickListener {
            model.updateSelection(legIndex) { s -> s.copy(seats = s.seats.toMutableList().apply { set(passengerIndex, "") }) }
            message("Ghế của hành khách này sẽ được xếp tự động.")
        }
        watch(model.draft) { if (it != null) draw(it) }
    }

    private fun refresh() = execute { model.draft.value?.let { draw(it) } }

    private suspend fun draw(draft: Draft) {
        val selection = draft.selected[legIndex]
        val flight = selection.flight
        val seat = selection.seats[passengerIndex]
        val name = draft.people[passengerIndex].name.ifBlank { "Hành khách ${passengerIndex + 1}" }
        ui.route.text = "${flight.leg.from} → ${flight.leg.to}"
        ui.info.text = "${flight.number} · ${flight.airline.aircraft} · ${selection.fare.label}"
        ui.leg.text = "Chặng ${legIndex + 1} · ${flight.leg.route}"
        ui.passenger.text = name
        ui.selected.text = if (seat.isBlank()) "$name · Tự xếp ghế" else "$name · Ghế $seat"
        ui.total.text = Pricing.seatFee(seat, selection.fare).vnd()
        ui.automatic.isEnabled = seat.isNotEmpty()
        val seats = cabinSeats(selection.fare)
        val occupied = blockedSeats(flight, selection.fare) + repo.occupied(flight) +
            selection.seats.filterIndexed { index, value -> index != passengerIndex && value.isNotBlank() }
        val premium = selection.fare == Fare.BUSINESS
        ui.columns.text = if (premium) "A       C              LỐI ĐI             D       F" else "A      B      C        LỐI ĐI        D      E      F"
        ui.seatMap.removeAllViews()
        seats.chunked(if (premium) 4 else 6).forEach { group ->
            val row = RowSeatsBinding.inflate(layoutInflater, ui.seatMap, true)
            for ((index, value) in group.withIndex()) {
                if (index == group.size / 2) {
                    val numeral = TextView(requireContext()).apply {
                        text = value.dropLast(1)
                        gravity = android.view.Gravity.CENTER
                        textSize = 10f
                        setTextColor(ContextCompat.getColor(context, R.color.sky_muted))
                        layoutParams = android.widget.LinearLayout.LayoutParams((26 * resources.displayMetrics.density).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
                    }
                    row.root.addView(numeral)
                }
                val button = CellSeatBinding.inflate(layoutInflater, row.root, true).root
                val fee = Pricing.seatFee(value, selection.fare)
                button.text = when {
                    value in occupied -> "×"
                    value == seat -> "$value\n✓"
                    fee > 0 -> "$value\n★"
                    else -> value
                }
                button.isEnabled = value !in occupied
                button.contentDescription = "Ghế $value" + when {
                    value in occupied -> ", đã có người"
                    value == seat -> ", đang chọn"
                    fee > 0 -> ", phí ${fee.vnd()}"
                    else -> ", miễn phí"
                }
                val bg = when {
                    value in occupied -> R.color.sky_soft
                    value == seat -> R.color.sky_primary
                    fee > 0 -> R.color.sky_orange
                    else -> R.color.white
                }
                button.backgroundTintList = android.content.res.ColorStateList.valueOf(ContextCompat.getColor(requireContext(), bg))
                button.setTextColor(ContextCompat.getColor(requireContext(), if (value == seat) R.color.white else R.color.sky_ink))
                button.setOnClickListener {
                    model.updateSelection(legIndex) {
                        it.copy(seats = it.seats.toMutableList().apply { set(passengerIndex, if (value == seat) "" else value) })
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("leg", legIndex)
        outState.putInt("passenger", passengerIndex)
        super.onSaveInstanceState(outState)
    }
}

class BagFragment : SkyFragment<FragmentBagBinding>(FragmentBagBinding::inflate) {
    private var legIndex = 0
    private var passengerIndex = 0

    override fun bind(state: Bundle?) {
        val draft = model.draft.value ?: return
        legIndex = state?.getInt("leg") ?: 0
        passengerIndex = state?.getInt("passenger") ?: 0
        ui.leg.isVisible = draft.selected.size > 1
        ui.leg.setOnClickListener { pick("Chọn chặng", draft.selected.map { it.flight.leg.route }) { legIndex = it; draw() } }
        ui.passenger.setOnClickListener {
            val indexes = draft.search.people.indices.filter { draft.search.people[it] != "Em bé" }
            pick("Chọn hành khách", indexes.map { draft.people[it].name.ifBlank { "Hành khách ${it + 1}" } }) {
                passengerIndex = indexes[it]; draw()
            }
        }
        ui.rules.setOnClickListener { options("baggage", "Quy định hành lý") }
        ui.done.setOnClickListener { back() }
        watch(model.draft) { draw() }
    }

    private fun draw() {
        val draft = model.draft.value ?: return
        val selection = draft.selected[legIndex]
        val current = selection.bags[passengerIndex]
        ui.route.text = selection.flight.leg.route
        ui.info.text = "${selection.fare.label} · Xách tay ${selection.flight.airline.carryOnKg} kg · Ký gửi ${selection.fare.checkedKg} kg theo vé"
        ui.leg.text = "Chặng ${legIndex + 1} · ${selection.flight.number}"
        ui.passenger.text = draft.people[passengerIndex].name.ifBlank { "Hành khách ${passengerIndex + 1}" }
        ui.options.removeAllViews()
        for (bag in bagOptions) {
            val card = RowActionBinding.inflate(layoutInflater, ui.options, true)
            card.label.text = if (bag.kg == 0) "Không mua thêm" else "+${bag.kg} kg hành lý ký gửi"
            card.detail.text = "${bag.price.vnd()} · Mỗi khách, mỗi chặng"
            card.action.text = if (bag.kg == current) "✓  Đang chọn" else "Chọn gói"
            card.action.selected(bag.kg == current)
            card.action.setOnClickListener {
                model.updateSelection(legIndex) { s -> s.copy(bags = s.bags.toMutableList().apply { set(passengerIndex, bag.kg) }) }
            }
        }
        ui.summaryLabel.text = "Tổng phí hành lý mua thêm"
        ui.total.text = Pricing.quote(draft.selected, draft.search.people).baggage.vnd()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("leg", legIndex)
        outState.putInt("passenger", passengerIndex)
        super.onSaveInstanceState(outState)
    }
}

class PaymentFragment : SkyFragment<FragmentPaymentBinding>(FragmentPaymentBinding::inflate) {
    private val methods = listOf("Ví điện tử", "Thẻ ATM / Internet Banking", "Thẻ quốc tế", "Chuyển khoản QR")
    private var successful = true
    private var routed = false

    override fun bind(state: Bundle?) {
        val initial = model.draft.value ?: return
        successful = state?.getBoolean("successful", true) ?: true
        ui.coupon.setText(initial.coupon)
        ui.coupon.doAfterTextChanged { ui.couponBox.error = null }
        ui.apply.setOnClickListener { applyCoupon(ui.coupon.value()) }
        ui.codes.setOnClickListener {
            val promos = Pricing.promotions
            pick("Ưu đãi cho đơn đặt vé", promos.map { "${it.code}\n${it.description}" } + "Bỏ mã đã áp dụng") {
                val code = promos.getOrNull(it)?.code.orEmpty()
                ui.coupon.setText(code)
                applyCoupon(code)
            }
        }
        ui.termsLink.setOnClickListener { options("terms", "Điều kiện đặt vé") }
        ui.terms.isChecked = initial.accepted
        ui.terms.setOnCheckedChangeListener { _, checked ->
            model.editDraft { it.copy(accepted = checked) }
            model.clearPurchaseError()
        }
        ui.methods.radios(methods, methods.indexOf(initial.payment).coerceAtLeast(0)) { index ->
            model.editDraft { it.copy(payment = methods[index]) }
        }
        ui.simulation.radios(listOf("Giao dịch thành công", "Giao dịch thất bại"), if (successful) 0 else 1) {
            successful = it == 0
            model.clearPurchaseError()
        }
        ui.pay.setOnClickListener {
            val current = model.draft.value ?: return@setOnClickListener
            if (model.purchase.value.busy || !signedIn()) return@setOnClickListener
            val validation = bookingErrors(current.copy(accepted = ui.terms.isChecked), requireAccepted = true)
            if (validation.isNotEmpty()) {
                val first = validation.entries.first()
                error(ui.error, first.value)
                if (first.key == "terms") ui.scroll.smoothScrollTo(0, ui.terms.bottom)
                return@setOnClickListener
            }
            error(ui.error, null)
            val price = Pricing.quote(current.selected, current.search.people, current.coupon)
            confirm("Xác nhận thanh toán mô phỏng", "Tổng thanh toán ${price.total.vnd()} · ${current.payment}.",
                "Xác nhận thanh toán") { model.pay(successful) }
        }
        watch(model.user) { updateWallet(model.draft.value?.payment.orEmpty()) }
        watch(model.draft) { draft ->
            if (draft == null) return@watch
            if (draft.orderCode != null && !routed && findNavController().currentDestination?.id == R.id.payment) {
                routed = true
                val options = NavOptions.Builder().setPopUpTo(R.id.home, false).setLaunchSingleTop(true).build()
                findNavController().navigate(R.id.ticket, bundleOf("code" to draft.orderCode, "fresh" to true), options)
                return@watch
            }
            val price = Pricing.quote(draft.selected, draft.search.people, draft.coupon)
            ui.routes.showRoutes(draft.selected, true)
            ui.contact.text = "${draft.contact.name} · ${draft.contact.email}"
            ui.people.text = draft.people.joinToString(", ") { it.name }
            ui.discountNote.text = if (draft.coupon.isEmpty()) "Chưa áp dụng mã ưu đãi." else "✓ ${draft.coupon} · Giảm ${price.discount.vnd()}"
            ui.priceRows.showPrice(price)
            ui.total.text = price.total.vnd()
            ui.summaryLabel.text = "Tổng thanh toán · ${draft.search.count} khách"
            updateWallet(draft.payment)
        }
        watch(model.purchase) { state ->
            ui.pay.isEnabled = !state.busy
            ui.pay.text = if (state.busy) "Đang lưu đơn đặt chỗ…" else "Thanh toán ngay  →"
            error(ui.error, state.error)
            if (state.field == "coupon") ui.couponBox.error = state.error
        }
    }

    private fun applyCoupon(value: String) {
        val draft = model.draft.value ?: return
        val code = value.trim().uppercase(Locale.ROOT)
        if (code.isNotEmpty() && Pricing.quote(draft.selected, draft.search.people, code).discount == 0L) {
            ui.couponBox.error = if (Pricing.promotions.any { it.code == code }) "Đơn này chưa đủ điều kiện áp dụng."
                else "Không tìm thấy mã ưu đãi."
            return
        }
        ui.couponBox.error = null
        model.editDraft { it.copy(coupon = code) }
        model.clearPurchaseError()
        hideKeyboard()
    }

    private fun updateWallet(method: String) {
        val card = model.user.value.settings.defaultCard
        ui.wallet.text = if (method == "Thẻ quốc tế" && card != null) "Thẻ mô phỏng mặc định: $card"
            else "Phương thức mẫu. Không yêu cầu nhập thông tin thanh toán."
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("successful", successful)
        super.onSaveInstanceState(outState)
    }
}

fun android.widget.EditText.value(): String = text?.toString()?.trim().orEmpty()
