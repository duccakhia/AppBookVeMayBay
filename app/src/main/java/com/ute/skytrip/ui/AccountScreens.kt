package com.ute.skytrip.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.ImageView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.navigation.fragment.findNavController
import com.google.android.material.textfield.TextInputLayout
import com.ute.skytrip.R
import com.ute.skytrip.data.Account
import com.ute.skytrip.data.Passenger
import com.ute.skytrip.data.SkyRepository
import com.ute.skytrip.databinding.*
import com.ute.skytrip.model.*
import java.util.Locale

class AuthFragment : SkyFragment<FragmentAuthBinding>(FragmentAuthBinding::inflate) {
    private enum class Mode { EMAIL, PHONE, REGISTER, RECOVERY }
    private var mode = Mode.EMAIL
    private var otpShown = false
    private var leaving = false

    override fun bind(state: Bundle?) {
        mode = state?.getString("mode")?.let(Mode::valueOf) ?: Mode.EMAIL
        otpShown = state?.getBoolean("otpShown") == true
        render()
        ui.loginTab.setOnClickListener { switch(Mode.EMAIL) }
        ui.registerTab.setOnClickListener { switch(Mode.REGISTER) }
        ui.usePhone.setOnClickListener { switch(Mode.PHONE) }
        ui.useEmail.setOnClickListener { switch(Mode.EMAIL) }
        ui.recover.setOnClickListener { switch(Mode.RECOVERY) }
        ui.info.setOnClickListener { options("terms", "Điều khoản dịch vụ") }
        ui.demo.setOnClickListener {
            if (!model.seedReady.value) {
                model.seedDemo()
                return@setOnClickListener
            }
            switch(Mode.EMAIL)
            ui.email.setText(SkyRepository.DEMO_EMAIL)
            ui.password.setText(SkyRepository.DEMO_PASSWORD)
        }
        ui.getOtp.setOnClickListener {
            val invalid = if (mode == Mode.RECOVERY) emailError(ui.email.value()) else phoneError(ui.phone.value())
            if (mode == Mode.RECOVERY) ui.emailBox.error = invalid else ui.phoneBox.error = invalid
            if (invalid != null) return@setOnClickListener
            execute(ui.getOtp) {
                if (mode == Mode.PHONE && !repo.phoneAccount(ui.phone.value())) {
                    ui.phoneBox.error = "Số điện thoại chưa đăng ký."
                    return@execute
                }
                otpShown = true
                render()
                alert("Mã OTP mô phỏng", "Mã dùng trên thiết bị này là ${SkyRepository.DEMO_OTP}.")
            }
        }
        ui.submit.setOnClickListener { submit() }
        watch(model.seedReady) { ready ->
            ui.demo.isEnabled = ready
            if (ready) ui.demo.text = "Điền tài khoản demo"
        }
        watch(model.startupError) { failure ->
            if (failure != null) {
                error(ui.error, failure)
                ui.demo.isEnabled = true
                ui.demo.text = "Khởi tạo lại tài khoản demo"
            }
        }
        watch(model.user) { user ->
            if (user.owner != 0L && !leaving && findNavController().currentDestination?.id == R.id.auth) {
                leaving = true
                val dest = arguments?.getInt("after") ?: 0
                if (dest == 0) back() else go(dest, remove = R.id.auth)
            }
        }
    }

    private fun switch(value: Mode) {
        mode = value
        otpShown = false
        fields().values.forEach { it.error = null }
        ui.otp.text?.clear()
        ui.password.text?.clear()
        ui.confirmation.text?.clear()
        error(ui.error, null)
        render()
    }

