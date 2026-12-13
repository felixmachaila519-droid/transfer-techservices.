package com.techservices.transfer

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var cfg: Config
    private lateinit var estado: TextView
    private lateinit var logs: TextView
    private lateinit var fBase: EditText
    private lateinit var fToken: EditText
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            atualizar()
            h.postDelayed(this, 3000)
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        cfg = Config(this)
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 48, 40, 40)
        }
        raiz.addView(TextView(this).apply { text = "📲 Transfer TechServices"; textSize = 22f })
        estado = TextView(this).apply { textSize = 15f; setPadding(0, 16, 0, 16) }
        raiz.addView(estado)

        raiz.addView(botao("📋 Colar código de ligação (do painel)") { colarCodigo() })
        fBase = campo(raiz, "Endereço do servidor (preenchido pelo código)", cfg.base, 1)
        fToken = campo(raiz, "Token (preenchido pelo código)", cfg.token, 1)
        val fUssd = campo(raiz, "Código USSD", cfg.ussd, 1)
        val fPassos = campo(raiz, "Passos do menu (um por linha: texto no ecrã => resposta)", cfg.passos, 5)
        val fSucesso = campo(raiz, "Palavras de sucesso (separadas por vírgula)", cfg.sucesso, 1)
        val fFalhas = campo(raiz, "Palavras de falha (separadas por vírgula)", cfg.falhas, 3)
        val fEspera = campo(raiz, "Segundos de espera por passo", cfg.espera, 1)
        val fSlots = campo(raiz, "Chip de cada SIM (SIM1=0, SIM2=1)", cfg.slots, 1)
        val fPacotes = campo(raiz, "Apps do diálogo USSD (partes do nome)", cfg.pacotes, 1)

        fun guardar() {
            cfg.base = fBase.text.toString()
            cfg.token = fToken.text.toString()
            cfg.ussd = fUssd.text.toString()
            cfg.passos = fPassos.text.toString()
            cfg.sucesso = fSucesso.text.toString()
            cfg.falhas = fFalhas.text.toString()
            cfg.espera = fEspera.text.toString()
            cfg.slots = fSlots.text.toString()
            cfg.pacotes = fPacotes.text.toString()
        }

        raiz.addView(botao("💾 Guardar") { guardar(); aviso("Guardado") })
        raiz.addView(botao("🔐 Pedir permissões") { pedirPermissoes() })
        raiz.addView(botao("♿ Ativar acessibilidade (obrigatório)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        raiz.addView(botao("🔋 Ignorar otimização de bateria") { bateria() })
        raiz.addView(botao("🔌 Testar ligação") { guardar(); testar() })
        raiz.addView(botao("▶️ Iniciar serviço") { guardar(); iniciar() })
        raiz.addView(botao("⏹ Parar serviço") { parar() })
        raiz.addView(TextView(this).apply { text = "Eventos recentes"; setPadding(0, 32, 0, 8) })
        logs = TextView(this).apply { textSize = 12f; typeface = Typeface.MONOSPACE }
        raiz.addView(logs)
        setContentView(ScrollView(this).apply { addView(raiz) })
    }

    override fun onResume() {
        super.onResume()
        h.post(tick)
    }

    override fun onPause() {
        h.removeCallbacks(tick)
        super.onPause()
    }

    private fun campo(pai: LinearLayout, rotulo: String, valor: String, linhas: Int): EditText {
        pai.addView(TextView(this).apply { text = rotulo; setPadding(0, 20, 0, 0) })
        val e = EditText(this).apply {
            setText(valor)
            if (linhas > 1) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = linhas
                gravity = android.view.Gravity.TOP
            } else {
                setSingleLine()
            }
        }
        pai.addView(e)
        return e
    }

    private fun botao(texto: String, acao: () -> Unit): Button =
        Button(this).apply { text = texto; setOnClickListener { acao() } }

    private fun aviso(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private fun colarCodigo() {
        val cm = getSystemService(ClipboardManager::class.java)
        val texto = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
        if (texto.isBlank()) {
            aviso("Copie primeiro o código de ligação no painel (aba Transfer)")
            return
        }
        if (cfg.aplicarCodigo(texto)) {
            fBase.setText(cfg.base)
            fToken.setText(cfg.token)
            aviso("Ligado a ${cfg.base}")
        } else {
            aviso("❌ Código inválido")
        }
    }

    private fun pedirPermissoes() {
        val p = mutableListOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(p.toTypedArray(), 1)
    }

    private fun bateria() {
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun testar() {
        Thread {
            val msg = try {
                val r = Api.chamar(cfg, "GET", "/transfer/apk/pendentes?teste=1")
                when (r.code) {
                    200 -> "✅ Ligação OK"
                    401 -> "❌ Token inválido"
                    else -> "⚠️ Servidor respondeu ${r.code}"
                }
            } catch (e: Exception) {
                "❌ Sem ligação: ${e.message}"
            }
            runOnUiThread { aviso(msg) }
        }.start()
    }

    private fun iniciar() {
        if (cfg.base.isEmpty() || cfg.token.isEmpty()) {
            aviso("Cole primeiro o código de ligação do painel")
            return
        }
        cfg.ativo = true
        startForegroundService(Intent(this, TransferService::class.java))
        aviso("Serviço iniciado")
    }

    private fun parar() {
        cfg.ativo = false
        stopService(Intent(this, TransferService::class.java))
        aviso("Serviço parado")
    }

    private fun atualizar() {
        val perm = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val acess = UssdAccessibilityService.instancia != null
        estado.text = "Serviço: " + (if (TransferService.ativo) "🟢 a correr" else "🔴 parado") +
            "\nAcessibilidade: " + (if (acess) "✅ ligada" else "❌ desligada (obrigatório)") +
            "\nPermissões do telefone: " + (if (perm) "✅" else "❌ (carregue em Pedir permissões)") +
            "\nServidor: " + (if (cfg.base.isEmpty()) "❌ por configurar" else cfg.base)
        logs.text = Armazem.lerLog(this)
    }
}
