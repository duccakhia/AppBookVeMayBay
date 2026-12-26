package com.ute.skytrip.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.radiobutton.MaterialRadioButton
import com.google.android.material.snackbar.Snackbar
import com.ute.skytrip.R
import com.ute.skytrip.SkyViewModel
import com.ute.skytrip.data.Booking
import com.ute.skytrip.data.AccountRole
import com.ute.skytrip.data.Permission
import com.ute.skytrip.data.PermissionChecker
import com.ute.skytrip.data.SkyException
import com.ute.skytrip.databinding.RowPriceBinding
import com.ute.skytrip.databinding.RowRouteBinding
import com.ute.skytrip.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.time.LocalDate

abstract class SkyFragment<B : ViewBinding>(
    private val inflate: (LayoutInflater, ViewGroup?, Boolean) -> B
) : Fragment() {
    protected val model: SkyViewModel by activityViewModels()
    protected val repo get() = model.repo
    protected val owner get() = model.user.value.owner
    private var viewBinding: B? = null
    protected val ui: B get() = requireNotNull(viewBinding)

    final override fun onCreateView(inflater: LayoutInflater, parent: ViewGroup?, state: Bundle?): View =
        inflate(inflater, parent, false).also { viewBinding = it }.root

    final override fun onViewCreated(view: View, state: Bundle?) = bind(state)
    protected abstract fun bind(state: Bundle?)

    override fun onDestroyView() {
        viewBinding = null
        super.onDestroyView()
    }

    protected fun <T> watch(flow: Flow<T>, update: suspend (T) -> Unit) {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { flow.collect { update(it) } }
        }
    }

    protected fun go(id: Int, args: Bundle? = null, remove: Int? = null) {
        hideKeyboard()
        val options = NavOptions.Builder().setLaunchSingleTop(true).apply {
            if (remove != null) setPopUpTo(remove, true)
        }.build()
        findNavController().navigate(id, args, options)
    }

    protected fun back() { hideKeyboard(); findNavController().popBackStack() }
    protected fun signedIn(after: Int = 0): Boolean {
        if (owner != 0L) return true
        if (model.user.value.ready) go(R.id.auth, bundleOf("after" to after))
        else message("Đang tải phiên đăng nhập.")
        return false
    }

    protected fun guardAdmin() = guardPermission(Permission.VIEW_DASHBOARD)

    protected fun guardPermission(permission: Permission) {
        watch(model.user) { state ->
            if (state.ready && !PermissionChecker.allows(state.account?.role ?: AccountRole.USER, permission)) {
                message("Tài khoản này không có quyền truy cập.")
                findNavController().navigate(R.id.account)
            }
        }
    }

    protected fun hideKeyboard() {
        val view = view ?: return
        val keyboard = ContextCompat.getSystemService(requireContext(), InputMethodManager::class.java)
        keyboard?.hideSoftInputFromWindow(view.windowToken, 0)
        view.findFocus()?.clearFocus()
    }

    protected fun alert(title: String, text: CharSequence, done: String = "Đóng", action: (() -> Unit)? = null) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(text)
            .setPositiveButton(done) { _, _ -> action?.invoke() }.show()
    }

    protected fun confirm(title: String, text: String, accept: String, action: () -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setMessage(text)
            .setNegativeButton("Quay lại", null).setPositiveButton(accept) { _, _ -> action() }.show()
    }

    protected fun pick(title: String, values: List<String>, action: (Int) -> Unit) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(title).setItems(values.toTypedArray()) { _, index -> action(index) }
            .setNegativeButton("Đóng", null).show()
    }

    protected fun message(value: String) { view?.let { Snackbar.make(it, value, Snackbar.LENGTH_SHORT).show() } }

    protected fun copy(label: String, value: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
        message("Đã sao chép $label.")
    }

    protected fun share(title: String, value: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, value)
        }, title))
    }

    protected fun error(label: TextView, text: String?) {
        label.text = text
        label.isVisible = !text.isNullOrBlank()
    }

    protected fun execute(
        button: View? = null,
        onError: (SkyException) -> Unit = { message(it.message.orEmpty()) },
        operation: suspend () -> Unit
    ) {
        if (button?.isEnabled == false) return
        button?.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                operation()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: SkyException) {
                onError(failure)
            } catch (failure: Exception) {
                android.util.Log.e("SkyTrip", "UI operation failed", failure)
                onError(SkyException(null, "Không thể hoàn tất thao tác. Hãy thử lại."))
            } finally {
                button?.isEnabled = true
            }
        }
    }

    protected fun options(mode: String, title: String) = go(R.id.options, bundleOf("mode" to mode, "title" to title))

    protected fun chooseDate(
        title: String,
        value: LocalDate,
        min: LocalDate,
        max: LocalDate? = null,
        action: (LocalDate) -> Unit
    ) {
        val boundedMin = maxOf(value, min)
        val date = if (max != null) minOf(boundedMin, max) else boundedMin
        val dialog = android.app.DatePickerDialog(requireContext(), { _, year, month, day ->
            action(LocalDate.of(year, month + 1, day))
        }, date.year, date.monthValue - 1, date.dayOfMonth)
        dialog.setTitle(title)
        dialog.datePicker.minDate = min.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (max != null) {
            dialog.datePicker.maxDate = max.atTime(23, 59, 59).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        dialog.show()
    }
}

