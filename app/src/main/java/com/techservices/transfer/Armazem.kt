package com.techservices.transfer

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registo de eventos e fila de resultados por enviar (sobrevive a reinícios e falhas de rede). */
object Armazem {
    private val lock = Any()
    private fun ficheiro(c: Context, nome: String) = File(c.filesDir, nome)

    fun log(c: Context, msg: String) {
        synchronized(lock) {
            val f = ficheiro(c, "log.txt")
            val antigas = if (f.exists()) f.readLines().takeLast(99) else emptyList()
            val hora = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
            f.writeText((antigas + "$hora  $msg").joinToString("\n"))
        }
    }

    fun lerLog(c: Context): String = synchronized(lock) {
        val f = ficheiro(c, "log.txt")
        if (f.exists()) f.readLines().takeLast(40).reversed().joinToString("\n") else "(sem eventos)"
    }

    fun enfileirar(c: Context, tipo: String, dados: JSONObject) {
        synchronized(lock) {
            val o = JSONObject().put("t", tipo).put("ts", System.currentTimeMillis()).put("dados", dados)
            ficheiro(c, "fila.jsonl").appendText(o.toString() + "\n")
        }
    }

    fun retirarFila(c: Context): List<JSONObject> = synchronized(lock) {
        val f = ficheiro(c, "fila.jsonl")
        if (!f.exists()) {
            emptyList()
        } else {
            val lista = f.readLines().filter { it.isNotBlank() }
                .mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
            f.delete()
            lista
        }
    }

    fun devolver(c: Context, itens: List<JSONObject>) {
        if (itens.isEmpty()) return
        synchronized(lock) {
            ficheiro(c, "fila.jsonl").appendText(itens.joinToString("") { it.toString() + "\n" })
        }
    }
}
