package com.ute.skytrip.ui

import android.os.Bundle
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.navigation.fragment.findNavController
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.ute.skytrip.R
import com.ute.skytrip.data.AccountRole
import com.ute.skytrip.data.AdminAccount
import com.ute.skytrip.data.AdminBooking
import com.ute.skytrip.data.Booking
import com.ute.skytrip.data.Permission
import com.ute.skytrip.data.PermissionChecker
import com.ute.skytrip.data.ActivityLog
import com.ute.skytrip.data.AirportEntity
import com.ute.skytrip.data.AirlineEntity
import com.ute.skytrip.data.RouteEntity
import com.ute.skytrip.data.ManagedFlight
import com.ute.skytrip.databinding.*
import com.ute.skytrip.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class AdminDashboardFragment : SkyFragment<FragmentAdminDashboardBinding>(FragmentAdminDashboardBinding::inflate) {
    override fun bind(state: Bundle?) {
        guardPermission(Permission.VIEW_DASHBOARD)
        ui.accounts.setOnClickListener { go(R.id.adminAccounts) }
        ui.bookings.setOnClickListener { go(R.id.adminBookings) }
        ui.catalog.setOnClickListener { go(R.id.adminCatalog) }
        ui.activity.setOnClickListener { go(R.id.adminActivity) }
        ui.logout.setOnClickListener {
            confirm("Đăng xuất quản trị?", "Phiên đăng nhập hiện tại sẽ kết thúc.", "Đăng xuất") { model.signOut() }
        }
        watch(model.user) { user ->
            val role = user.account?.role.orEmpty()
            ui.adminName.text = "Xin chào ${user.account?.name.orEmpty()} · $role"
            ui.accounts.isVisible = PermissionChecker.allows(role, Permission.MANAGE_USERS)
            ui.bookings.isVisible = PermissionChecker.allows(role, Permission.VIEW_BOOKINGS)
            ui.catalog.isVisible = PermissionChecker.allows(role, Permission.MANAGE_CATALOG)
            ui.activity.isVisible = PermissionChecker.allows(role, Permission.VIEW_ACTIVITY_LOGS)
        }
        watch(model.adminStats()) { stats ->
            ui.stats.text = "Tài khoản: ${stats.accounts}  · Admin: ${stats.admins}  · Staff: ${stats.staff}\n" +
                "Chuyến bay: ${stats.flights} (đang hoạt động ${stats.activeFlights})\n" +
                "Đơn: ${stats.bookings}  · Xác nhận: ${stats.confirmed}  · Hủy: ${stats.cancelled}\n" +
                "Doanh thu đơn xác nhận (mô phỏng): ${stats.revenue.vnd()}"
        }
        val recent = Rows(RowActivityLogBinding::inflate, { it: ActivityLog -> it.id }) { row, log ->
            row.action.text = "${log.action} · ${log.actorRole}"
            row.summary.text = log.summary
            row.meta.text = "${log.actorName} · ${Instant.ofEpochMilli(log.createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))}"
        }
        ui.recent.use(recent)
        if (model.user.value.account?.role?.let { PermissionChecker.allows(it, Permission.VIEW_ACTIVITY_LOGS) } == true) {
            watch(model.adminActivity(8)) { recent.submitList(it) }
        }
    }
}

