package com.ute.skytrip.data

import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.room.withTransaction
import com.google.gson.Gson
import com.ute.skytrip.model.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

class SkyException(val field: String?, message: String) : IllegalStateException(message)
class SkyRepository(context: Context) {
    private val db = Room.databaseBuilder(context, SkyDatabase::class.java, "skytrip.db")
        .addMigrations(SkyDatabase.MIGRATION_1_2, SkyDatabase.MIGRATION_2_3).build()
    private val dao = db.dao()
    val preferences = Preferences(context)
    val gson = Gson()

    companion object {
        const val DEMO_EMAIL = "demo@skytrip.vn"
        const val DEMO_PASSWORD = "SkyTrip123"
        const val DEMO_PHONE = "0905123456"
        const val DEMO_OTP = "123456"
        private val random = SecureRandom()
    }

    fun account(id: Long) = flow { requireOwner(id); emitAll(dao.watchAccount(id)) }
    fun passengers(owner: Long) = flow { requireOwner(owner); emitAll(dao.watchPassengers(owner)) }
    fun bookings(owner: Long) = flow { requireOwner(owner); emitAll(dao.watchBookings(owner)) }
    fun booking(owner: Long, code: String) = flow { requireOwner(owner); emitAll(dao.watchBooking(owner, code)) }
    fun alerts(owner: Long) = flow { requireOwner(owner); emitAll(dao.watchAlerts(owner)) }
    fun adminAccounts(actor: Long, query: String = "", role: String? = null) = flow {
        requirePermission(actor, Permission.MANAGE_USERS)
        emitAll(dao.filterAdminAccounts(query.trim(), role))
    }
    fun adminBookings(actor: Long, query: String = "", status: String? = null) = flow {
        requirePermission(actor, Permission.VIEW_BOOKINGS)
        emitAll(dao.filterAllBookings(query.trim(), status))
    }
    fun adminStats(actor: Long): Flow<AdminStats> = flow {
        requirePermission(actor, Permission.VIEW_DASHBOARD)
        emitAll(combine(dao.watchAdminCounts(), dao.watchAllRawBookings()) { counts, bookings ->
            val revenue = bookings.asSequence().filter { it.status == Booking.CONFIRMED }
                .sumOf { runCatching { gson.fromJson(it.payload, TicketData::class.java).price.total }.getOrDefault(0L) }
            AdminStats(counts.accounts, counts.superAdmins + counts.admins, counts.staff, counts.bookings,
                counts.confirmed, counts.cancelled, revenue, counts.flights, counts.activeFlights)
        })
    }
    fun adminActivity(actor: Long, limit: Int = 100): Flow<List<ActivityLog>> = flow {
        requirePermission(actor, Permission.VIEW_ACTIVITY_LOGS)
        emitAll(dao.watchActivityLogs(limit.coerceIn(1, 500)))
    }
    fun adminAirports(actor: Long, query: String = "") = flow {
        requirePermission(actor, Permission.MANAGE_CATALOG); emitAll(dao.watchAirports(query.trim()))
    }
    fun adminAirlines(actor: Long, query: String = "") = flow {
        requirePermission(actor, Permission.MANAGE_CATALOG); emitAll(dao.watchAirlines(query.trim()))
    }
    fun adminRoutes(actor: Long) = flow {
        requirePermission(actor, Permission.MANAGE_CATALOG); emitAll(dao.watchActiveRoutes())
    }
    fun adminManagedFlights(actor: Long, query: String = "") = flow {
        requirePermission(actor, Permission.MANAGE_CATALOG); emitAll(dao.watchManagedFlights(query.trim()))
    }
    fun availableFlights(leg: Leg): Flow<List<Flight>> = flow {
        val static = Catalog.flights(leg)
        emitAll(dao.watchAvailableManagedFlights(leg.from, leg.to, leg.date,
            now().toString()).combine(kotlinx.coroutines.flow.flowOf(static)) { managed, base ->
            base + managed.mapNotNull { row ->
                val route = dao.route(row.routeId) ?: return@mapNotNull null
                val airline = dao.airline(row.airlineCode) ?: return@mapNotNull null
                val departure = runCatching { java.time.LocalDateTime.parse(row.departure) }.getOrNull() ?: return@mapNotNull null
                val arrival = runCatching { java.time.LocalDateTime.parse(row.arrival) }.getOrNull() ?: return@mapNotNull null
                Flight(Leg(route.fromCode, route.toCode, departure.toLocalDate().toString()), row.airlineCode,
                    row.flightNumber, row.departure, row.arrival, java.time.Duration.between(departure, arrival).toMinutes().toInt(),
                    0, row.price, "T1", "01")
            }
        })
    }
    suspend fun saveAirport(actor: Long, row: AirportEntity) = db.withTransaction {
        requirePermission(actor, Permission.MANAGE_CATALOG)
        if (!row.code.matches(Regex("[A-Z0-9]{3}") ) || row.name.isBlank() || row.city.isBlank() || row.country.isBlank())
            throw SkyException(null, "Mã IATA 3 ký tự, tên sân bay, thành phố và quốc gia là bắt buộc.")
        val old = dao.watchAirports("").first().firstOrNull { it.code == row.code }
        if (old == null) dao.insertAirport(row) else dao.updateAirport(row)
        logActivity(actor, if (old == null) "AIRPORT_CREATED" else "AIRPORT_UPDATED", "airport", row.code, "${row.code} · ${row.name}")
        refreshCatalog()
    }
    suspend fun saveAirline(actor: Long, row: AirlineEntity) = db.withTransaction {
        requirePermission(actor, Permission.MANAGE_CATALOG)
        if (!row.code.matches(Regex("[A-Z0-9]{2,3}") ) || row.name.isBlank() || row.country.isBlank() || row.carryOnKg !in 0..50)
            throw SkyException(null, "Mã hãng, tên, quốc gia và hành lý hợp lệ là bắt buộc.")
        val old = dao.airline(row.code)
        if (old == null) dao.insertAirline(row) else dao.updateAirline(row)
        logActivity(actor, if (old == null) "AIRLINE_CREATED" else "AIRLINE_UPDATED", "airline", row.code, "${row.code} · ${row.name}")
        refreshCatalog()
    }
    suspend fun saveRoute(actor: Long, row: RouteEntity) = db.withTransaction {
        requirePermission(actor, Permission.MANAGE_CATALOG)
        if (row.fromCode == row.toCode || row.durationMinutes !in 20..1440 || row.distanceKm < 0 ||
            dao.airport(row.fromCode) == null || dao.airport(row.toCode) == null)
            throw SkyException(null, "Tuyến bay cần hai sân bay khác nhau và thời gian bay hợp lệ.")
        if (row.id == 0L) dao.insertRoute(row) else dao.updateRoute(row)
        logActivity(actor, if (row.id == 0L) "ROUTE_CREATED" else "ROUTE_UPDATED", "route", "${row.fromCode}-${row.toCode}", "Tuyến ${row.fromCode} → ${row.toCode}")
    }
    suspend fun saveManagedFlight(actor: Long, row: ManagedFlight) = db.withTransaction {
        requirePermission(actor, Permission.MANAGE_CATALOG)
        val dep = runCatching { java.time.LocalDateTime.parse(row.departure) }.getOrNull()
        val arr = runCatching { java.time.LocalDateTime.parse(row.arrival) }.getOrNull()
        val route = dao.route(row.routeId)
        if (row.flightNumber.isBlank() || route == null || dao.airline(row.airlineCode) == null || dep == null || arr == null ||
            !arr.isAfter(dep) || row.price <= 0 || row.totalSeats !in 1..1000)
            throw SkyException(null, "Kiểm tra mã chuyến, hãng, tuyến, ngày giờ đến/đi, giá và số ghế.")
        if (row.id == 0L) dao.insertManagedFlight(row) else dao.updateManagedFlight(row)
        logActivity(actor, if (row.id == 0L) "FLIGHT_CREATED" else "FLIGHT_UPDATED", "flight", row.flightNumber, "${row.flightNumber} · ${route.fromCode} → ${route.toCode}")
    }
    suspend fun setManagedFlightStatus(actor: Long, id: Long, status: String) = db.withTransaction {
        requirePermission(actor, Permission.MANAGE_CATALOG)
        val row = dao.managedFlight(id) ?: throw SkyException(null, "Không tìm thấy chuyến bay.")
        if (status !in setOf(ManagedFlight.ACTIVE, ManagedFlight.CANCELLED, ManagedFlight.INACTIVE)) throw SkyException(null, "Trạng thái chuyến không hợp lệ.")
        dao.updateManagedFlight(row.copy(status = status))
        logActivity(actor, "FLIGHT_STATUS_CHANGED", "flight", row.flightNumber, "${row.flightNumber}: ${row.status} → $status")
    }
    private suspend fun refreshCatalog() {
        val airports = dao.watchActiveAirports().first().map { Airport(it.code, it.city, it.name, it.country) }
        val airlines = dao.watchActiveAirlines().first().map { Airline(it.code, it.name, it.aircraft, it.carryOnKg) }
        Catalog.replaceManagedCatalog(airports, airlines)
    }
    private suspend fun seedCatalog() {
        Catalog.airports.forEach { dao.seedAirport(AirportEntity(it.code, it.name, it.city, it.country)) }
        Catalog.airlines.forEach { dao.seedAirline(AirlineEntity(it.code, it.name,
            if (it.code == "VN" || it.code == "VJ" || it.code == "QH") "VN" else "VN", it.aircraft, it.carryOnKg)) }
        listOf(Triple("DAD", "HAN", 90), Triple("HAN", "SGN", 130), Triple("DAD", "SGN", 85),
            Triple("SGN", "PQC", 60), Triple("SGN", "CXR", 65)).forEach { (from, to, minutes) ->
            dao.seedRoute(RouteEntity(fromCode = from, toCode = to, durationMinutes = minutes))
        }
        refreshCatalog()
    }
    private suspend fun requirePermission(actor: Long, permission: Permission): Account {
        requireOwner(actor)
        val account = dao.account(actor) ?: throw SkyException(null, "Vui lòng đăng nhập lại.")
        if (!PermissionChecker.allows(account.role, permission)) throw SkyException(null, "Bạn không có quyền thực hiện thao tác này.")
        return account
    }
    private suspend fun requireOwner(owner: Long) {
        val account = if (owner > 0L && preferences.accountId.first() == owner) dao.account(owner) else null
        if (account == null || !account.isActive) {
            throw SkyException(null, "Phiên tài khoản không hợp lệ hoặc đã hết hạn.")
        }
    }
    suspend fun setAccountRole(actor: Long, target: Long, role: String) = db.withTransaction {
        val operator = requirePermission(actor, Permission.MANAGE_USERS)
        if (role !in AccountRole.all) throw SkyException(null, "Vai trò không hợp lệ.")
        if (target == actor) throw SkyException(null, "Không thể thay đổi vai trò phiên đang đăng nhập.")
        val targetAccount = dao.account(target) ?: throw SkyException(null, "Không tìm thấy tài khoản.")
        if (operator.role != AccountRole.SUPER_ADMIN && (targetAccount.role != AccountRole.USER || role != AccountRole.USER)) {
            throw SkyException(null, "Chỉ SUPER_ADMIN được quản lý vai trò Admin/Staff.")
        }
        if (targetAccount.role == AccountRole.SUPER_ADMIN && operator.role != AccountRole.SUPER_ADMIN) {
            throw SkyException(null, "Không thể thay đổi SUPER_ADMIN.")
        }
        if (targetAccount.role == AccountRole.SUPER_ADMIN && role != AccountRole.SUPER_ADMIN &&
            dao.countRole(AccountRole.SUPER_ADMIN) <= 1) throw SkyException(null, "Không thể hạ quyền SUPER_ADMIN cuối cùng.")
        if (targetAccount.role != role) {
            dao.setRole(target, role)
            logActivity(actor, "ROLE_CHANGED", "account", target.toString(), "Đổi vai trò ${targetAccount.role} → $role cho tài khoản #$target")
        }
    }
    suspend fun setAccountActive(actor: Long, target: Long, active: Boolean) = db.withTransaction {
        val operator = requirePermission(actor, Permission.MANAGE_USERS)
        if (actor == target) throw SkyException(null, "Không thể khóa tài khoản đang đăng nhập.")
        val targetAccount = dao.account(target) ?: throw SkyException(null, "Không tìm thấy tài khoản.")
        if (operator.role != AccountRole.SUPER_ADMIN && targetAccount.role != AccountRole.USER) {
            throw SkyException(null, "ADMIN chỉ được khóa hoặc mở khóa tài khoản USER.")
        }
        if (targetAccount.role == AccountRole.SUPER_ADMIN) throw SkyException(null, "Không thể khóa tài khoản SUPER_ADMIN.")
        if (targetAccount.isActive != active) {
            dao.setAccountActive(target, active)
            logActivity(actor, if (active) "ACCOUNT_UNLOCKED" else "ACCOUNT_LOCKED", "account", target.toString(),
                "${if (active) "Mở khóa" else "Khóa"} tài khoản #$target")
        }
    }

