package com.techservices.transfer

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object Api {
    class Resp(val code: Int, val body: String)

    fun chamar(cfg: Config, metodo: String, caminho: String, corpo: JSONObject? = null): Resp {
        if (cfg.base.isEmpty()) throw IllegalStateException("Servidor não configurado")
        val c = URL(cfg.base + caminho).openConnection() as HttpURLConnection
        try {
            c.requestMethod = metodo
            c.connectTimeout = 10000
            c.readTimeout = 25000
            c.setRequestProperty("x-token", cfg.token)
            c.setRequestProperty("Content-Type", "application/json")
            if (corpo != null) {
                c.doOutput = true
                c.outputStream.use { it.write(corpo.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val fluxo = if (code in 200..399) c.inputStream else c.errorStream
            return Resp(code, fluxo?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }
}