class AdminAccountsFragment : SkyFragment<FragmentAdminAccountsBinding>(FragmentAdminAccountsBinding::inflate) {
    private val query = MutableStateFlow("")
    private val role = MutableStateFlow<String?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun bind(state: Bundle?) {
        guardPermission(Permission.MANAGE_USERS)
        val rows = Rows(RowAdminAccountBinding::inflate, { it: AdminAccount -> it.id }) { row, account ->
            row.name.text = account.name
            row.meta.text = "ID ${account.id} · ${account.email}\n${account.phone}"
            row.role.text = "Vai trò: ${account.role}"
            row.role.text = "Vai trò: ${account.role} · ${if (account.isActive) "Đang hoạt động" else "Đã khóa"}"
            val actorRole = model.user.value.account?.role
            val canManageRoles = actorRole == AccountRole.SUPER_ADMIN && account.id != owner
            row.change.isVisible = canManageRoles
            row.lock.isVisible = account.id != owner && account.role != AccountRole.SUPER_ADMIN &&
                (actorRole == AccountRole.SUPER_ADMIN || account.role == AccountRole.USER)
            row.lock.text = if (account.isActive) "Khóa" else "Mở khóa"
            row.lock.setOnClickListener {
                val active = !account.isActive
                confirm("${if (active) "Mở khóa" else "Khóa"} tài khoản?", account.email, "Xác nhận") {
                    execute(row.lock, onError = { message(it.message.orEmpty()) }) {
                        model.setAccountActive(account.id, active); message(if (active) "Đã mở khóa." else "Đã khóa tài khoản.")
                    }
                }
            }
            row.change.setOnClickListener {
                val roles = listOf(AccountRole.USER, AccountRole.STAFF, AccountRole.ADMIN, AccountRole.SUPER_ADMIN)
                pick("Chọn vai trò cho ${account.name}", roles) { selected ->
                    val next = roles[selected]
                    confirm("Đổi vai trò tài khoản?", "${account.name} sẽ có vai trò $next.", "Xác nhận") {
                        execute(row.change, onError = { message(it.message ?: "Không thể đổi vai trò.") }) {
                            model.updateAccountRole(account.id, next)
                            message("Đã cập nhật vai trò.")
                        }
                    }
                }
            }
        }
        ui.list.use(rows)
        ui.search.doAfterTextChanged { query.value = it?.toString().orEmpty() }
        ui.all.setOnClickListener { pick("Lọc vai trò", listOf("Tất cả", "USER", "STAFF", "ADMIN", "SUPER_ADMIN")) { picked ->
            role.value = listOf(null, AccountRole.USER, AccountRole.STAFF, AccountRole.ADMIN, AccountRole.SUPER_ADMIN)[picked]
            drawFilter(ui.all, ui.users, ui.admins)
        } }
        ui.users.setOnClickListener { role.value = AccountRole.USER; drawFilter(ui.users, ui.all, ui.admins) }
        ui.admins.setOnClickListener { role.value = AccountRole.ADMIN; drawFilter(ui.admins, ui.all, ui.users) }
        drawFilter(ui.all, ui.users, ui.admins)
        watch(combine(query, role) { q, r -> q to r }.flatMapLatest { (q, r) -> model.adminAccounts(q, r) }) { accounts ->
            rows.submitList(accounts)
            ui.empty.isVisible = accounts.isEmpty()
        }
    }
    private fun drawFilter(active: MaterialButton, vararg rest: MaterialButton) {
        active.selected(true); rest.forEach { it.selected(false) }
    }
}

class AdminBookingsFragment : SkyFragment<FragmentAdminBookingsBinding>(FragmentAdminBookingsBinding::inflate) {
    private val query = MutableStateFlow("")
    private val status = MutableStateFlow<String?>(null)
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun bind(state: Bundle?) {
        guardPermission(Permission.VIEW_BOOKINGS)
        val rows = Rows(RowAdminBookingBinding::inflate, { it: AdminBooking -> it.code }) { row, booking ->
            row.code.text = "PNR · ${booking.code}"
            val date = Instant.ofEpochMilli(booking.createdAt).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
            row.meta.text = "${booking.ownerName} · ${booking.ownerEmail}\nTài khoản ${booking.owner} · $date"
            row.status.text = "Trạng thái: ${when (booking.status) {
                Booking.CONFIRMED -> "Đã xác nhận"
                Booking.CANCELLED -> "Đã hủy"
                Booking.REFUNDED -> "Đã hoàn tiền"
                else -> booking.status
            }}"
            row.cancel.isVisible = booking.status == Booking.CONFIRMED &&
                model.user.value.account?.role?.let { PermissionChecker.allows(it, Permission.UPDATE_BOOKING_STATUS) } == true
            row.cancel.setOnClickListener {
                confirm("Hủy đơn ${booking.code}?", "Thao tác chỉ áp dụng khi đơn còn đủ điều kiện. Hủy vé không đồng nghĩa ghi nhận hoàn tiền.", "Hủy đơn") {
                    execute(row.cancel, onError = { message(it.message.orEmpty()) }) {
                        model.adminCancelBooking(booking.code, "Hủy từ màn quản trị")
                        message("Đã hủy đơn ${booking.code}.")
                    }
                }
            }
            row.detail.setOnClickListener {
                runCatching {
                    val data = repo.gson.fromJson(booking.payload, com.ute.skytrip.model.TicketData::class.java)
                    val itinerary = data.selections.joinToString("\n") { "${it.flight.number} · ${it.flight.leg.route} · ${it.flight.leg.date.dateLabel()}" }
                    alert("Đơn ${booking.code}", "Chủ đơn: ${booking.ownerName} (${booking.ownerEmail})\n$itinerary\nHành khách: ${data.people.joinToString { p -> p.name }}\nTổng tiền: ${data.price.total.vnd()}")
                }.onFailure { message("Không thể đọc payload đơn đặt vé.") }
            }
        }
        ui.list.use(rows)
        ui.search.doAfterTextChanged { query.value = it?.toString().orEmpty() }
        ui.all.setOnClickListener { status.value = null; drawFilter(ui.all, ui.confirmed, ui.cancelled, ui.refunded) }
        ui.confirmed.setOnClickListener { status.value = Booking.CONFIRMED; drawFilter(ui.confirmed, ui.all, ui.cancelled, ui.refunded) }
        ui.cancelled.setOnClickListener { status.value = Booking.CANCELLED; drawFilter(ui.cancelled, ui.all, ui.confirmed, ui.refunded) }
        ui.refunded.setOnClickListener { status.value = Booking.REFUNDED; drawFilter(ui.refunded, ui.all, ui.confirmed, ui.cancelled) }
        drawFilter(ui.all, ui.confirmed, ui.cancelled, ui.refunded)
        watch(combine(query, status) { q, s -> q to s }.flatMapLatest { (q, s) -> model.adminBookings(q, s) }) { bookings ->
            rows.submitList(bookings)
            ui.empty.isVisible = bookings.isEmpty()
        }
    }
    private fun drawFilter(active: MaterialButton, vararg rest: MaterialButton) {
        active.selected(true); rest.forEach { it.selected(false) }
    }
}