    suspend fun adminCancelBooking(actor: Long, code: String, reason: String) = db.withTransaction {
        requirePermission(actor, Permission.UPDATE_BOOKING_STATUS)
        val booking = dao.bookingByCode(code) ?: throw SkyException(null, "Không tìm thấy đơn đặt chỗ.")
        if (booking.status != Booking.CONFIRMED) throw SkyException(null, "Chỉ đơn đã xác nhận mới có thể hủy.")
        val ticket = decode(booking)
        if (!canManage(booking, ticket)) throw SkyException(null, "Không thể hủy sau giờ khóa hoặc khi đã check-in.")
        val note = "Hủy bởi ${dao.account(actor)?.role ?: "nhân viên"}: ${reason.trim().ifBlank { "Xử lý hỗ trợ" }}"
        dao.updateBooking(booking.copy(status = Booking.CANCELLED, payload = gson.toJson(ticket.copy(services = ticket.services + note))))
        logActivity(actor, "BOOKING_CANCELLED", "booking", code, "$note · tài khoản chủ đơn ${booking.owner}")
        alert(booking.owner, "Giao dịch", "Đơn đã được hủy", "Đơn $code · $note", code)
    }

    private suspend fun logActivity(actorId: Long?, action: String, targetType: String, targetId: String, summary: String) {
        val actor = actorId?.let { dao.account(it) }
        dao.addActivityLog(ActivityLog(actorId = actorId, actorName = actor?.name ?: "Hệ thống",
            actorRole = actor?.role ?: "SYSTEM", action = action, targetType = targetType,
            targetId = targetId, createdAt = System.currentTimeMillis(), summary = summary.take(240)))
    }
    fun decode(booking: Booking): TicketData = gson.fromJson(booking.payload, TicketData::class.java)