    private fun render() {
        ui.loginTab.selected(mode != Mode.REGISTER)
        ui.registerTab.selected(mode == Mode.REGISTER)
        ui.nameBox.isVisible = mode == Mode.REGISTER
        ui.phoneBox.isVisible = mode == Mode.REGISTER || mode == Mode.PHONE
        ui.emailBox.isVisible = mode != Mode.PHONE
        ui.passwordBox.isVisible = mode != Mode.PHONE && (mode != Mode.RECOVERY || otpShown)
        ui.confirmationBox.isVisible = mode == Mode.REGISTER || (mode == Mode.RECOVERY && otpShown)
        ui.terms.isVisible = mode == Mode.REGISTER
        ui.getOtp.isVisible = mode != Mode.EMAIL
        ui.otpBox.isVisible = otpShown && mode != Mode.EMAIL
        ui.demo.isVisible = mode == Mode.EMAIL
        ui.usePhone.isVisible = mode == Mode.EMAIL
        ui.useEmail.isVisible = mode == Mode.PHONE || mode == Mode.RECOVERY
        ui.recover.isVisible = mode == Mode.EMAIL
        ui.submit.isVisible = mode != Mode.RECOVERY || otpShown
        ui.modeTitle.text = when (mode) {
            Mode.EMAIL -> "Sử dụng email & mật khẩu"
            Mode.PHONE -> "Xác thực số điện thoại"
            Mode.REGISTER -> "Gia nhập SkyTrip Club"
            Mode.RECOVERY -> "Khôi phục tài khoản"
        }
        ui.modeHint.text = when {
            otpShown && mode != Mode.EMAIL -> "Nhập mã demo 123456."
            mode == Mode.EMAIL -> "Tài khoản được lưu trên thiết bị."
            else -> "Xác thực mô phỏng. Mã hiển thị trong ứng dụng."
        }
        ui.submit.text = when (mode) {
            Mode.REGISTER -> "Tạo tài khoản SkyTrip"
            Mode.RECOVERY -> "Đặt lại mật khẩu mô phỏng"
            Mode.PHONE -> "Xác nhận và đăng nhập"
            Mode.EMAIL -> "Đăng nhập"
        }
    }

    private fun fields(): Map<String, TextInputLayout> = mapOf(
        "name" to ui.nameBox, "email" to ui.emailBox, "phone" to ui.phoneBox, "otp" to ui.otpBox,
        "password" to ui.passwordBox, "confirmation" to ui.confirmationBox
    )

