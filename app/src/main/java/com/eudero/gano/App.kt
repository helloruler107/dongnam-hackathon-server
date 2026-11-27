package com.eudero.gano

import android.app.Application
import com.eudero.gano.ui.Fonts

class App : Application() {
    override fun onCreate() { super.onCreate(); Fonts.init(this) }
}