    suspend fun seedDemo() {
        seedCatalog()
        dao.byEmail(DEMO_EMAIL)?.let { existing ->
            if (existing.role != AccountRole.SUPER_ADMIN) db.withTransaction {
                dao.setRole(existing.id, AccountRole.SUPER_ADMIN)
                logActivity(existing.id, "ROLE_BOOTSTRAP", "account", existing.id.toString(), "Cấp vai trò SUPER_ADMIN cho tài khoản demo")
            }
            return
        }
        val secret = hash(DEMO_PASSWORD)
        db.withTransaction {
            val owner = dao.addAccount(Account(
                name = "Nguyễn Văn An", email = DEMO_EMAIL, phone = DEMO_PHONE, secret = secret,
                birth = "15/08/1990", gender = "Nam", role = AccountRole.SUPER_ADMIN
            ))
            if (owner == -1L) return@withTransaction
            logActivity(owner, "DEMO_ADMIN_CREATED", "account", owner.toString(), "Khởi tạo tài khoản SUPER_ADMIN demo")
            val an = Person("Nguyễn Văn An", "15/08/1990", "Nam")
            val mai = Person("Trần Thị Mai", "22/11/1994", "Nữ")
            val child = Person("Nguyễn Minh Anh", today().minusYears(8).shortDate(), "Nữ")
            for (person in listOf(an, mai, child)) dao.addPassenger(passenger(owner, 0, person))
            val current = now()
            val near = (0L..1L).flatMap { day ->
                Catalog.flights(Leg("DAD", "HAN", today().plusDays(day).toString()))
            }.minBy { it.takeoff }.takeIf { it.takeoff.isAfter(current.plusHours(1)) }
                ?: (0L..1L).flatMap { day ->
                    Catalog.flights(Leg("DAD", "HAN", today().plusDays(day).toString()), current.plusHours(1))
                }.minBy { it.takeoff }
            val history = listOf(
                Triple("SK789VN", near, Booking.CONFIRMED),
                Triple("SK831HT", Catalog.flights(Leg("HAN", "SGN", today().minusDays(4).toString()), null).first(), Booking.CONFIRMED),
                Triple("SK253HU", Catalog.flights(Leg("SGN", "PQC", today().plusDays(3).toString())).first(), Booking.CANCELLED)
            )
            history.forEachIndexed { index, (code, flight, status) ->
                val fare = Fare.STANDARD
                val free = (cabinSeats(fare) - blockedSeats(flight, fare)).first { it.startsWith("14") }
                val selection = Selection(flight, fare, listOf(free), listOf(0))
                val data = TicketData(listOf(selection), listOf(an), listOf("Người lớn"), Contact(an.name, DEMO_EMAIL, DEMO_PHONE),
                    "", "Ví điện tử", Pricing.quote(listOf(selection), listOf("Người lớn")))
                dao.addBooking(Booking(code, owner, "seed-$code", status, System.currentTimeMillis() - index * 86_400_000L, gson.toJson(data)))
            }
            alert(owner, "Chuyến bay", "Nhắc nhở làm thủ tục", "Bạn có thể check-in trực tuyến trong vòng 24 giờ trước chuyến ${near.number}.", "SK789VN")
            alert(owner, "Khuyến mãi", "Ưu đãi vé bay nội địa", Pricing.promotions.first().description, coupon = "BAYTHU2024")
            alert(owner, "SkyPoint", "Chào mừng đến SkyTrip Club", "Tài khoản demo có 1.250 SkyPoint để khám phá các quyền lợi.")
        }
    }

