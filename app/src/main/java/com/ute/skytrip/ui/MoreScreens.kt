package com.ute.skytrip.ui

import android.os.Bundle
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.ute.skytrip.R
import com.ute.skytrip.UserState
import com.ute.skytrip.data.Account
import com.ute.skytrip.data.Alert
import com.ute.skytrip.data.Booking
import com.ute.skytrip.data.SkyRepository
import com.ute.skytrip.databinding.*
import com.ute.skytrip.model.*
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

class SettingsFragment : SkyFragment<FragmentSettingsBinding>(FragmentSettingsBinding::inflate) {
    override fun bind(state: Bundle?) {
        ui.profile.setOnClickListener { go(R.id.profile) }
        ui.password.setOnClickListener { options("password", "Mật khẩu & Bảo mật") }
        ui.cards.setOnClickListener { options("cards", "Phương thức thanh toán") }
        ui.currency.setOnClickListener { options("currency", "Tiền tệ") }
        ui.language.setOnClickListener { options("language", "Ngôn ngữ") }
        ui.points.setOnClickListener { options("points", "Điểm thưởng SkyPoint") }
        ui.notifications.setOnClickListener { options("alerts", "Cài đặt thông báo") }
        ui.support.setOnClickListener { go(R.id.support) }
        ui.terms.setOnClickListener { options("terms", "Chính sách & Điều khoản") }
        ui.rating.setOnClickListener { options("rating", "Đánh giá SkyTrip") }
        ui.logout.setOnClickListener {
            confirm("Đăng xuất tài khoản?", "Bạn có thể đăng nhập lại để xem đơn đặt chỗ và danh bạ.", "Đăng xuất") {
                ui.logout.isEnabled = false
                model.signOut()
            }
        }
        watch(model.user) { state ->
            val account = state.account
            if (account == null) {
                if (state.ready) go(R.id.account, remove = R.id.settings)
                return@watch
            }
            ui.name.text = account.name
            ui.email.text = account.email
            ui.avatar.showAvatar(account.avatar)
            ui.emailDeals.setOnCheckedChangeListener(null)
            ui.emailDeals.isChecked = state.settings.emailDeals
            ui.emailDeals.setOnCheckedChangeListener { _, checked -> execute { repo.preferences.toggle(owner, "email", checked) } }
            ui.cards.text = "Phương thức thanh toán · ${state.settings.demoCards.size} thẻ mẫu"
        }
    }
}

private data class AlertRow(val alert: Alert, val unread: Boolean)
private fun UserState.availableAlerts() = alerts.filter { item ->
    when {
        item.type == "Khuyến mãi" -> settings.deals
        item.type == "Chuyến bay" && item.title.contains("Nhắc nhở") -> settings.flightAlerts && settings.reminders
        item.type == "Chuyến bay" -> settings.flightAlerts
        else -> true
    }
}

class NotificationsFragment : SkyFragment<FragmentNotificationsBinding>(FragmentNotificationsBinding::inflate) {
    private var filter = 0
    private val time = DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm").withZone(vietnamZone)