class Rows<T : Any, B : ViewBinding>(
    private val inflate: (LayoutInflater, ViewGroup?, Boolean) -> B,
    private val identity: (T) -> Any,
    private val render: (B, T) -> Unit
) : ListAdapter<T, Rows.Holder<B>>(object : DiffUtil.ItemCallback<T>() {
    override fun areItemsTheSame(old: T, new: T) = identity(old) == identity(new)
    override fun areContentsTheSame(old: T, new: T) = old == new
}) {
    class Holder<B : ViewBinding>(val binding: B) : RecyclerView.ViewHolder(binding.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        Holder(inflate(LayoutInflater.from(parent.context), parent, false))
    override fun onBindViewHolder(holder: Holder<B>, position: Int) = render(holder.binding, getItem(position))
}

fun RecyclerView.use(rows: RecyclerView.Adapter<*>) {
    layoutManager = LinearLayoutManager(context)
    adapter = rows
}

fun MaterialButton.selected(active: Boolean) {
    isSelected = active
    backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(context, if (active) R.color.sky_primary else R.color.sky_soft))
    setTextColor(ContextCompat.getColor(context, if (active) R.color.white else R.color.sky_deep))
}

fun RadioGroup.radios(choices: List<String>, current: Int, horizontal: Boolean = false, select: (Int) -> Unit): List<MaterialRadioButton> {
    setOnCheckedChangeListener(null)
    removeAllViews()
    orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
    val buttons = choices.map { choice ->
        MaterialRadioButton(context).apply {
            id = View.generateViewId()
            text = choice
            minHeight = (44 * resources.displayMetrics.density).toInt()
            layoutParams = if (horizontal) RadioGroup.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                else RadioGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }.also(::addView)
    }
    buttons.getOrNull(current)?.let { check(it.id) }
    setOnCheckedChangeListener { _, id -> buttons.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.let(select) }
    return buttons
}

fun RowRouteBinding.showFlight(flight: Flight, fare: Fare? = null, label: String = flight.stopLabel) {
    airline.text = flight.airline.name
    service.text = "${flight.number} · ${flight.airline.aircraft}"
    badge.text = label
    departure.text = flight.depTime
    arrival.text = flight.arrTime
    origin.text = flight.leg.from
    destination.text = flight.leg.to
    originCity.text = Catalog.airport(flight.leg.from).city
    destinationCity.text = Catalog.airport(flight.leg.to).city
    duration.text = flight.duration
    direct.text = if (flight.stops == 0) "Không dừng" else flight.stopLabel
    val bags = fare?.checkedKg ?: 0
    extras.text = "Xách tay ${flight.airline.carryOnKg} kg   ·   " +
        if (bags > 0) "Ký gửi $bags kg theo hạng vé" else "Có thể mua thêm hành lý"
}

fun LinearLayout.showRoutes(selections: List<Selection>, includeDate: Boolean = false) {
    removeAllViews()
    for (selection in selections) {
        val row = RowRouteBinding.inflate(LayoutInflater.from(context), this, true)
        row.showFlight(selection.flight, selection.fare, if (includeDate) selection.flight.leg.date.dateLabel() else selection.flight.stopLabel)
        row.root.setPadding(0, 0, 0, (8 * resources.displayMetrics.density).toInt())
    }
}

fun LinearLayout.showPrice(price: Price, total: Boolean = true) {
    removeAllViews()
    val rows = buildList {
        add("Giá vé cơ bản" to price.fare)
        add("Thuế, phí sân bay & an ninh" to price.tax)
        add("Hành lý ký gửi mua thêm" to price.baggage)
        add("Phí chọn ghế" to price.seats)
        add("Giảm giá ưu đãi" to -price.discount)
        if (price.flightChangeAdjustment != 0L) add("Điều chỉnh sau đổi chuyến" to price.flightChangeAdjustment)
        if (total) add("Tổng thanh toán" to price.total)
    }
    for ((key, value) in rows) {
        val row = RowPriceBinding.inflate(LayoutInflater.from(context), this, true)
        row.label.text = key
        row.value.text = value.vnd()
    }
}

fun status(booking: Booking, data: TicketData): String = when {
    booking.status == Booking.CANCELLED -> "Đã hủy"
    booking.status == Booking.REFUNDED -> "Đã hoàn vé"
    data.selections.last().flight.landing <= now() -> "Đã hoàn thành"
    else -> "Đã xác nhận"
}

fun ticketText(booking: Booking, data: TicketData): String = buildString {
    appendLine("SkyTrip · Vé điện tử mô phỏng")
    appendLine("Mã đặt chỗ ${booking.code} · ${status(booking, data)}")
    data.selections.forEachIndexed { index, selection ->
        val f = selection.flight
        appendLine()
        appendLine("Chặng ${index + 1} · ${f.number} · ${f.leg.from} → ${f.leg.to}")
        appendLine("${f.leg.date.dateLabel()} · ${f.depTime} → ${f.arrTime} · ${selection.fare.label}")
        data.people.forEachIndexed { personIndex, p ->
            appendLine("${p.name} · Ghế ${selection.seats[personIndex].ifBlank { "Cùng người lớn" }} · Vé ${data.ticketNumber(booking.code, personIndex)}")
        }
    }
    appendLine()
    append("Tổng thanh toán ${data.price.total.vnd()}")
}
