package com.ute.skytrip

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ute.skytrip.data.*
import com.ute.skytrip.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

enum class Sort(val label: String) {
    RECOMMENDED("Đề xuất"), PRICE("Giá thấp nhất"), DEPARTURE("Giờ khởi hành"), DURATION("Bay nhanh nhất")
}

data class FlightFilter(
    val airlines: Set<String> = emptySet(),
    val periods: Set<Int> = emptySet(),
    val direct: Boolean = false,
    val maxPrice: Long? = null,
    val sort: Sort = Sort.RECOMMENDED
) {
    val active get() = listOf(airlines.isNotEmpty(), periods.isNotEmpty(), direct, maxPrice != null).count { it }

    fun apply(flights: List<Flight>, fare: Fare): List<Flight> {
        val filtered = flights.filter { flight ->
            val period = flight.takeoff.hour / 6
            (airlines.isEmpty() || flight.airlineCode in airlines) &&
                (periods.isEmpty() || period in periods) &&
                (!direct || flight.stops == 0) &&
                (maxPrice == null || flight.nominalPrice + fare.extra <= maxPrice)
        }
        return when (sort) {
            Sort.RECOMMENDED -> filtered
            Sort.PRICE -> filtered.sortedBy { it.nominalPrice + fare.extra }
            Sort.DEPARTURE -> filtered.sortedBy { it.departure }
            Sort.DURATION -> filtered.sortedBy { it.minutes }
        }
    }
}

data class UserState(
    val ready: Boolean = false,
    val account: Account? = null,
    val passengers: List<Passenger> = emptyList(),
    val bookings: List<Booking> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val alerts: List<Alert> = emptyList()
) {
    val owner get() = account?.id ?: 0L
}