    override fun bind(state: Bundle?) {
        filter = state?.getInt("filter") ?: 0
        val adapter = Rows(RowAlertBinding::inflate, { row: AlertRow -> row.alert.id }) { binding, row ->
            val alert = row.alert
            binding.type.text = if (row.unread) "●  ${alert.type}" else alert.type
            binding.time.text = time.format(Instant.ofEpochMilli(alert.time))
            binding.title.text = alert.title
            binding.message.text = alert.message
            binding.action.isVisible = row.unread || alert.bookingCode != null || alert.coupon != null
            binding.action.text = when {
                alert.bookingCode != null -> "Xem đơn đặt chỗ"
                alert.coupon != null -> "Xem ưu đãi"
                else -> "Đánh dấu đã đọc"
            }
            binding.action.setOnClickListener {
                execute(binding.action) {
                    repo.preferences.read(owner, listOf(alert.id))
                    when {
                        alert.bookingCode != null -> go(R.id.booking, bundleOf("code" to alert.bookingCode))
                        alert.coupon != null -> go(R.id.offer, bundleOf("code" to alert.coupon))
                    }
                }
            }
        }
        ui.list.use(adapter)
        val filters = listOf(ui.all, ui.unread, ui.flight, ui.deals)
        fun render() {
            val s = model.user.value
            val visible = s.availableAlerts().map { AlertRow(it, it.id !in s.settings.readAlerts) }
            val found = visible.filter { row -> when (filter) {
                1 -> row.unread
                2 -> row.alert.type == "Chuyến bay"
                3 -> row.alert.type == "Khuyến mãi"
                else -> true
            } }
            ui.count.text = "${visible.count { it.unread }} thông báo chưa đọc"
            ui.readAll.isEnabled = visible.any { it.unread }
            filters.forEachIndexed { index, button -> button.selected(index == filter) }
            adapter.submitList(found)
            error(ui.empty, if (found.isEmpty()) "Chưa có thông báo trong mục này." else null)
        }
        filters.forEachIndexed { index, button -> button.setOnClickListener { filter = index; render() } }
        ui.readAll.setOnClickListener { execute(ui.readAll) { repo.preferences.read(owner, model.user.value.availableAlerts().map { it.id }) } }
        ui.settings.setOnClickListener { if (signedIn()) options("alerts", "Cài đặt thông báo") }
        watch(model.user) { render() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("filter", filter)
        super.onSaveInstanceState(outState)
    }
}

class OptionsFragment : SkyFragment<FragmentOptionsBinding>(FragmentOptionsBinding::inflate) {
    private var brand = 0
    private val brands = listOf("VISA", "Mastercard", "JCB", "Thẻ nội địa")

    override fun bind(state: Bundle?) {
        brand = state?.getInt("brand") ?: 0
        when (arguments?.getString("mode")) {
            "password" -> password()
            "cards" -> wallet()
            "alerts" -> notifications()
            "rating" -> rating()
            "points" -> points()
            "language" -> info("Ngôn ngữ ứng dụng", "Giao diện SkyTrip sử dụng tiếng Việt.", "✓ Tiếng Việt", "Tiếng Việt dùng cho nhãn và hướng dẫn trong bản demo.")
            "currency" -> info("Tiền tệ hiển thị", "SkyTrip hiển thị và tính giá bằng đồng Việt Nam.", "✓ VND · Đồng Việt Nam", "Số tiền đã thanh toán được lưu cùng đơn đặt chỗ.")
            "baggage" -> {
                setup("Quy định hành lý", "Định mức cụ thể được hiển thị theo hãng và hạng vé.")
                row("Hành lý xách tay", "Mỗi chuyến có định mức riêng. Kiểm tra kích thước kiện và vật phẩm hạn chế trước ngày khởi hành.")
                row("Hành lý ký gửi", "Xem số kg kèm theo mỗi hạng vé. Có thể mua thêm hành lý theo từng hành khách và từng chặng trong bản demo.")
                row("Đơn đã xuất vé", "Vào Chi tiết đơn đặt chỗ để xem định mức hoặc nâng gói nếu đủ điều kiện.", "Về màn hình trước") { back() }
            }
            else -> {
                setup("Điều khoản & Quyền riêng tư", "SkyTrip là ứng dụng đặt vé mô phỏng với dữ liệu trên thiết bị.")
                row("Thông tin hành khách", "SkyTrip dùng thông tin liên hệ và giấy tờ để lưu hồ sơ, minh họa việc đặt vé và tạo vé điện tử.")
                row("Điều kiện giá vé", "Phí hành lý, chọn ghế, đổi chuyến và hoàn vé phụ thuộc vào hạng vé đã chọn. Mọi giao dịch sử dụng phương thức mô phỏng.")
                row("Dịch vụ đối tác", "OTP, khôi phục mật khẩu, thông báo và hỗ trợ đều xử lý trong bản demo.", "Trung tâm hỗ trợ") {
                    if (signedIn(R.id.support)) go(R.id.support)
                }
            }
        }
    }

    private fun info(title: String, message: String, label: String, detail: String) {
        setup(title, message)
        row(label, detail, "Xong") { back() }
    }

    private fun setup(title: String, message: String) {
        ui.heading.text = title
        ui.intro.text = message
    }