    suspend fun signIn(email: String, password: String) {
        val account = dao.byEmail(email.trim().lowercase(Locale.ROOT))
        if (account == null || !matches(password, account.secret)) throw SkyException("password", "Email hoặc mật khẩu không đúng.")
        if (!account.isActive) throw SkyException("email", "Tài khoản đang bị khóa. Hãy liên hệ bộ phận hỗ trợ.")
        preferences.signIn(account.id)
        if (account.role != AccountRole.USER) logActivity(account.id, "ADMIN_SIGN_IN", "account", account.id.toString(), "Đăng nhập ${account.role}")
    }

    suspend fun phoneAccount(phone: String): Boolean = dao.byPhone(normalizedPhone(phone)) != null

    suspend fun signInOtp(phone: String, code: String) {
        checkOtp(code)
        val account = dao.byPhone(normalizedPhone(phone)) ?: throw SkyException("phone", "Số điện thoại chưa đăng ký.")
        if (!account.isActive) throw SkyException("phone", "Tài khoản đang bị khóa. Hãy liên hệ bộ phận hỗ trợ.")
        preferences.signIn(account.id)
        if (account.role != AccountRole.USER) logActivity(account.id, "ADMIN_SIGN_IN", "account", account.id.toString(), "Đăng nhập ${account.role} qua OTP mô phỏng")
    }

