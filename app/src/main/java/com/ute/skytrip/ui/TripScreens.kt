package com.ute.skytrip.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.navigation.fragment.findNavController
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.ute.skytrip.R
import com.ute.skytrip.data.Booking
import com.ute.skytrip.databinding.*
import com.ute.skytrip.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class TripTab { UPCOMING, COMPLETED, CANCELLED }
private fun Booking.tab(data: TicketData) = when {
    status == Booking.PENDING -> TripTab.UPCOMING

    status == Booking.CANCELLED ||
            status == Booking.REFUNDED -> TripTab.CANCELLED

    data.selections.last().flight.landing <= now() ->
        TripTab.COMPLETED

    else -> TripTab.UPCOMING
}

class TripsFragment : SkyFragment<FragmentTripsBinding>(FragmentTripsBinding::inflate) {
    private var on = TripTab.UPCOMING
    private var refresh: (() -> Unit)? = null
    private data class TripRow(val booking: Booking, val data: TicketData, val tab: TripTab)

    override fun bind(state: Bundle?) {
        on = state?.getString("tab")?.let(TripTab::valueOf) ?: TripTab.UPCOMING
        val rows = Rows(RowBookingBinding::inflate, { row: TripRow -> row.booking.code }) { binding, row ->
            val (booking, data) = row
            val selection = data.selections.first()
            binding.routeCard.showFlight(selection.flight, selection.fare, status(booking, data).uppercase(Locale.forLanguageTag("vi-VN")))
            binding.date.text = selection.flight.leg.date.dateLabel() + if (data.selections.size > 1) " · ${data.selections.size} chặng" else ""
            binding.pnr.text = "PNR · ${booking.code}"
            binding.passengers.text = data.people.joinToString(", ") { it.name }
            binding.seats.text = "Ghế: ${selection.seats.filter { it.isNotBlank() }.joinToString(", ")} · " +
                "Ký gửi ${selection.fare.checkedKg} kg theo vé"
            binding.total.text = data.price.total.vnd()
            binding.detail.setOnClickListener { go(R.id.booking, bundleOf("code" to booking.code)) }
            binding.ticket.isVisible = booking.status == Booking.CONFIRMED
            binding.ticket.setOnClickListener { go(R.id.ticket, bundleOf("code" to booking.code)) }
        }
        ui.list.use(rows)
        val tabs = listOf(ui.upcoming, ui.history, ui.cancelled)
        tabs.forEachIndexed { index, button -> button.setOnClickListener { on = TripTab.entries[index]; refresh?.invoke() } }
        ui.search.setOnClickListener {
            if (owner == 0L) signedIn() else go(R.id.home, remove = R.id.home)
        }
        ui.support.setOnClickListener { if (signedIn(R.id.support)) go(R.id.support) }
        fun show() {
            val state = model.user.value
            val clean = ui.query.value().lowercase(Locale.ROOT)
            val all = state.bookings.map { booking ->
                val data = repo.decode(booking)
                TripRow(booking, data, booking.tab(data))
            }
            val found = all.filter { row -> row.tab == on &&
                (clean.isEmpty() || row.booking.code.lowercase(Locale.ROOT).contains(clean) || row.data.selections.any {
                    val leg = it.flight.leg
                    listOf(leg.route, leg.from, leg.to, it.flight.number).any { key -> key.lowercase(Locale.ROOT).contains(clean) }
                }) }
            rows.submitList(found)
            ui.upcoming.text = "Sắp tới  ${all.count { it.tab == TripTab.UPCOMING }}"
            ui.history.text = "Hoàn thành  ${all.count { it.tab == TripTab.COMPLETED }}"
            ui.cancelled.text = "Đã hủy  ${all.count { it.tab == TripTab.CANCELLED }}"
            tabs.forEachIndexed { index, button -> button.selected(index == on.ordinal) }
            ui.reminderPanel.isVisible = on == TripTab.UPCOMING && state.owner > 0 && state.settings.reminders && found.isNotEmpty()
            ui.queryBox.isVisible = state.owner > 0
            ui.search.text = if (state.owner == 0L) "Đăng nhập để xem đơn" else "Tìm chuyến bay"
            ui.emptyActions.isVisible = found.isEmpty() && state.ready
            ui.list.isVisible = found.isNotEmpty()
            error(ui.empty, when {
                !state.ready -> "Đang tải đơn đặt chỗ…"
                state.owner == 0L -> "Đăng nhập để xem và quản lý các chuyến đi."
                found.isEmpty() && clean.isNotEmpty() -> "Không tìm thấy đơn khớp với từ khóa."
                found.isEmpty() -> "Chưa có đơn trong mục này."
                else -> null
            })
        }
        refresh = ::show
        ui.query.doAfterTextChanged { show() }
        watch(model.user) { show() }
    }

