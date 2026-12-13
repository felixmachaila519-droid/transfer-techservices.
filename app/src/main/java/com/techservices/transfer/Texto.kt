package com.techservices.transfer

import java.text.Normalizer

object Texto {
    private val acentos = Regex("\\p{M}+")
    private val espacos = Regex("\\s+")

    /** Minúsculas, sem acentos e com espaços simples: "Serviços" -> "servicos". */
    fun norm(s: String): String =
        espacos.replace(acentos.replace(Normalizer.normalize(s, Normalizer.Form.NFD), ""), " ").trim().lowercase()

    /** Lista separada por vírgulas ou linhas, já normalizada. */
    fun lista(s: String): List<String> = s.split(',', '\n').map { norm(it) }.filter { it.isNotEmpty() }
}