    private fun submit() {
        val boxes = fields()
        val email = ui.email.value()
        val phone = ui.phone.value()
        val password = ui.password.text?.toString().orEmpty()
        val contact = Contact(ui.name.value(), email, phone)
        val otp = ui.otp.value()
        val current = mode
        val errors = buildMap {
            if (current == Mode.REGISTER) putAll(contactErrors(contact))
            if (current in listOf(Mode.EMAIL, Mode.RECOVERY)) emailError(email)?.let { put("email", it) }
            if (current == Mode.PHONE) phoneError(phone)?.let { put("phone", it) }
            if (current == Mode.EMAIL && (password.isEmpty() || password.length > 128)) put("password", "Nhập mật khẩu hợp lệ.")
            if (current in listOf(Mode.REGISTER, Mode.RECOVERY)) {
                passwordError(password)?.let { put("password", it) }
                if (ui.confirmation.text?.toString() != password) put("confirmation", "Mật khẩu nhập lại chưa khớp.")
            }
            if (current != Mode.EMAIL && otp != SkyRepository.DEMO_OTP) put("otp", "Nhấn Hiện mã OTP mẫu, rồi nhập đúng mã.")
        }
        boxes.forEach { (key, box) -> box.error = errors[key].takeIf { box.isVisible } }
        val needsTerms = current == Mode.REGISTER && !ui.terms.isChecked
        error(ui.error, when {
            needsTerms -> "Vui lòng đồng ý với điều kiện sử dụng."
            !otpShown && current != Mode.EMAIL -> "Nhấn Hiện mã OTP mẫu để tiếp tục."
            else -> null
        })
        if (errors.isNotEmpty() || needsTerms) {
            errors.keys.firstOrNull { boxes[it]?.isVisible == true }?.let { key ->
                boxes[key]?.editText?.requestFocus()
            }
            return
        }
        hideKeyboard()
        execute(ui.submit, onError = { failure ->
            val box = boxes[failure.field]
            if (box != null && box.isVisible) { box.error = failure.message; box.editText?.requestFocus() }
            else error(ui.error, failure.message)
        }) {
            when (current) {
                Mode.EMAIL -> repo.signIn(email, password)
                Mode.PHONE -> repo.signInOtp(phone, otp)
                Mode.REGISTER -> repo.register(contact, password, otp)
                Mode.RECOVERY -> {
                    repo.resetPassword(email, otp, password)
                    switch(Mode.EMAIL)
                    alert("Đã cập nhật mật khẩu", "Bạn có thể đăng nhập bằng mật khẩu mới trên thiết bị này.")
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("mode", mode.name)
        outState.putBoolean("otpShown", otpShown)
        super.onSaveInstanceState(outState)
    }
}

class AccountFragment : SkyFragment<FragmentAccountBinding>(FragmentAccountBinding::inflate) {
    override fun bind(state: Bundle?) {
        ui.guestHelp.setOnClickListener { options("terms", "Giới thiệu SkyTrip") }
        ui.login.setOnClickListener { go(R.id.auth) }
        ui.edit.setOnClickListener { if (signedIn(R.id.profile)) go(R.id.profile) }
        ui.membership.setOnClickListener { if (signedIn(R.id.membership)) go(R.id.membership) }
        ui.passengers.setOnClickListener { if (signedIn(R.id.passengers)) go(R.id.passengers) }
        ui.trips.setOnClickListener { go(R.id.trips) }
        ui.settings.setOnClickListener { go(R.id.settings) }
        ui.adminDashboard.setOnClickListener {
            if (model.user.value.account?.role in setOf(com.ute.skytrip.data.AccountRole.SUPER_ADMIN,
                    com.ute.skytrip.data.AccountRole.ADMIN, com.ute.skytrip.data.AccountRole.STAFF)) go(R.id.adminDashboard)
            else message("Bạn không có quyền quản trị.")
        }
        watch(model.user) { state ->
            val account = state.account
            ui.signedIn.isVisible = account != null
            ui.guest.isVisible = account == null
            ui.adminArea.isVisible = account?.role in setOf(com.ute.skytrip.data.AccountRole.SUPER_ADMIN,
                com.ute.skytrip.data.AccountRole.ADMIN, com.ute.skytrip.data.AccountRole.STAFF)
            if (account != null) {
                ui.name.text = account.name
                ui.email.text = account.email
                ui.avatar.showAvatar(account.avatar)
                val spent = memberSpending(state.bookings.filter { it.status == com.ute.skytrip.data.Booking.CONFIRMED }.map(repo::decode))
                ui.bannerTitle.text = membershipTier(spent)
                ui.bannerBody.text = "${spent.vnd()} chi tiêu hợp lệ · ${pointsFor(account, spent)} SkyPoint"
            }
        }
    }
}

class PassengersFragment : SkyFragment<FragmentPassengersBinding>(FragmentPassengersBinding::inflate) {
    override fun bind(state: Bundle?) {
        val rows = Rows(RowPassengerBinding::inflate, { p: Passenger -> p.id }) { view, row ->
            view.name.text = row.name.uppercase(Locale.forLanguageTag("vi-VN"))
            view.meta.text = "${row.birth} · ${row.gender} · ${row.nationality}"
            view.document.text = if (row.document.isBlank()) "Chưa thêm giấy tờ" else "${row.documentType} ••••${row.document.takeLast(4)}"
            view.edit.setOnClickListener { go(R.id.passenger, bundleOf("passengerId" to row.id, "title" to "Chỉnh sửa hành khách")) }
            view.delete.setOnClickListener {
                confirm("Xóa hành khách?", "Xóa ${row.name} khỏi danh bạ của bạn.", "Xác nhận xóa") {
                    execute(view.delete) { repo.deletePassenger(owner, row.id); message("Đã xóa hành khách.") }
                }
            }
        }
        ui.list.use(rows)
        ui.add.setOnClickListener { if (signedIn()) go(R.id.passenger, bundleOf("title" to "Thêm hành khách")) }
        watch(model.user) { state ->
            rows.submitList(state.passengers)
            ui.count.text = "${state.passengers.size} hành khách đã lưu"
            error(ui.empty, if (state.passengers.isEmpty()) "Danh bạ đang trống. Thêm hồ sơ để điền nhanh khi đặt vé." else null)
        }
    }
}

class PersonEditorFragment : SkyFragment<FragmentPersonEditorBinding>(FragmentPersonEditorBinding::inflate) {
    private var gender = "Khác"
    private var documentType = "CCCD"
    private var avatarUri = ""
    private val genders = listOf("Nam", "Nữ", "Khác")
    private val documentTypes = listOf("CCCD", "Hộ chiếu")
    private val pickImage = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@registerForActivityResult
        try {
            requireContext().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            avatarUri = uri.toString()
            ui.avatar.showAvatar(avatarUri)
        } catch (_: SecurityException) {
            message("Không thể giữ quyền đọc ảnh này. Hãy chọn ảnh khác.")
        }
    }

    override fun bind(state: Bundle?) {
        val profile = findNavController().currentDestination?.id == R.id.profile
        val slot = arguments?.getInt("slot", -1) ?: -1
        val id = arguments?.getLong("passengerId") ?: 0L
        val account = model.user.value.account
        val draft = model.draft.value
        ui.photoArea.isVisible = profile
        ui.contact.isVisible = profile
        ui.identity.isVisible = !profile
        ui.savePerson.isVisible = !profile && slot >= 0 && owner > 0L
        ui.contextLabel.text = when {
            profile -> "HỒ SƠ SKYTRIP"
            slot >= 0 -> "HÀNH KHÁCH ${slot + 1} · ${draft?.search?.people?.getOrNull(slot).orEmpty()}"
            else -> "DANH BẠ HÀNH KHÁCH"
        }
        if (profile && account == null) {
            watch(model.user) { user ->
                if (!user.ready) return@watch
                if (user.account == null) back()
                else if (ui.name.value().isEmpty()) {
                    fillProfile(user.account)
                    drawRadios()
                }
            }
        }
        if (state != null) {
            gender = state.getString("gender", "Khác")
            documentType = state.getString("documentType", "CCCD")
            avatarUri = state.getString("avatar", "")
        } else when {
            profile && account != null -> fillProfile(account)
            slot >= 0 -> draft?.people?.getOrNull(slot)?.let(::fill)
            id > 0 -> execute {
                repo.getPassenger(owner, id)?.person?.let { fill(it); drawRadios() }
            }
            else -> ui.nationality.setText("Việt Nam")
        }
        ui.avatar.showAvatar(avatarUri)
        drawRadios()
        ui.pickAvatar.setOnClickListener { pickImage.launch(arrayOf("image/*")) }
        ui.cancel.setOnClickListener { back() }
        ui.save.setOnClickListener {
            val person = Person(ui.name.value(), ui.birth.value(), gender, ui.nationality.value(), documentType,
                ui.document.value().uppercase(Locale.ROOT))
            val contact = Contact(person.name, ui.email.value(), ui.phone.value())
            val current = model.draft.value
            val errors = personErrors(person, current?.search?.people?.getOrNull(slot),
                current?.search?.legs?.firstOrNull()?.date?.date() ?: today(),
                current?.search?.legs?.lastOrNull()?.date?.date() ?: today()).toMutableMap()
            if (profile) {
                errors.putAll(contactErrors(contact))
                if (person.birth.isEmpty()) errors.remove("birth")
            }
            if (!profile && slot >= 0 && current?.people?.withIndex()?.any {
                    it.index != slot && it.value.name.equals(person.name, true) && it.value.birth == person.birth
                } == true) errors["name"] = "Hành khách này đã được chọn."
            val boxes = mapOf("name" to ui.nameBox, "birth" to ui.birthBox, "nationality" to ui.nationalityBox,
                "document" to ui.documentBox, "email" to ui.emailBox, "phone" to ui.phoneBox)
            boxes.forEach { (key, field) -> field.error = errors[key] }
            if (errors.isNotEmpty()) {
                boxes[errors.keys.first()]?.editText?.requestFocus()
                return@setOnClickListener
            }
            execute(ui.save, onError = { fail ->
                boxes[fail.field]?.let { it.error = fail.message } ?: error(ui.error, fail.message)
            }) {
                when {
                    profile -> repo.editProfile(owner, contact, person, avatarUri)
                    slot >= 0 -> {
                        if (ui.savePerson.isChecked && owner != 0L) repo.savePassenger(owner, 0, person)
                        model.editDraft { d -> d.copy(people = d.people.toMutableList().apply { set(slot, person) }) }
                    }
                    else -> if (owner != 0L) repo.savePassenger(owner, id, person)
                }
                back()
            }
        }
    }

    private fun fillProfile(account: Account) {
        avatarUri = account.avatar
        fill(Person(account.name, account.birth, account.gender, account.nationality))
        ui.email.setText(account.email)
        ui.phone.setText(account.phone)
        ui.avatar.showAvatar(avatarUri)
    }

    private fun fill(person: Person) {
        ui.name.setText(person.name)
        ui.birth.setText(person.birth)
        ui.nationality.setText(person.nationality)
        ui.document.setText(person.document)
        gender = person.gender
        documentType = person.documentType
    }

    private fun drawRadios() {
        ui.gender.radios(genders, genders.indexOf(gender), true) { gender = genders[it] }
        ui.kind.radios(documentTypes, documentTypes.indexOf(documentType), true) { documentType = documentTypes[it] }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("gender", gender)
        outState.putString("documentType", documentType)
        outState.putString("avatar", avatarUri)
        super.onSaveInstanceState(outState)
    }
}

fun ImageView.showAvatar(uri: String) {
    if (uri.isBlank()) { setImageResource(R.drawable.profile_demo); return }
    try {
        setImageURI(Uri.parse(uri))
        if (drawable == null) setImageResource(R.drawable.profile_demo)
    } catch (_: SecurityException) { setImageResource(R.drawable.profile_demo) }
}