    override fun onDestroyView() { refresh = null; super.onDestroyView() }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("tab", on.name)
        super.onSaveInstanceState(outState)
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BookingFragment : SkyFragment<FragmentBookingBinding>(FragmentBookingBinding::inflate) {
    private val code get() = arguments?.getString("code").orEmpty()

    override fun bind(state: Bundle?) {
        ui.support.setOnClickListener { if (signedIn()) go(R.id.support, bundleOf("code" to code)) }
        watch(model.user.map { it.owner }.flatMapLatest { if (it == 0L) flowOf(null) else repo.booking(it, code) }) { booking ->
            if (booking == null) {
                ui.status.text = "ĐANG TẢI"
                ui.note.text = "Chưa tìm thấy đơn trong tài khoản hiện tại."
                ui.ticketActions.isVisible = false
                ui.payPending.isVisible = false
                for (button in listOf(ui.checkIn, ui.change, ui.addingBag, ui.refund, ui.cancel)) button.isEnabled = false
                return@watch
            }
            draw(booking, repo.decode(booking))
        }
    }

    private fun draw(booking: Booking, data: TicketData) {
        ui.status.text = status(booking, data)
        ui.pnr.text = booking.code
        ui.note.text = "Mã đặt chỗ (PNR) · ${data.payment} mô phỏng"
        ui.routes.showRoutes(data.selections, true)
        ui.contact.text = "Liên hệ đặt vé: ${data.contact.name}\n${data.contact.email} · ${data.contact.phone}"
        ui.people.text = data.people.mapIndexed { index, p ->
            "${p.name} · ${data.categories[index]} · " + data.selections.mapIndexed { leg, s -> "Chặng ${leg + 1}: ${s.seats[index].ifBlank { "cùng người lớn" }}" }.joinToString(", ")
        }.joinToString("\n")
        ui.priceRows.showPrice(data.price, false)
        ui.total.text = "Tổng thanh toán · ${data.price.total.vnd()}"
        ui.history.text = data.services.asReversed().joinToString("\n\n").ifBlank { "Đơn đã ghi nhận trên thiết bị." }
        val live = booking.status == Booking.CONFIRMED
        val canManage = repo.canManage(booking, data)
        val pending = booking.status == Booking.PENDING

        ui.payPending.isVisible = pending
        ui.payPending.isEnabled = pending &&
                data.selections.all { it.flight.takeoff > now() }

        ui.payPending.setOnClickListener {
            confirm(
                "Xác nhận thanh toán mô phỏng",
                "Thanh toán ${data.price.total.vnd()} cho đơn $code?",
                "Thanh toán"
            ) {
                execute(ui.payPending) {
                    repo.confirmPending(owner, code)
                    message("Thanh toán thành công. Đơn đã được xác nhận.")
                }
            }
        }
        val choices = data.selections.indices.filter { it in data.checkedIn || repo.checkInOpen(data.selections[it].flight) }
        ui.ticketActions.isVisible = live
        ui.ticket.setOnClickListener { go(R.id.ticket, bundleOf("code" to code)) }
        ui.share.setOnClickListener { share("Vé điện tử SkyTrip", ticketText(booking, data)) }
        ui.checkIn.text = if (data.checkedIn.isNotEmpty()) "Check-in / Thẻ lên máy bay" else "Check-in trực tuyến"
        ui.checkIn.isEnabled = live && choices.isNotEmpty()
        ui.checkIn.setOnClickListener { selectLeg("Check-in trực tuyến", data, choices) { checkIn(data, it) } }
        ui.change.isEnabled = canManage
        ui.change.setOnClickListener { selectLeg("Chọn chặng cần đổi", data, data.selections.indices.toList()) { changeFlight(data, it) } }
        ui.addingBag.isEnabled = canManage
        ui.addingBag.setOnClickListener { selectLeg("Mua thêm hành lý", data, data.selections.indices.toList()) { addBaggage(data, it) } }
        val refund = repo.refundAmount(data)
        ui.refund.isEnabled = canManage && refund != null
        ui.refund.setOnClickListener {
            if (refund == null) return@setOnClickListener
            chooseReason("Yêu cầu hoàn vé", listOf("Thay đổi kế hoạch", "Không thể đi", "Lý do khác")) { reason ->
                confirm("Xác nhận hoàn vé mô phỏng", "Số tiền hoàn sau phí: ${refund.vnd()}. Toàn bộ chặng sẽ được hủy.", "Xác nhận hoàn vé") {
                    execute(ui.refund) { repo.refund(owner, code, reason); message("Đã hoàn vé mô phỏng.") }
                }
            }
        }
        ui.cancel.isVisible = live || pending
        ui.cancel.isEnabled = canManage || pending
        ui.cancel.setOnClickListener {
            chooseReason("Lý do hủy đơn", listOf("Thay đổi kế hoạch di chuyển", "Đặt nhầm thông tin", "Lý do khác")) { reason ->
                confirm("Hủy đơn đặt chỗ?", "Hủy toàn bộ hành trình $code và giải phóng chỗ. Giá trị hoàn tiền của thao tác hủy là 0 ₫.",
                    "Xác nhận hủy đơn") {
                    execute(ui.cancel) { repo.cancel(owner, code, reason); message("Đã hủy đơn đặt chỗ.") }
                }
            }
        }
        ui.eligibility.text = when {
            pending ->
                "Đơn đang chờ thanh toán. Bạn có thể thanh toán để xác nhận hoặc hủy đơn."
            !live -> "Đơn đã kết thúc. Xem lịch sử cập nhật bên dưới."
            data.checkedIn.isNotEmpty() -> "Hành trình đã check-in một phần hoặc toàn bộ. Có thể xem lại thẻ lên máy bay."
            !canManage -> "Đổi, hủy và hoàn vé đóng trước giờ bay 60 phút. Check-in mở từ 24 giờ đến 60 phút trước khi bay."
            refund == null -> "Check-in mở từ 24 giờ đến 60 phút trước khi bay. Hành trình có hạng vé không hỗ trợ hoàn."
            else -> "Check-in mở từ 24 giờ đến 60 phút trước khi bay. Dịch vụ hãng bay được mô phỏng."
        }
    }

    private fun chooseReason(title: String, reasons: List<String>, action: (String) -> Unit) =
        pick(title, reasons) { action(reasons[it]) }

    private fun selectLeg(title: String, data: TicketData, indexes: List<Int>, action: (Int) -> Unit) {
        if (indexes.size == 1) action(indexes.first())
        else if (indexes.isNotEmpty()) pick(title, indexes.map { "${data.selections[it].flight.leg.route} · ${data.selections[it].flight.number}" }) { action(indexes[it]) }
    }

    private fun checkIn(data: TicketData, index: Int) {
        fun showBoarding() = go(R.id.boarding, bundleOf("code" to code, "leg" to index))
        if (index in data.checkedIn) { showBoarding(); return }
        val selection = data.selections[index]
        val names = data.people.mapIndexed { person, p ->
            "${p.name} · ${selection.seats[person].ifBlank { "Đi cùng người lớn" }}"
        }.joinToString("\n")
        confirm("Check-in trực tuyến mô phỏng", "${selection.flight.number} · ${selection.flight.leg.route}\n$names\n\nXác nhận hành khách và giấy tờ tùy thân.", "Xác nhận check-in") {
            execute(ui.checkIn) {
                repo.checkIn(owner, code, index)
                showBoarding()
            }
        }
    }

    private fun changeFlight(data: TicketData, index: Int) {
        val flights = repo.changeChoices(data, index)
        if (flights.isEmpty()) { alert("Đổi chuyến bay", "Không còn chuyến phù hợp với hành trình đã chọn."); return }
        pick("Chọn chuyến thay thế", flights.map { "${it.number} · ${it.leg.date.dateLabel()} · ${it.depTime} → ${it.arrTime}" }) {
            val flight = flights[it]
            val (_, fee) = repo.changePrice(data, index, flight)
            confirm("Xác nhận đổi chuyến mô phỏng", "Chuyến mới ${flight.number}, ${flight.leg.date.dateLabel()} lúc ${flight.depTime}.\n" +
                "Phí đổi và chênh lệch: ${fee.vnd()}. Ghế sẽ được xếp lại tự động.", "Đổi chuyến") {
                execute(ui.change) { repo.changeFlight(owner, code, index, flight); message("Đã đổi chuyến. Vé điện tử đã cập nhật.") }
            }
        }
    }

    private fun addBaggage(data: TicketData, index: Int) {
        val selection = data.selections[index]
        val passengers = data.people.indices.filter { data.categories[it] != "Em bé" && selection.bags[it] < bagOptions.last().kg }
        if (passengers.isEmpty()) { alert("Hành lý ký gửi", "Tất cả hành khách đã chọn gói hành lý tối đa."); return }
        pick("Chọn hành khách", passengers.map { data.people[it].name }) { picked ->
            val i = passengers[picked]
            val current = bagOptions.first { it.kg == selection.bags[i] }
            val upgrades = bagOptions.filter { it.kg > current.kg }
            pick("Nâng gói hành lý ký gửi", upgrades.map { "+${it.kg} kg · ${(it.price - current.price).vnd()}" }) { option ->
                val bag = upgrades[option]
                confirm("Xác nhận mua hành lý mô phỏng", "${data.people[i].name} · +${bag.kg} kg · Phụ thu ${(bag.price - current.price).vnd()}.", "Xác nhận") {
                    execute(ui.addingBag) { repo.addBaggage(owner, code, index, i, bag.kg); message("Đã cập nhật hành lý.") }
                }
            }
        }
    }
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TicketFragment : SkyFragment<FragmentTicketBinding>(FragmentTicketBinding::inflate) {
    private val code get() = arguments?.getString("code").orEmpty()
    private var pendingExport = ""
    private val saveFile = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && pendingExport.isNotEmpty()) {
            val text = pendingExport
            execute {
                withContext(Dispatchers.IO) {
                    val stream = requireContext().contentResolver.openOutputStream(uri) ?: error("No output stream")
                    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
                message("Đã lưu vé điện tử.")
            }
        }
        pendingExport = ""
    }

    override fun bind(state: Bundle?) {
        pendingExport = state?.getString("export").orEmpty()
        val boarding = findNavController().currentDestination?.id == R.id.boarding
        val index = arguments?.getInt("leg") ?: 0
        ui.pnr.text = code
        ui.actions.isVisible = false
        ui.rules.setOnClickListener { options("baggage", "Quy định hành lý") }
        watch(model.user.map { it.owner }.flatMapLatest { if (it == 0L) flowOf(null) else repo.booking(it, code) }) { booking ->
            if (booking == null) {
                error(ui.unavailable, "Chưa tìm thấy vé trong tài khoản hiện tại.")
                return@watch
            }
            val data = repo.decode(booking)
            val live = booking.status == Booking.CONFIRMED && (!boarding || index in data.checkedIn)
            ui.status.text = if (boarding && live) "✓  CHECK-IN THÀNH CÔNG" else status(booking, data).uppercase(Locale.forLanguageTag("vi-VN"))
            ui.confirmation.text = if (boarding) "Thẻ lên máy bay mô phỏng · Mỗi hành khách một mã vé."
                else "Vé điện tử mô phỏng · Email liên hệ ${data.contact.email}"
            ui.tickets.removeAllViews()
            error(ui.unavailable, if (live) null else "Vé hoặc thẻ lên máy bay không còn hiệu lực.")
            ui.actions.isVisible = live
            if (!live) return@watch
            val selections = if (boarding) listOf(index to data.selections[index]) else data.selections.mapIndexed { i, s -> i to s }
            for ((legIndex, selection) in selections) {
                data.people.forEachIndexed { personIndex, person ->
                    val row = RowTicketBinding.inflate(layoutInflater, ui.tickets, true)
                    val flight = selection.flight
                    val number = data.ticketNumber(code, personIndex)
                    val place = selection.seats[personIndex]
                    row.airline.text = "${flight.airline.name}  ·  ${flight.number}"
                    row.route.text = "${flight.leg.from}   →   ${flight.leg.to}"
                    row.schedule.text = "${flight.depTime} → ${flight.arrTime}  ·  ${flight.leg.route}"
                    row.date.text = flight.leg.date.dateLabel()
                    row.gate.text = "${flight.terminal} / ${flight.gate}"
                    row.boarding.text = flight.boardTime
                    row.seat.text = place.ifBlank { "Em bé" }
                    row.passenger.text = person.name.uppercase(Locale.forLanguageTag("vi-VN"))
                    row.fare.text = "${data.categories[personIndex]} · ${selection.fare.label}"
                    val bags = if (data.categories[personIndex] == "Em bé") 0 else selection.fare.checkedKg + selection.bags[personIndex]
                    row.baggage.text = if (data.categories[personIndex] == "Em bé") "Em bé đi cùng người lớn" else
                        "Hành lý · ${flight.airline.carryOnKg} kg xách tay · $bags kg ký gửi"
                    row.ticketNumber.text = "Vé $number"
                    val payload = "SKYTRIP DEMO|$code|$number|${legIndex + 1}|${flight.key}|$place"
                    row.qr.setImageBitmap(makeQr(payload))
                }
            }
            val text = if (boarding) "SkyTrip · Thẻ lên máy bay mô phỏng\n" + ticketText(booking, data.copy(selections = selections.map { it.second })) else ticketText(booking, data)
            ui.share.setOnClickListener { share(if (boarding) "Thẻ lên máy bay SkyTrip" else "Vé điện tử SkyTrip", text) }
            ui.copy.setOnClickListener { copy("mã đặt chỗ", code) }
            ui.save.text = if (boarding) "Lưu thẻ lên máy bay" else "Lưu thông tin vé"
            ui.save.setOnClickListener {
                pendingExport = text
                saveFile.launch(if (boarding) "SkyTrip-${code}-boarding.txt" else "SkyTrip-$code.txt")
            }
        }
    }

    private fun makeQr(payload: String): Bitmap {
        val size = 276
        val matrix = MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 2))
        val pixels = IntArray(size * size) { i -> if (matrix[i % size, i / size]) 0xff0b1c30.toInt() else Color.WHITE }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("export", pendingExport)
        super.onSaveInstanceState(outState)
    }
}