    suspend fun signOut() {
        val actor = preferences.accountId.first()
        dao.account(actor)?.takeIf { it.role != AccountRole.USER }?.let {
            logActivity(actor, "ADMIN_SIGN_OUT", "account", actor.toString(), "Đăng xuất ${it.role}")
        }
        preferences.signOut()
    }

    suspend fun register(contact: Contact, password: String, otp: String) {
        contactErrors(contact).entries.firstOrNull()?.let { throw SkyException(it.key, it.value) }
        passwordError(password)?.let { throw SkyException("password", it) }
        checkOtp(otp)
        val email = contact.email.trim().lowercase(Locale.ROOT)
        val phone = normalizedPhone(contact.phone)
        val secret = hash(password)
        val id = db.withTransaction {
            if (dao.byEmail(email) != null) throw SkyException("email", "Email đã đăng ký.")
            if (dao.byPhone(phone) != null) throw SkyException("phone", "Số điện thoại đã đăng ký.")
            val owner = dao.addAccount(Account(name = contact.name.trim(), email = email, phone = phone, secret = secret))
            check(owner != -1L)
            logActivity(owner, "ACCOUNT_REGISTERED", "account", owner.toString(), "Tạo tài khoản User")
            alert(owner, "Khuyến mãi", "Chào mừng đến với SkyTrip", Pricing.promotions.first { it.code == "SKYWELCOME" }.description, coupon = "SKYWELCOME")
            owner
        }
        preferences.signIn(id)
    }

    suspend fun resetPassword(email: String, code: String, password: String) {
        checkOtp(code)
        passwordError(password)?.let { throw SkyException("password", it) }
        val normalized = email.trim().lowercase(Locale.ROOT)
        val secret = hash(password)
        db.withTransaction {
            val current = dao.byEmail(normalized) ?: throw SkyException("email", "Email chưa được đăng ký trên thiết bị này.")
            dao.updateAccount(current.copy(secret = secret))
        }
    }

    suspend fun changePassword(owner: Long, previous: String, next: String) {
        requireOwner(owner)
        val account = dao.account(owner) ?: throw SkyException(null, "Vui lòng đăng nhập lại.")
        if (!matches(previous, account.secret)) throw SkyException("current", "Mật khẩu hiện tại không đúng.")
        val secret = hash(next)
        db.withTransaction {
            val current = dao.account(owner) ?: return@withTransaction
            if (current.secret != account.secret) throw SkyException("current", "Mật khẩu đã thay đổi. Hãy thử lại.")
            dao.updateAccount(current.copy(secret = secret))
        }
    }

    suspend fun editProfile(owner: Long, contact: Contact, person: Person, avatar: String) {
        requireOwner(owner)
        val email = contact.email.trim().lowercase(Locale.ROOT)
        val phone = normalizedPhone(contact.phone)
        db.withTransaction {
            val account = dao.account(owner) ?: throw SkyException(null, "Vui lòng đăng nhập lại.")
            if (dao.byEmail(email)?.id?.let { it != owner } == true) throw SkyException("email", "Email đã được sử dụng.")
            if (dao.byPhone(phone)?.id?.let { it != owner } == true) throw SkyException("phone", "Số điện thoại đã được sử dụng.")
            dao.updateAccount(account.copy(name = contact.name.trim(), email = email, phone = phone,
                birth = person.birth.trim(), gender = person.gender, nationality = person.nationality.trim(), avatar = avatar))
        }
    }

    suspend fun getPassenger(owner: Long, id: Long): Passenger? {
        requireOwner(owner)
        return dao.passenger(owner, id)
    }
    suspend fun savePassenger(owner: Long, id: Long, person: Person) {
        requireOwner(owner)
        val row = passenger(owner, id, person)
        db.withTransaction {
            if (id == 0L) dao.addPassenger(row)
            else if (dao.passenger(owner, id) != null) dao.updatePassenger(row)
        }
    }
    suspend fun deletePassenger(owner: Long, id: Long) { requireOwner(owner); dao.deletePassenger(owner, id) }

