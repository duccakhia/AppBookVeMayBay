package com.ute.skytrip.model

import android.util.Patterns
import java.time.LocalDate
import java.time.Period
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

private val dateFormat = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT)

fun birthDate(value: String): LocalDate? = runCatching { LocalDate.parse(value.trim(), dateFormat) }.getOrNull()
fun normalizedPhone(value: String): String {
    val clean = value.filter { it.isDigit() }
    return if (value.trim().startsWith("+84")) "0" + clean.drop(2) else clean
}
fun nameError(value: String) = if (value.trim().length in 2..80 && value.any { it.isLetter() } &&
    value.all { it.isLetter() || it.isWhitespace() || it in "-.’'" }) null else "Nhập họ tên hợp lệ."
fun emailError(value: String) = if (Patterns.EMAIL_ADDRESS.matcher(value.trim()).matches() && value.length <= 150) null else "Nhập địa chỉ email hợp lệ."
fun phoneError(value: String) = if (normalizedPhone(value).matches(Regex("0[0-9]{9}"))) null else "Nhập số điện thoại Việt Nam gồm 10 chữ số."
fun passwordError(value: String) = if (value.length in 8..128 && value.any(Char::isDigit) && value.any(Char::isLetter)) null else "Dùng từ 8 đến 128 ký tự, gồm chữ và số."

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
