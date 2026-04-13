package com.mapassist.glasses.transport

import com.mapassist.shared.TransportBootstrap
import com.mapassist.shared.TransportBootstrapJson
import java.io.File

object GlassesBootstrapLoader {
    private const val DEFAULT_PATH = "/sdcard/Android/media/com.mapassist.glasses/bootstrap.json"

    fun load(path: String = DEFAULT_PATH): TransportBootstrap? {
        val file = File(path)
        if (!file.exists()) {
            return null
        }
        return TransportBootstrapJson.decode(file.readText())
    }
}