    suspend fun occupied(flight: Flight, except: String = ""): Set<String> = dao.activeBookings()
        .asSequence().filter { it.code != except }.flatMap { decode(it).selections }
        .filter { it.flight.key == flight.key }.flatMap { it.seats }.filter { it.isNotBlank() }.toSet()

    suspend fun confirm(owner: Long, draft: Draft, initialStatus: String = Booking.CONFIRMED): Booking = db.withTransaction {
        if (initialStatus !in setOf(Booking.PENDING, Booking.CONFIRMED)) {
            throw SkyException(null, "Trạng thái tạo đơn không hợp lệ.")
        }
        requireOwner(owner)
        dao.fromAttempt(draft.key)?.let {
            if (it.owner == owner) return@withTransaction it
            throw SkyException(null, "Phiên đặt vé đã thay đổi.")
        }
        if (owner <= 0 || dao.account(owner) == null) throw SkyException(null, "Hãy đăng nhập để lưu đơn đặt chỗ.")
        val categories = draft.search.people
        val selections = draft.selected
        if (!draft.accepted || draft.search.errors().isNotEmpty() || selections.map { it.flight.leg } != draft.search.legs ||
            selections.any { it.flight.takeoff <= now() } ||
            selections.zipWithNext().any { (first, second) -> second.flight.takeoff < first.flight.landing.plusMinutes(60) }) {
            throw SkyException(null, "Hành trình đã thay đổi hoặc hết giờ đặt. Kiểm tra lại trước khi thanh toán.")
        }
        if (contactErrors(draft.contact).isNotEmpty() || draft.people.size != categories.size ||
            draft.people.zip(categories).any { (person, category) ->
                personErrors(person, category, selections.first().flight.leg.date.date(), selections.last().flight.leg.date.date()).isNotEmpty()
            }) throw SkyException(null, "Kiểm tra thông tin người liên hệ và hành khách.")
        val assigned = selections.map { assignSeats(it, categories) }
        val price = Pricing.quote(assigned, categories, draft.coupon)
        if (draft.coupon.isNotEmpty() && price.discount == 0L) throw SkyException("coupon", "Mã ưu đãi chưa đủ điều kiện.")
        val data = TicketData(assigned, draft.people, categories, draft.contact, draft.coupon, draft.payment, price)
        repeat(8) {
            val code = "SK" + (1..6).map { "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[random.nextInt(32)] }.joinToString("")
            val booking = Booking(
                code = code,
                owner = owner,
                attempt = draft.key,
                status = initialStatus,
                createdAt = System.currentTimeMillis(),
                payload = gson.toJson(data)
            )

            if (dao.addBooking(booking) != -1L) {
                if (initialStatus == Booking.PENDING) {
                    alert(
                        owner,
                        "Giao dịch",
                        "Đơn đang chờ thanh toán",
                        "Đơn $code đã được lưu. Số tiền cần thanh toán: ${price.total.vnd()}.",
                        code
                    )
                } else {
                    alert(
                        owner,
                        "Giao dịch",
                        "Xuất vé điện tử thành công",
                        "Đơn $code đã xác nhận với tổng ${price.total.vnd()}.",
                        code
                    )
                }

                return@withTransaction booking
            }
        }
        throw SkyException(null, "Chưa cấp được mã đặt chỗ. Hãy thử lại.")
    }

    suspend fun confirmPending(owner: Long, code: String) =
        change(owner, code) { booking, data ->

            // Bấm lại trên đơn đã xác nhận thì không cập nhật lần nữa.
            if (booking.status == Booking.CONFIRMED) {
                return@change
            }

            if (booking.status != Booking.PENDING) {
                throw SkyException(
                    null,
                    "Chỉ có thể thanh toán đơn đang chờ thanh toán."
                )
            }

            if (data.selections.any { it.flight.takeoff <= now() }) {
                throw SkyException(
                    null,
                    "Chuyến bay đã đến giờ khởi hành. Không thể thanh toán."
                )
            }

            val history = "Đã thanh toán mô phỏng và xác nhận đơn $code"

            val updatedData = data.copy(
                services = data.services + history
            )

            dao.updateBooking(
                booking.copy(
                    status = Booking.CONFIRMED,
                    payload = gson.toJson(updatedData)
                )
            )

            alert(
                owner,
                "Giao dịch",
                "Đã xác nhận đặt vé",
                history,
                code
            )
        }

    suspend fun cancel(owner: Long, code: String, reason: String) =
        change(owner, code) { booking, data ->

            when (booking.status) {
                Booking.PENDING -> Unit

                Booking.CONFIRMED -> requireUpcoming(booking, data)

                else -> throw SkyException(
                    null,
                    "Đơn này không còn được phép hủy."
                )
            }

            val history = "Đã hủy đơn $code • $reason"

            dao.updateBooking(
                booking.copy(
                    status = Booking.CANCELLED,
                    payload = gson.toJson(
                        data.copy(services = data.services + history)
                    )
                )
            )

            alert(
                owner,
                "Giao dịch",
                "Đã hủy đơn",
                history,
                code
            )
        }

    suspend fun checkIn(owner: Long, code: String, index: Int) = change(owner, code) { booking, data ->
        val selection = data.selections.getOrNull(index) ?: throw SkyException(null, "Không tìm thấy chặng bay.")
        if (index in data.checkedIn) return@change
        if (booking.status != Booking.CONFIRMED || !checkInOpen(selection.flight)) {
            throw SkyException(null, "Check-in mở từ 24 giờ đến 60 phút trước khi khởi hành.")
        }
        val revised = data.copy(checkedIn = data.checkedIn + index)
        dao.updateBooking(booking.copy(payload = gson.toJson(revised)))
        alert(owner, "Chuyến bay", "Check-in thành công", "Thẻ lên máy bay chặng ${selection.flight.number} đã sẵn sàng.", code)
    }

    suspend fun refund(owner: Long, code: String, reason: String) = change(owner, code) { booking, data ->
        requireUpcoming(booking, data)
        val amount = refundAmount(data) ?: throw SkyException(null, "Hành trình chứa hạng vé không hỗ trợ hoàn tiền.")
        val message = "Đã hoàn mô phỏng ${amount.vnd()} • $reason"
        dao.updateBooking(booking.copy(status = Booking.REFUNDED, payload = gson.toJson(data.copy(services = data.services + message))))
        alert(owner, "Giao dịch", "Hoàn vé mô phỏng thành công", message, code)
    }

    fun changeChoices(data: TicketData, index: Int): List<Flight> {
        val current = data.selections[index].flight
        val previous = data.selections.getOrNull(index - 1)?.flight?.landing?.plusMinutes(60)
        val next = data.selections.getOrNull(index + 1)?.flight?.takeoff?.minusMinutes(60)
        return (0L..2L).flatMap { offset ->
            Catalog.flights(current.leg.copy(date = current.leg.date.date().plusDays(offset).toString()), now().plusHours(1))
        }.filter { it.key != current.key && (previous == null || it.takeoff >= previous) &&
            (next == null || it.landing <= next) && data.people.zip(data.categories).all { (p, type) ->
                personErrors(p, type, it.leg.date.date()).isEmpty()
            } }
    }

    fun changePrice(data: TicketData, index: Int, flight: Flight): Pair<Price, Long> {
        val original = data.selections[index]
        val revised = data.selections.toMutableList().apply { set(index, original.copy(
            flight = flight, seats = List(data.people.size) { "" }
        )) }
        val price = Pricing.quote(revised, data.categories, data.coupon)
        val currentFare = Pricing.quote(data.selections, data.categories, data.coupon)
        return price to (maxOf(0L, price.total - currentFare.total) + original.fare.changeFee * data.categories.count { it != "Em bé" })
    }

    suspend fun changeFlight(owner: Long, code: String, index: Int, flight: Flight) = change(owner, code) { booking, data ->
        requireUpcoming(booking, data)
        if (flight !in changeChoices(data, index)) throw SkyException(null, "Chuyến thay thế đã hết thời gian đổi.")
        val previous = data.selections[index]
        val (price, fee) = changePrice(data, index, flight)
        val replacement = assignSeats(previous.copy(flight = flight, seats = List(data.people.size) { "" }), data.categories)
        val selections = data.selections.toMutableList().apply { set(index, replacement) }
        val message = "Đã đổi sang ${flight.number} · ${flight.leg.date.dateLabel()} • Phụ thu ${fee.vnd()}"
        val chargedTotal = data.price.total + fee
        val revised = data.copy(selections = selections, price = price.copy(
            flightChangeAdjustment = chargedTotal - price.total
        ), services = data.services + message)
        dao.updateBooking(booking.copy(payload = gson.toJson(revised)))
        alert(owner, "Chuyến bay", "Đã đổi chuyến mô phỏng", message, code)
    }

    suspend fun addBaggage(owner: Long, code: String, index: Int, personIndex: Int, kg: Int) = change(owner, code) { booking, data ->
        requireUpcoming(booking, data)
        val selection = data.selections[index]
        if (data.categories[personIndex] == "Em bé" || kg <= selection.bags[personIndex]) throw SkyException(null, "Chọn gói cao hơn gói hành lý hiện tại.")
        val previous = bagOptions.first { it.kg == selection.bags[personIndex] }.price
        val charge = bagOptions.first { it.kg == kg }.price - previous
        val revisedSelection = selection.copy(bags = selection.bags.toMutableList().apply { set(personIndex, kg) })
        val message = "Đã nâng hành lý chặng ${index + 1} lên $kg kg cho ${data.people[personIndex].name} • ${charge.vnd()}"
        val revised = data.copy(selections = data.selections.toMutableList().apply { set(index, revisedSelection) },
            price = data.price.copy(baggage = data.price.baggage + charge), services = data.services + message)
        dao.updateBooking(booking.copy(payload = gson.toJson(revised)))
        alert(owner, "Giao dịch", "Đã cập nhật hành lý", message, code)
    }

    suspend fun support(owner: Long, reference: String, message: String): String {
        requireOwner(owner)
        if (reference.isNotBlank() && dao.booking(owner, reference) == null) throw SkyException("code", "Không tìm thấy mã đặt chỗ trong tài khoản.")
        val tracking = "HT-" + UUID.randomUUID().toString().take(8).uppercase(Locale.ROOT)
        alert(owner, "Hỗ trợ", "Yêu cầu $tracking đã được ghi nhận",
            (if (reference.isBlank()) "" else "Đơn $reference • ") + message, reference.ifBlank { null })
        return tracking
    }

    fun checkInOpen(flight: Flight): Boolean {
        val current = now()
        return !current.isBefore(flight.takeoff.minusHours(24)) && current.isBefore(flight.takeoff.minusHours(1))
    }

    fun canManage(booking: Booking, data: TicketData) =
        booking.status == Booking.CONFIRMED && data.checkedIn.isEmpty() && data.selections.first().flight.takeoff > now().plusHours(1)

    fun refundAmount(data: TicketData): Long? {
        if (data.selections.any { it.fare.refundFee == null }) return null
        val fee = data.selections.sumOf { requireNotNull(it.fare.refundFee) } * data.categories.count { it != "Em bé" }
        return maxOf(0L, data.price.total - fee)
    }

    private fun requireUpcoming(booking: Booking, ticket: TicketData) {
        if (!canManage(booking, ticket)) throw SkyException(null, "Dịch vụ chỉ áp dụng trước giờ bay ít nhất 1 giờ và trước khi check-in.")
    }

    private suspend fun change(owner: Long, code: String, action: suspend (Booking, TicketData) -> Unit) = db.withTransaction {
        requireOwner(owner)
        val booking = dao.booking(owner, code) ?: throw SkyException(null, "Không tìm thấy đơn đặt chỗ.")
        action(booking, decode(booking))
    }

    private suspend fun alert(owner: Long, type: String, title: String, message: String, code: String? = null, coupon: String? = null) {
        dao.addAlert(Alert(UUID.randomUUID().toString(), owner, type, title, message, System.currentTimeMillis(), code, coupon))
    }

    private suspend fun assignSeats(selection: Selection, categories: List<String>): Selection {
        val available = cabinSeats(selection.fare) - blockedSeats(selection.flight, selection.fare) - occupied(selection.flight)
        val selected = selection.seats.filter { it.isNotBlank() }
        if (selected.distinct().size != selected.size || !available.containsAll(selected)) {
            throw SkyException("seat", "Một ghế đã có người chọn. Hãy chọn lại vị trí.")
        }
        val remaining = (available - selected.toSet()).sortedBy { Pricing.seatFee(it, selection.fare) }.toMutableList()
        val seats = categories.mapIndexed { index, type ->
            if (type == "Em bé") "" else selection.seats.getOrNull(index).orEmpty().ifBlank {
                remaining.removeFirstOrNull() ?: throw SkyException("seat", "Chuyến bay không còn đủ ghế.")
            }
        }
        return selection.copy(seats = seats)
    }

    private fun passenger(owner: Long, id: Long, person: Person) = Passenger(
        id, owner, person.name.trim(), person.birth.trim(), person.gender, person.nationality.trim(),
        person.documentType, person.document.trim().uppercase(Locale.ROOT)
    )

    private fun checkOtp(code: String) {
        if (code.trim() != DEMO_OTP) throw SkyException("otp", "Mã OTP mô phỏng không đúng.")
    }

    private suspend fun hash(password: String): String = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also(random::nextBytes)
        Base64.encodeToString(salt, Base64.NO_WRAP) + ":" + Base64.encodeToString(derive(password, salt), Base64.NO_WRAP)
    }

    private suspend fun matches(password: String, secret: String): Boolean = withContext(Dispatchers.Default) {
        val (salt, expected) = secret.split(":")
        MessageDigest.isEqual(Base64.decode(expected, Base64.NO_WRAP), derive(password, Base64.decode(salt, Base64.NO_WRAP)))
    }

    private fun derive(password: String, salt: ByteArray): ByteArray {
        val key = PBEKeySpec(password.toCharArray(), salt, 650_000, 256)
        return try { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(key).encoded }
        finally { key.clearPassword() }
    }
}