    private fun row(title: String, text: String, action: String? = null, perform: (() -> Unit)? = null) {
        val b = RowActionBinding.inflate(layoutInflater, ui.items, true)
        b.label.text = title
        b.detail.text = text
        b.action.isVisible = action != null
        b.action.text = action
        if (perform != null) b.action.setOnClickListener { perform() }
    }

    private fun password() {
        setup("Đổi mật khẩu", "Dùng mật khẩu từ 8 ký tự trở lên, gồm chữ và số.")
        ui.passwordForm.isVisible = true
        ui.savePassword.setOnClickListener {
            val current = ui.first.text?.toString().orEmpty()
            val next = ui.second.text?.toString().orEmpty()
            val repeated = ui.third.text?.toString().orEmpty()
            val invalid = passwordError(next)
            ui.firstBox.error = if (current.isEmpty()) "Nhập mật khẩu hiện tại." else null
            ui.secondBox.error = invalid
            ui.thirdBox.error = if (next != repeated) "Mật khẩu nhập lại chưa khớp." else null
            if (current.isEmpty() || invalid != null || next != repeated) return@setOnClickListener
            execute(ui.savePassword, onError = { failure ->
                if (failure.field == "current") ui.firstBox.error = failure.message else error(ui.error, failure.message)
            }) {
                repo.changePassword(owner, current, next)
                hideKeyboard()
                ui.first.text?.clear()
                ui.second.text?.clear()
                ui.third.text?.clear()
                alert("Cập nhật thành công", "Mật khẩu đã được cập nhật trên thiết bị.", "Về cài đặt") { back() }
            }
        }
    }

    private fun wallet() {
        setup("Phương thức thanh toán", "Thêm nhãn thẻ mẫu để thử lựa chọn mặc định. Chỉ cần bốn số minh họa.")
        ui.cardForm.isVisible = true
        ui.brands.radios(brands, brand) { brand = it }
        ui.lastFour.filters = arrayOf(android.text.InputFilter.LengthFilter(4))
        ui.lastFour.doAfterTextChanged { ui.lastFourBox.error = null }
        ui.addCard.setOnClickListener {
            val ending = ui.lastFour.value()
            if (!ending.matches(Regex("[0-9]{4}"))) { ui.lastFourBox.error = "Nhập đúng 4 chữ số mẫu."; return@setOnClickListener }
            val card = "${brands[brand]} •••• $ending"
            if (card in model.user.value.settings.demoCards) { ui.lastFourBox.error = "Thẻ mẫu đã được lưu."; return@setOnClickListener }
            execute(ui.addCard) {
                repo.preferences.addCard(owner, card)
                ui.lastFour.setText("")
                hideKeyboard()
                message("Đã thêm thẻ mẫu $card.")
            }
        }
        watch(model.user) { state ->
            ui.items.removeAllViews()
            if (state.settings.demoCards.isEmpty()) row("Chưa có thẻ mẫu", "Có thể đặt vé với ví điện tử hoặc QR mô phỏng.")
            for (card in state.settings.demoCards.sorted()) {
                row(card, if (card == state.settings.defaultCard) "Thẻ mặc định" else "Có thể đặt làm thẻ mặc định", "Tùy chọn") {
                    pick(card, listOf("Đặt làm mặc định", "Xóa thẻ mẫu")) {
                        if (it == 0) execute { repo.preferences.defaultCard(owner, card) }
                        else confirm("Xóa thẻ mẫu?", card, "Xóa") { execute { repo.preferences.removeCard(owner, card) } }
                    }
                }
            }
        }
    }

    private fun notifications() {
        setup("Tùy chọn nhận thông báo", "Cài đặt này thay đổi nội dung trong hộp thư SkyTrip trên thiết bị.")
        ui.alertForm.isVisible = true
        ui.doneSettings.setOnClickListener { back() }
        watch(model.user) { state ->
            val options = listOf(
                Triple(ui.flightAlerts, "flight", state.settings.flightAlerts),
                Triple(ui.reminders, "reminders", state.settings.reminders),
                Triple(ui.deals, "deals", state.settings.deals),
                Triple(ui.emailDeals, "email", state.settings.emailDeals)
            )
            for ((button, name, checked) in options) {
                button.setOnCheckedChangeListener(null)
                button.isChecked = checked
                button.setOnCheckedChangeListener { _, value -> execute { repo.preferences.toggle(owner, name, value) } }
            }
        }
    }

