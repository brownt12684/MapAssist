package com.mapassist.shared

import org.json.JSONObject

data class TransportBootstrap(
    val host: String,
    val port: Int = 9384,
)

object TransportBootstrapJson {
    fun decode(json: String): TransportBootstrap? {
        return runCatching {
            val obj = JSONObject(json)
            TransportBootstrap(
                host = obj.getString("host"),
                port = obj.optInt("port", 9384),
            )
        }.getOrNull()
    }
}
