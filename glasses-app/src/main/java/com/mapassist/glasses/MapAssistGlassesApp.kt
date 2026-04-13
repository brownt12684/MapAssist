package com.mapassist.glasses

import android.app.Application
import com.ffalcon.mercury.android.sdk.MercurySDK

class MapAssistGlassesApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MercurySDK.init(this)
    }
}
