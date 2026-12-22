package com.ute.skytrip

import android.app.Application
import com.ute.skytrip.data.SkyRepository

class SkyApp : Application() {
    val repository by lazy { SkyRepository(this) }
}