private data class CatalogDisplay(val id: String, val title: String, val meta: String, val action: String = "Sửa", val values: List<String> = emptyList())
private enum class CatalogTab { AIRPORTS, AIRLINES, ROUTES, FLIGHTS }

class AdminActivityLogFragment : SkyFragment<FragmentAdminActivityBinding>(FragmentAdminActivityBinding::inflate) {
    override fun bind(state: Bundle?) {
        guardPermission(Permission.VIEW_ACTIVITY_LOGS)
        val rows = Rows(RowActivityLogBinding::inflate, { it: ActivityLog -> it.id }) { row, log ->
            row.action.text = "${log.action} · ${log.actorRole}"
            row.summary.text = log.summary
            row.meta.text = "${log.actorName} · ${Instant.ofEpochMilli(log.createdAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))}"
        }
        ui.list.use(rows)
        watch(model.adminActivity()) { rows.submitList(it); ui.empty.isVisible = it.isEmpty() }
    }
}

class AdminCatalogFragment : SkyFragment<FragmentAdminCatalogBinding>(FragmentAdminCatalogBinding::inflate) {
    private val tab = MutableStateFlow(CatalogTab.AIRPORTS)
    private val query = MutableStateFlow("")
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun bind(state: Bundle?) {
        guardPermission(Permission.MANAGE_CATALOG)
        val rows = Rows(RowAdminCatalogBinding::inflate, { it: CatalogDisplay -> it.id }) { row, item ->
            row.title.text = item.title
            row.meta.text = item.meta
            row.action.text = item.action
            row.action.setOnClickListener {
                if (tab.value == CatalogTab.FLIGHTS) {
                    val id = item.id.toLongOrNull() ?: return@setOnClickListener
                    val next = if (item.action == "Kích hoạt") ManagedFlight.ACTIVE else ManagedFlight.INACTIVE
                    confirm("Cập nhật lịch bay?", "Đổi trạng thái sang $next", "Xác nhận") {
                        execute(row.action, onError = { message(it.message.orEmpty()) }) { model.setManagedFlightStatus(id, next) }
                    }
                } else edit(item)
            }
        }
        ui.list.use(rows)
        ui.search.doAfterTextChanged { query.value = it?.toString().orEmpty() }
        ui.airports.setOnClickListener { tab.value = CatalogTab.AIRPORTS }
        ui.airlines.setOnClickListener { tab.value = CatalogTab.AIRLINES }
        ui.routes.setOnClickListener { tab.value = CatalogTab.ROUTES }
        ui.flights.setOnClickListener { tab.value = CatalogTab.FLIGHTS }
        ui.add.setOnClickListener { edit(null) }
        watch(combine(tab, query) { t, q -> t to q }.flatMapLatest { (t, q) ->
            when (t) {
                CatalogTab.AIRPORTS -> model.adminAirports(q).map { list -> list.map { CatalogDisplay(it.code, "${it.code} · ${it.name}", "${it.city}, ${it.country} · ${if (it.isActive) "Đang hoạt động" else "Ngừng hoạt động"}", values = listOf(it.code,it.name,it.city,it.country,it.timezone)) } }
                CatalogTab.AIRLINES -> model.adminAirlines(q).map { list -> list.map { CatalogDisplay(it.code, "${it.code} · ${it.name}", "${it.country} · ${it.aircraft} · xách tay ${it.carryOnKg} kg", values = listOf(it.code,it.name,it.country,it.aircraft,it.carryOnKg.toString())) } }
                CatalogTab.ROUTES -> model.adminRoutes().map { list -> list.filter { q.isBlank() || it.fromCode.contains(q, true) || it.toCode.contains(q, true) }.map { CatalogDisplay(it.id.toString(), "${it.fromCode} → ${it.toCode}", "${it.durationMinutes} phút · ${it.distanceKm} km", values = listOf(it.id.toString(),it.fromCode,it.toCode,it.durationMinutes.toString(),it.distanceKm.toString())) } }
                CatalogTab.FLIGHTS -> model.adminManagedFlights(q).map { list -> list.map { CatalogDisplay(it.id.toString(), "${it.flightNumber} · ${it.airlineName}", "${it.fromCode} → ${it.toCode} · ${it.departure} · ${it.price.vnd()} · ${it.status}", if (it.status == ManagedFlight.ACTIVE) "Ngừng khai thác" else "Kích hoạt", listOf(it.id.toString())) } }
            }
        }) { list ->
            rows.submitList(list)
            ui.empty.isVisible = list.isEmpty()
            ui.hint.text = when (tab.value) {
                CatalogTab.AIRPORTS -> "Sân bay được dùng để xác thực tuyến. Không xóa cứng bản ghi liên kết."
                CatalogTab.AIRLINES -> "Hãng bay quản lý trong Room; hãng liên kết được giữ lại khi có lịch bay."
                CatalogTab.ROUTES -> "Tuyến hoạt động cung cấp hành trình cho lịch bay."
                CatalogTab.FLIGHTS -> "Lịch bay chủ động được đưa vào kết quả tìm chuyến. Dữ liệu giá hiện là giá mẫu."
            }
        }
    }

