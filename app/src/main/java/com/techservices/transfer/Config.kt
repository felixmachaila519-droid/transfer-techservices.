package com.techservices.transfer

import android.content.Context
import android.util.Base64
import org.json.JSONObject

class Passo(val procura: String, val resposta: String)

/** Definições guardadas no telemóvel. O endereço do servidor NÃO é fixo: vem do código de ligação do painel. */
class Config(ctx: Context) {
    private val p = ctx.applicationContext.getSharedPreferences("transfer", Context.MODE_PRIVATE)
    private fun ler(k: String, d: String): String = p.getString(k, d) ?: d
    private fun gravar(k: String, v: String) { p.edit().putString(k, v).apply() }

    var base: String
        get() = ler("base", "")
        set(v) { gravar("base", v.trim().trimEnd('/')) }
    var token: String
        get() = ler("token", "")
        set(v) { gravar("token", v.trim()) }
    var ussd: String
        get() = ler("ussd", "*162#")
        set(v) { gravar("ussd", v.trim()) }
    var passos: String
        get() = ler("passos", "servicos => 8\ntransferir => 2\nsaldo => {quantidade}\nnumero => {numero}")
        set(v) { gravar("passos", v) }
    var sucesso: String
        get() = ler("sucesso", "sucesso, permitida")
        set(v) { gravar("sucesso", v) }
    var falhas: String
        get() = ler("falhas", "insuficiente, invalido, invalida, erro, falha, nao permitida, nao foi possivel, excedeu")
        set(v) { gravar("falhas", v) }
    var espera: String
        get() = ler("espera", "25")
        set(v) { gravar("espera", v.trim()) }
    var slots: String
        get() = ler("slots", "SIM1=0, SIM2=1")
        set(v) { gravar("slots", v) }
    var pacotes: String
        get() = ler("pacotes", "phone, dialer, telecom, ussd, incallui")
        set(v) { gravar("pacotes", v) }
    var ativo: Boolean
        get() = p.getBoolean("ativo", false)
        set(v) { p.edit().putBoolean("ativo", v).apply() }

    fun esperaMs(): Long = (espera.toLongOrNull() ?: 25L).coerceIn(5L, 120L) * 1000L

    /** Slot do chip (0 ou 1) para um SIM do bot, ex.: "sim1" -> 0. */
    fun slotDe(sim: String): Int {
        for (par in slots.split(',')) {
            val x = par.split('=')
            if (x.size == 2 && x[0].trim().equals(sim, ignoreCase = true)) return x[1].trim().toIntOrNull() ?: 0
        }
        return 0
    }

    /** SIMs que este telemóvel atende, ex.: "SIM1,SIM2". */
    fun sims(): String = slots.split(',').map { it.substringBefore('=').trim() }.filter { it.isNotEmpty() }.joinToString(",")

    fun listaPassos(): List<Passo> = passos.lines().mapNotNull { linha ->
        val i = linha.indexOf("=>")
        if (i < 0) {
            null
        } else {
            val procura = Texto.norm(linha.substring(0, i))
            val resposta = linha.substring(i + 2).trim()
            if (procura.isEmpty() || resposta.isEmpty()) null else Passo(procura, resposta)
        }
    }

    /** Código de ligação gerado pelo painel (base64 de {"u": endereço, "t": token}). */
    fun aplicarCodigo(codigo: String): Boolean {
        return try {
            val j = JSONObject(String(Base64.decode(codigo.trim(), Base64.DEFAULT), Charsets.UTF_8))
            val u = j.getString("u")
            val t = j.getString("t")
            if (!u.startsWith("http://") && !u.startsWith("https://")) return false
            base = u
            token = t
            true
        } catch (e: Exception) {
            false
        }
    }
}
