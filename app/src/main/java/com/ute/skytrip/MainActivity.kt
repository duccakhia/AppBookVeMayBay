package com.ute.skytrip

import android.net.Uri
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.ute.skytrip.databinding.ActivityMainBinding
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private lateinit var nav: NavController
    private val model: SkyViewModel by viewModels()
    private val tabs = setOf(R.id.home, R.id.trips, R.id.offers, R.id.account)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        nav = (supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment).navController
        binding.navigation.isItemActiveIndicatorEnabled = false
        binding.navigation.setupWithNavController(nav)
        binding.navigation.setOnItemReselectedListener { item ->
            if (nav.currentDestination?.id != item.itemId && !nav.popBackStack(item.itemId, false)) {
                val options = NavOptions.Builder().setPopUpTo(R.id.home, false).setLaunchSingleTop(true).build()
                nav.navigate(item.itemId, null, options)
            }
        }
        nav.addOnDestinationChangedListener { _, dest, args ->
            if (dest.id in setOf(R.id.adminDashboard, R.id.adminAccounts, R.id.adminBookings, R.id.adminCatalog, R.id.adminActivity) &&
                model.user.value.ready && model.user.value.account?.role in setOf(com.ute.skytrip.data.AccountRole.USER, null)) {
                nav.navigate(R.id.account)
                return@addOnDestinationChangedListener
            }
            val root = dest.id in tabs
            val name = dest.label?.toString().orEmpty()
            val branded = root || dest.id in setOf(R.id.ticket, R.id.boarding)
            binding.title.text = if (branded) "SkyTrip" else args?.getString("title") ?: name
            binding.title.setTextColor(ContextCompat.getColor(this, if (branded) R.color.sky_deep else R.color.sky_ink))
            binding.subtitle.isVisible = branded
            binding.subtitle.text = name
            binding.back.isVisible = !root
            binding.brand.isVisible = dest.id !in setOf(R.id.auth, R.id.notifications)
            binding.alerts.isVisible = root
            binding.avatar.isVisible = dest.id != R.id.auth
            binding.navigation.isVisible = branded
            if (dest.id in setOf(R.id.ticket, R.id.boarding)) binding.navigation.menu.findItem(R.id.trips).isChecked = true
        }
        binding.back.setOnClickListener { nav.navigateUp() }
        binding.alerts.setOnClickListener {
            if (nav.currentDestination?.id == R.id.notifications) return@setOnClickListener
            if (model.user.value.owner == 0L) showAuth(R.id.notifications) else nav.navigate(R.id.notifications)
        }
        binding.avatar.setOnClickListener {
            if (nav.currentDestination?.id != R.id.account) binding.navigation.selectedItemId = R.id.account
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            val dest = nav.currentDestination?.id
            binding.navigation.isVisible = keyboard.bottom <= bars.bottom && (dest in tabs || dest in setOf(R.id.ticket, R.id.boarding))
            WindowInsetsCompat.CONSUMED
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                model.user.collect { state ->
                    val avatar = state.account?.avatar.orEmpty()
                    if (avatar.isNotEmpty()) {
                        try {
                            binding.avatar.setImageURI(Uri.parse(avatar))
                            if (binding.avatar.drawable == null) binding.avatar.setImageResource(R.drawable.profile_demo)
                        } catch (_: SecurityException) { binding.avatar.setImageResource(R.drawable.profile_demo) }
                    } else binding.avatar.setImageResource(if (state.account == null) R.drawable.nav_account else R.drawable.profile_demo)
                }
            }
        }
    }

    private fun showAuth(destination: Int) {
        nav.navigate(R.id.auth, Bundle().apply { putInt("after", destination) })
    }
}