    private fun edit(item: CatalogDisplay?) {
        when (tab.value) {
            CatalogTab.AIRPORTS -> airportForm(item)
            CatalogTab.AIRLINES -> airlineForm(item)
            CatalogTab.ROUTES -> routeForm(item)
            CatalogTab.FLIGHTS -> flightForm(item)
        }
    }
    private fun form(title: String, labels: List<String>, values: List<String> = emptyList(), save: suspend (List<String>) -> Unit) {
        val container = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 12, 48, 0) }
        val fields = labels.mapIndexed { index, label ->
            EditText(requireContext()).apply {
                hint = label; setSingleLine(true); setText(values.getOrNull(index).orEmpty())
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                container.addView(this)
            }
        }
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setView(container)
            .setNegativeButton("Đóng", null).setPositiveButton("Lưu", null).create().also { dialog ->
                dialog.setOnShowListener {
                    dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val input = fields.map { it.text?.toString()?.trim().orEmpty() }
                        execute(dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE), onError = { message(it.message.orEmpty()) }) {
                            save(input); dialog.dismiss()
                        }
                    }
                }; dialog.show()
            }
    }
    private suspend fun save(action: suspend () -> Unit) { action(); message("Đã lưu thay đổi.") }
    private fun airportForm(item: CatalogDisplay?) = form(if (item == null) "Thêm sân bay" else "Sửa sân bay", listOf("Mã IATA 3 ký tự", "Tên sân bay", "Thành phố", "Quốc gia (VN)", "Múi giờ"), item?.values.orEmpty()) { v ->
        save { model.saveAirport(AirportEntity(v[0].uppercase(), v[1], v[2], v[3].uppercase(), v[4].ifBlank { "Asia/Ho_Chi_Minh" })) }
    }
    private fun airlineForm(item: CatalogDisplay?) = form(if (item == null) "Thêm hãng bay" else "Sửa hãng bay", listOf("Mã hãng", "Tên hãng", "Quốc gia", "Máy bay", "Hành lý xách tay kg"), item?.values.orEmpty()) { v ->
        save { model.saveAirline(AirlineEntity(v[0].uppercase(), v[1], v[2].uppercase(), v[3], v[4].toIntOrNull() ?: -1)) }
    }
    private fun routeForm(item: CatalogDisplay?) = form(if (item == null) "Thêm tuyến" else "Sửa tuyến", listOf("Mã tuyến (để trống nếu thêm)", "Sân bay đi (IATA)", "Sân bay đến (IATA)", "Thời lượng phút", "Khoảng cách km"), item?.values.orEmpty()) { v ->
        save { model.saveRoute(RouteEntity(id = v[0].toLongOrNull() ?: 0L, fromCode = v[1].uppercase(), toCode = v[2].uppercase(), durationMinutes = v[3].toIntOrNull() ?: 0, distanceKm = v[4].toIntOrNull() ?: 0)) }
    }
    private fun flightForm(item: CatalogDisplay?) = form("Thêm lịch bay", listOf("Mã chuyến", "Mã hãng", "ID tuyến", "Khởi hành yyyy-MM-ddTHH:mm", "Đến yyyy-MM-ddTHH:mm", "Giá vé VND", "Tổng số ghế")) { v ->
        save { model.saveManagedFlight(ManagedFlight(flightNumber = v[0].uppercase(), airlineCode = v[1].uppercase(), routeId = v[2].toLongOrNull() ?: 0L,
            departure = v[3], arrival = v[4], price = v[5].toLongOrNull() ?: 0L, totalSeats = v[6].toIntOrNull() ?: 0)) }
    }
}