    private fun points() {
        watch(model.user) { state ->
            val bookings = state.bookings.filter { it.status == Booking.CONFIRMED }.map(repo::decode)
            val spent = memberSpending(bookings)
            setup("${pointsFor(state.account, spent)} SkyPoint", "Lịch sử điểm · Mỗi 10.000 ₫ đủ điều kiện được tính 1 SkyPoint.")
            ui.items.removeAllViews()
            if (state.account?.email == SkyRepository.DEMO_EMAIL) row("+1.250 SkyPoint", "Điểm chào mừng tài khoản demo.")
            if (bookings.isEmpty()) row("Chưa có điểm từ chuyến bay", "Điểm sẽ hiển thị sau khi bạn đặt vé.")
            for (data in bookings) row("+${data.price.total / 10_000} SkyPoint", data.selections.joinToString(" · ") { it.flight.leg.route })
            row("Ưu đãi hội viên", "Khám phá các mã đang áp dụng trong bản demo.", "Xem ưu đãi") { go(R.id.offers) }
        }
    }

    private fun rating() {
        setup("Trải nghiệm của bạn thế nào?", "Đánh giá được lưu trên thiết bị để bạn thử luồng phản hồi.")
        ui.ratingForm.isVisible = true
        val settings = model.user.value.settings
        ui.stars.rating = settings.rating.toFloat()
        ui.review.setText(settings.review)
        ui.sendRating.setOnClickListener {
            val score = ui.stars.rating.toInt()
            val text = ui.review.value()
            error(ui.error, if (score == 0) "Vui lòng chọn từ 1 đến 5 sao." else null)
            if (score == 0) return@setOnClickListener
            ui.reviewBox.error = if (text.length > 500) "Tối đa 500 ký tự." else null
            if (text.length > 500) return@setOnClickListener
            execute(ui.sendRating) {
                repo.preferences.rating(owner, score, text)
                hideKeyboard()
                alert("Đã nhận đánh giá", "Cảm ơn bạn đã chia sẻ trải nghiệm cùng SkyTrip.", "Về cài đặt") { back() }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("brand", brand)
        super.onSaveInstanceState(outState)
    }
}

class SupportFragment : SkyFragment<FragmentSupportBinding>(FragmentSupportBinding::inflate) {
    override fun bind(state: Bundle?) {
        ui.code.setText(arguments?.getString("code").orEmpty())
        ui.message.doAfterTextChanged { ui.messageBox.error = null }
        ui.code.doAfterTextChanged { ui.codeBox.error = null }
        ui.notifications.setOnClickListener { if (signedIn(R.id.notifications)) go(R.id.notifications) }
        ui.send.setOnClickListener {
            if (!signedIn()) return@setOnClickListener
            val text = ui.message.value()
            val code = ui.code.value().uppercase(Locale.ROOT)
            if (text.length !in 10..500) { ui.messageBox.error = "Nhập từ 10 đến 500 ký tự."; return@setOnClickListener }
            execute(ui.send, onError = { failure ->
                if (failure.field == "code") ui.codeBox.error = failure.message else message(failure.message.orEmpty())
            }) {
                val ref = repo.support(owner, code, text)
                hideKeyboard()
                ui.message.setText("")
                alert("Đã tiếp nhận yêu cầu", "Mã yêu cầu $ref · Xem lại trong Thông báo.", "Xem thông báo") { go(R.id.notifications) }
            }
        }
    }
}

class MembershipFragment : SkyFragment<FragmentMembershipBinding>(FragmentMembershipBinding::inflate) {
    override fun bind(state: Bundle?) {
        ui.points.setOnClickListener { if (signedIn()) options("points", "Điểm thưởng SkyPoint") }
        ui.terms.setOnClickListener { options("terms", "Điều khoản SkyTrip Club") }
        watch(model.user) { state ->
            val spent = memberSpending(state.bookings.filter { it.status == Booking.CONFIRMED }.map(repo::decode))
            ui.bannerTitle.text = membershipTier(spent)
            ui.bannerBody.text = "${pointsFor(state.account, spent)} SkyPoint · ${spent.vnd()} chi tiêu hợp lệ"
            ui.tier.text = "Hạng hiện tại: ${membershipTier(spent)}"
        }
    }
}

fun memberSpending(tickets: List<TicketData>) = tickets.sumOf { it.price.total }
fun pointsFor(account: Account?, spending: Long): Long = (if (account?.email == SkyRepository.DEMO_EMAIL) 1_250 else 0) + spending / 10_000
fun membershipTier(spending: Long) = when {
    spending >= 15_000_000 -> "Hạng Vàng"
    spending >= 5_000_000 -> "Hạng Bạc"
    else -> "Hạng Thành viên"
}

class OffersFragment : SkyFragment<FragmentOffersBinding>(FragmentOffersBinding::inflate) {
    private var filter = 0

    override fun bind(state: Bundle?) {
        filter = state?.getInt("filter") ?: 0
        val filters = listOf(ui.all, ui.domestic, ui.international, ui.saved)
        fun draw() {
            val saved = model.user.value.settings.savedPromos
            val visible = Pricing.promotions.filter { p -> when (filter) {
                1 -> p.label == "Nội địa"
                2 -> p.label == "Quốc tế"
                3 -> p.code in saved
                else -> true
            } }
            filters.forEachIndexed { index, button -> button.selected(index == filter) }
            ui.list.removeAllViews()
            for (promo in visible) {
                val row = RowPromoBinding.inflate(layoutInflater, ui.list, true)
                row.showPromo(promo)
                row.apply.text = "Xem ưu đãi"
                row.root.setOnClickListener { go(R.id.offer, bundleOf("code" to promo.code)) }
                row.apply.setOnClickListener { row.root.performClick() }
            }
            error(ui.empty, if (visible.isEmpty()) "Chưa có mã ưu đãi đã lưu." else null)
        }
        filters.forEachIndexed { index, button -> button.setOnClickListener { filter = index; draw() } }
        ui.search.setOnClickListener { go(R.id.home, remove = R.id.home) }
        ui.enable.setOnClickListener { if (signedIn()) options("alerts", "Cài đặt thông báo") }
        watch(model.user) { draw() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("filter", filter)
        super.onSaveInstanceState(outState)
    }
}

class OfferFragment : SkyFragment<FragmentOfferBinding>(FragmentOfferBinding::inflate) {
    override fun bind(state: Bundle?) {
        val promo = Pricing.promotions.firstOrNull { it.code == arguments?.getString("code") } ?: return
        ui.photo.setImageResource(if (promo.code == "FLYASIA") R.drawable.offers_asia else R.drawable.offers_hero)
        ui.photoTitle.text = promo.title
        ui.photoBody.isVisible = false
        ui.heading.text = promo.title
        ui.category.text = promo.label.uppercase(Locale.forLanguageTag("vi-VN"))
        ui.description.text = promo.description
        ui.code.text = promo.code
        ui.conditions.text = "Mỗi đơn dùng một mã. Giá giảm hiển thị trong phần chi tiết giá trước khi thanh toán.\n\n${promo.description}"
        ui.copy.setOnClickListener { copy("mã ưu đãi", promo.code) }
        ui.save.setOnClickListener {
            if (signedIn()) execute(ui.save) { repo.preferences.savePromo(owner, promo.code); message("Đã lưu mã ${promo.code}.") }
        }
        ui.apply.setOnClickListener {
            model.suggestedPromo = promo.code
            if (promo.code == "FLYASIA") model.editSearch { current ->
                current.copy(kind = TripKind.RETURN, outbound = current.outbound.copy(from = "SGN", to = "BKK"))
            }
            go(R.id.home, remove = R.id.home)
        }
        watch(model.user) { ui.save.isEnabled = promo.code !in it.settings.savedPromos }
    }
}

fun RowPromoBinding.showPromo(promo: Promotion) {
    category.text = promo.label
    title.text = promo.title
    description.text = promo.description
    code.text = promo.code
    photo.setImageResource(when (promo.code) {
        "BAYTHU2024" -> R.drawable.offers_beach
        "FLYASIA" -> R.drawable.offers_city
        "VIETJETPROMO" -> R.drawable.ic_plane
        else -> R.drawable.nav_offers
    })
}