data class PurchaseState(val busy: Boolean = false, val error: String? = null, val field: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class SkyViewModel(application: Application, private val handle: SavedStateHandle) : AndroidViewModel(application) {
    val repo = (application as SkyApp).repository
    private val gson = repo.gson
    private val _draft = MutableStateFlow(handle.get<String>("draft")?.let { gson.fromJson(it, Draft::class.java) })
    val draft = _draft.asStateFlow()
    private val _search = MutableStateFlow(handle.get<String>("search")?.let { gson.fromJson(it, Search::class.java) } ?: Search())
    val search = _search.asStateFlow()
    private val _filters = MutableStateFlow(handle.get<String>("filters")?.let { gson.fromJson(it, FlightFilter::class.java) } ?: FlightFilter())
    val filters = _filters.asStateFlow()
    private val _purchase = MutableStateFlow(PurchaseState())
    val purchase = _purchase.asStateFlow()
    private val _startupError = MutableStateFlow<String?>(null)
    val startupError = _startupError.asStateFlow()
    private val _seedReady = MutableStateFlow(false)
    val seedReady = _seedReady.asStateFlow()
    val user = repo.preferences.accountId.flatMapLatest { id ->
        if (id == 0L) flowOf(UserState(ready = true))
        else combine(repo.account(id), repo.passengers(id), repo.bookings(id), repo.preferences.settings(id), repo.alerts(id)) {
                account, passengers, bookings, prefs, alerts ->
            UserState(true, account, passengers, bookings, prefs, alerts)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UserState())

    fun adminAccounts(query: String, role: String?) = repo.adminAccounts(user.value.owner, query, role)
    fun adminBookings(query: String, status: String?) = repo.adminBookings(user.value.owner, query, status)
    fun adminStats() = repo.adminStats(user.value.owner)
    fun adminActivity(limit: Int = 100) = repo.adminActivity(user.value.owner, limit)
    suspend fun updateAccountRole(target: Long, role: String) = repo.setAccountRole(user.value.owner, target, role)
    suspend fun setAccountActive(target: Long, active: Boolean) = repo.setAccountActive(user.value.owner, target, active)
    suspend fun adminCancelBooking(code: String, reason: String) = repo.adminCancelBooking(user.value.owner, code, reason)
    fun adminAirports(query: String = "") = repo.adminAirports(user.value.owner, query)
    fun adminAirlines(query: String = "") = repo.adminAirlines(user.value.owner, query)
    fun adminRoutes() = repo.adminRoutes(user.value.owner)
    fun adminManagedFlights(query: String = "") = repo.adminManagedFlights(user.value.owner, query)
    fun availableFlights(leg: Leg) = repo.availableFlights(leg)
    suspend fun saveAirport(row: AirportEntity) = repo.saveAirport(user.value.owner, row)
    suspend fun saveAirline(row: AirlineEntity) = repo.saveAirline(user.value.owner, row)
    suspend fun saveRoute(row: RouteEntity) = repo.saveRoute(user.value.owner, row)
    suspend fun saveManagedFlight(row: ManagedFlight) = repo.saveManagedFlight(user.value.owner, row)
    suspend fun setManagedFlightStatus(id: Long, status: String) = repo.setManagedFlightStatus(user.value.owner, id, status)

    var suggestedPromo: String
        get() = handle["suggestedPromo"] ?: ""
        set(value) { handle["suggestedPromo"] = value }

    init { seedDemo() }

    fun seedDemo() {
        if (_seedReady.value) return
        _startupError.value = null
        viewModelScope.launch {
            try {
                repo.seedDemo()
                _seedReady.value = true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                android.util.Log.e("SkyTrip", "Demo initialization failed", error)
                _startupError.value = "Chưa khởi tạo được tài khoản demo. Hãy thử lại."
            }
        }
    }

    fun editSearch(block: (Search) -> Search) {
        val value = block(search.value)
        _search.value = value
        handle["search"] = gson.toJson(value)
    }

    fun setFilters(value: FlightFilter) {
        _filters.value = value
        handle["filters"] = gson.toJson(value)
    }

    fun startSearch(): Boolean {
        val currentSearch = search.value
        if (currentSearch.errors().isNotEmpty()) return false
        setFilters(FlightFilter())
        _purchase.value = PurchaseState()
        setDraft(Draft(UUID.randomUUID().toString(), currentSearch, contact = user.value.account?.contact ?: Contact()))
        return true
    }

    fun eligibleFlights(index: Int, flights: List<Flight>): List<Flight> {
        val current = draft.value ?: return emptyList()
        if (current.search.errors().isNotEmpty()) return emptyList()
        val minDeparture = current.selected.getOrNull(index - 1)?.flight?.landing?.plusMinutes(MIN_CONNECTION_MINUTES)
        val currentTime = now()
        return flights.filter { flight ->
            flight.takeoff.isAfter(currentTime) && (minDeparture == null || !flight.takeoff.isBefore(minDeparture))
        }
    }

    fun validateFlightChoice(index: Int, flight: Flight, fare: Fare): String? {
        val current = draft.value ?: return "Phiên tìm kiếm đã hết. Hãy tìm lại chuyến bay."
        return flightSelectionError(
            search = current.search,
            legIndex = index,
            flight = flight,
            fare = fare,
            previousSelection = current.selected.getOrNull(index - 1)
        )
    }

    fun validateDraft(requireAccepted: Boolean = false): Map<String, String> {
        val current = draft.value ?: return mapOf("flights" to "Phiên đặt vé đã hết. Hãy tìm lại chuyến bay.")
        return bookingErrors(current, requireAccepted = requireAccepted)
    }

    fun alternatives(index: Int): List<Flight> {
        val current = draft.value ?: return emptyList()
        val leg = current.search.legs.getOrNull(index) ?: return emptyList()
        return eligibleFlights(index, Catalog.flights(leg))
    }

    fun changeDate(index: Int, date: String): String? {
        val current = draft.value ?: return "Phiên tìm kiếm đã hết. Hãy tìm lại chuyến bay."
        val query = when {
            index == 0 -> current.search.copy(outbound = current.search.outbound.copy(date = date))
            current.search.kind == TripKind.RETURN -> current.search.copy(returnDate = date)
            else -> current.search.copy(second = current.search.second.copy(date = date))
        }
        val errors = query.errors()
        if (errors.isNotEmpty()) return errors.values.first()
        editSearch { query }
        setDraft(current.copy(search = query, selected = current.selected.take(index), accepted = false))
        return null
    }

    fun pickFlight(index: Int, flight: Flight, fare: Fare) {
        editDraft { current ->
            val previous = current.selected.getOrNull(index)?.takeIf { it.flight == flight && it.fare == fare }
            val selection = previous ?: Selection(flight, fare, List(current.search.count) { "" }, List(current.search.count) { 0 })
            val rest = if (previous != null) current.selected.drop(index + 1) else emptyList()
            val selections = current.selected.take(index) + selection + rest
            val promo = current.coupon.ifBlank { suggestedPromo }.takeIf {
                Pricing.quote(selections, current.search.people, it).discount > 0
            }.orEmpty()
            current.copy(selected = selections, coupon = promo, accepted = false, orderCode = null)
        }
    }

    fun editDraft(block: (Draft) -> Draft) {
        val value = draft.value ?: return
        setDraft(block(value))
    }

    fun updateSelection(index: Int, block: (Selection) -> Selection) = editDraft { d ->
        d.copy(selected = d.selected.toMutableList().apply { set(index, block(get(index))) })
    }

    fun clearPurchaseError() { if (!purchase.value.busy) _purchase.value = PurchaseState() }

    fun pay(simulateSuccess: Boolean) {
        val current = draft.value ?: return
        if (_purchase.value.busy || current.orderCode != null) return
        val validation = bookingErrors(current, requireAccepted = true)
        if (validation.isNotEmpty()) {
            val first = validation.entries.first()
            _purchase.value = PurchaseState(error = first.value, field = first.key)
            return
        }
        if (!simulateSuccess) {
            _purchase.value = PurchaseState(error = "Thanh toán mô phỏng bị từ chối. Bạn có thể chọn thành công rồi thử lại.")
            return
        }
        val owner = user.value.owner
        _purchase.value = PurchaseState(busy = true)
        viewModelScope.launch {
            try {
                val booking = repo.confirm(owner, current)
                if (draft.value?.key == current.key) editDraft { it.copy(orderCode = booking.code) }
                _purchase.value = PurchaseState()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: SkyException) {
                _purchase.value = PurchaseState(error = error.message, field = error.field)
            } catch (error: Exception) {
                android.util.Log.e("SkyTrip", "Purchase failed", error)
                _purchase.value = PurchaseState(error = "Chưa thể lưu đơn. Hãy thử lại.")
            }
        }
    }

    fun signOut() = viewModelScope.launch {
        repo.signOut()
        setDraft(null)
        _purchase.value = PurchaseState()
        suggestedPromo = ""
    }

    fun editContact(contact: Contact) = editDraft { it.copy(contact = contact) }

    private fun setDraft(value: Draft?) {
        _draft.value = value
        handle["draft"] = value?.let(gson::toJson)
    }
}
