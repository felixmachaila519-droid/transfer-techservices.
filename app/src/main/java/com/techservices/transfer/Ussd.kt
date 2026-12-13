package com.techservices.transfer

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo

class Trabalho(val id: String, val sim: String, val numero: String, val quantidade: String, val codigo: String)
class Resultado(val ok: Boolean, val erro: String, val tipo: String)

/**
 * Máquina de passos do menu USSD (o que o macro do MacroDroid fazia):
 * espera um texto no ecrã, escreve a resposta, carrega em Enviar, e repete até ao resultado final.
 */
object Ussd {
    private val principal = Handler(Looper.getMainLooper())
    private val ENVIAR = listOf("enviar", "send", "responder", "reply", "ok")
    private val FECHAR = listOf("ok", "cancelar", "cancel", "fechar", "close", "dispensar", "dismiss")

    @Volatile var servico: AccessibilityService? = null
    @Volatile var emCurso = false
    @Volatile var resultado: Resultado? = null

    private var contexto: Context? = null
    private var trabalho: Trabalho? = null
    private var passos: List<Passo> = emptyList()
    private var sucessos: List<String> = emptyList()
    private var falhas: List<String> = emptyList()
    private var pacotes: List<String> = emptyList()
    private var passo = 0
    private var ultimoEnviado = ""
    private var ultimoTexto = ""
    private var ultimoMovimento = 0L
    private var esperaMs = 25000L

    private fun log(m: String) { contexto?.let { Armazem.log(it, m) } }

    @Synchronized
    fun iniciar(app: Context, t: Trabalho, cfg: Config) {
        contexto = app.applicationContext
        trabalho = t
        passos = cfg.listaPassos()
        sucessos = Texto.lista(cfg.sucesso)
        falhas = Texto.lista(cfg.falhas)
        pacotes = Texto.lista(cfg.pacotes)
        esperaMs = cfg.esperaMs()
        passo = 0
        ultimoEnviado = ""
        ultimoTexto = ""
        ultimoMovimento = System.currentTimeMillis()
        resultado = null
        emCurso = true
    }

    @Synchronized
    fun terminar(r: Resultado) {
        if (!emCurso) return
        resultado = r
        emCurso = false
    }

    fun semProgresso(): Boolean = emCurso && System.currentTimeMillis() - ultimoMovimento > esperaMs

    fun descricaoEspera(): String {
        val esperado = passos.getOrNull(passo)?.procura ?: "resultado final"
        return "passo ${passo + 1}, esperava '$esperado'. Ecrã: ${ultimoTexto.take(100)}"
    }

    /** Volta a ler o ecrã atual (caso nenhum evento tenha chegado). */
    fun reavaliar() {
        principal.post {
            val raiz = servico?.rootInActiveWindow
            if (raiz != null) aoVerEcra(raiz, true)
        }
    }

    fun fecharAgora() {
        principal.post { fechar(servico?.rootInActiveWindow) }
    }

    fun aoVerEcra(raiz: AccessibilityNodeInfo, forcar: Boolean) {
        if (!emCurso) return
        val t = trabalho ?: return
        val pacote = (raiz.packageName?.toString() ?: "").lowercase()
        if (pacotes.isNotEmpty() && pacotes.none { pacote.contains(it) }) return

        val bruto = textoDe(raiz, StringBuilder(), 0)
        val texto = Texto.norm(bruto)
        if (texto.isEmpty() || texto == ultimoEnviado) return   // ecrã a que já respondemos
        if (!forcar && texto == ultimoTexto) return              // evento repetido
        ultimoTexto = texto

        val falha = falhas.firstOrNull { texto.contains(it) }
        if (falha != null) {
            fim(raiz, false, "Falha no envio: ${resumo(bruto)}", "ERRO_ENVIO")
            return
        }
        if (passo < passos.size) {
            val p = passos[passo]
            if (!texto.contains(p.procura)) return
            val resposta = p.resposta
                .replace("{quantidade}", t.quantidade)
                .replace("{numero}", t.numero)
                .replace("{codigo}", t.codigo)
            val n = passo
            if (escreverEEnviar(raiz, resposta)) {
                ultimoEnviado = texto
                passo++
                ultimoMovimento = System.currentTimeMillis()
                log("USSD passo ${n + 1}: respondi '$resposta'")
            }
        } else if (sucessos.any { texto.contains(it) }) {
            fim(raiz, true, "", "")
        }
    }

    private fun fim(raiz: AccessibilityNodeInfo, ok: Boolean, erro: String, tipo: String) {
        fechar(raiz)
        terminar(Resultado(ok, erro, tipo))
    }

    private fun fechar(raiz: AccessibilityNodeInfo?) {
        val botao = if (raiz != null) acharBotao(raiz, FECHAR) else null
        if (botao == null || !botao.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            servico?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        }
    }

    private fun escreverEEnviar(raiz: AccessibilityNodeInfo, resposta: String): Boolean {
        val campo = acharCampo(raiz) ?: return false
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, resposta)
        campo.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        if (!campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return false
        principal.postDelayed({
            val nova = servico?.rootInActiveWindow
            val botao = if (nova != null) acharBotao(nova, ENVIAR) else null
            if (botao == null || !botao.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                // não consegui enviar: volta atrás para tentar outra vez
                ultimoEnviado = ""
                ultimoTexto = ""
                if (passo > 0) passo--
                log("Não encontrei o botão Enviar; vou tentar de novo")
            }
        }, 400)
        return true
    }

    private fun resumo(s: String): String = s.replace(Regex("\\s+"), " ").trim().take(120)

    // texto visível do diálogo (sem o campo de escrita, para o ecrã não mudar quando escrevemos)
    private fun textoDe(n: AccessibilityNodeInfo?, sb: StringBuilder, prof: Int): String {
        if (n == null || prof > 25) return sb.toString()
        if (n.className?.toString()?.contains("EditText") != true) {
            n.text?.let { sb.append(it).append(' ') }
        }
        for (i in 0 until n.childCount) textoDe(n.getChild(i), sb, prof + 1)
        return sb.toString()
    }

    private fun percorrer(n: AccessibilityNodeInfo?, prof: Int, teste: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (n == null || prof > 25) return null
        if (teste(n)) return n
        for (i in 0 until n.childCount) {
            val r = percorrer(n.getChild(i), prof + 1, teste)
            if (r != null) return r
        }
        return null
    }

    private fun acharCampo(raiz: AccessibilityNodeInfo): AccessibilityNodeInfo? =
        percorrer(raiz, 0) { it.className?.toString()?.contains("EditText") == true && it.isEnabled }

    private fun acharBotao(raiz: AccessibilityNodeInfo, nomes: List<String>): AccessibilityNodeInfo? {
        for (nome in nomes) {
            val b = percorrer(raiz, 0) {
                val t = Texto.norm(it.text?.toString() ?: "")
                t == nome && (it.isClickable || it.className?.toString()?.contains("Button") == true)
            }
            if (b != null) return b
        }
        return null
    }
}
