package com.techservices.transfer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Serviço em primeiro plano. Pergunta ao servidor, de 2 em 2 segundos, se há transferências por fazer.
 * Executa uma de cada vez (chamada USSD + passos) e devolve o resultado ao servidor, que avisa o bot.
 */
class TransferService : Service() {
    companion object {
        @Volatile var ativo = false
    }

    @Volatile private var rodando = false
    private var thread: Thread? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        criarCanal()
        val n = notificacao("A iniciar...")
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
        if (!rodando) {
            rodando = true
            ativo = true
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "transfer:servico").apply { acquire() }
            thread = Thread { ciclo() }.also { it.start() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        rodando = false
        ativo = false
        thread?.interrupt()
        wakeLock?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }

    private fun dormir(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
        }
    }

    private fun ciclo() {
        val cfg = Config(this)
        Armazem.log(this, "Serviço iniciado")
        while (rodando) {
            try {
                reenviarResultados(cfg)
                val r = Api.chamar(cfg, "GET", "/transfer/apk/pendentes?sims=" + Uri.encode(cfg.sims()))
                when {
                    r.code == 200 -> {
                        val arr = JSONArray(r.body)
                        if (arr.length() > 0) executar(cfg, arr.getJSONObject(0))
                        atualizarNotificacao("Online")
                    }
                    r.code == 401 -> {
                        atualizarNotificacao("Token inválido")
                        Armazem.log(this, "Servidor recusou o token (cole o código de ligação outra vez)")
                    }
                    else -> Armazem.log(this, "Servidor respondeu HTTP ${r.code}")
                }
            } catch (e: Exception) {
                Armazem.log(this, "Sem ligação: ${e.message}")
                atualizarNotificacao("Sem ligação ao servidor")
            }
            dormir(2000)
        }
        Armazem.log(this, "Serviço parado")
    }

    private fun executar(cfg: Config, o: JSONObject) {
        val t = Trabalho(o.getString("id"), o.getString("sim"), o.optString("numero"), o.optString("quantidade"), o.optString("codigo"))
        Armazem.log(this, "▶ ${t.quantidade}MB para ${t.numero} (${t.sim}) [${t.codigo}]")
        atualizarNotificacao("A transferir ${t.quantidade}MB para ${t.numero}")
        val r = realizar(cfg, t)
        Armazem.enfileirar(
            this, "resultado",
            JSONObject().put("id", t.id).put("ok", r.ok).put("erro", r.erro).put("tipo_erro", r.tipo)
        )
        reenviarResultados(cfg)
        Armazem.log(this, if (r.ok) "✔ Concluída" else "✖ ${r.erro}")
        dormir(3000)
    }

    private fun realizar(cfg: Config, t: Trabalho): Resultado {
        if (UssdAccessibilityService.instancia == null) {
            return Resultado(false, "Acessibilidade desligada no telemóvel", "ERRO_APK")
        }
        acordarEcra()
        Ussd.iniciar(this, t, cfg)
        if (!ligarUssd(cfg.ussd, cfg.slotDe(t.sim))) {
            Ussd.terminar(Resultado(false, "Não consegui iniciar a chamada USSD (permissões do telefone?)", "ERRO_APK"))
        }
        val inicio = System.currentTimeMillis()
        while (Ussd.emCurso && rodando) {
            dormir(1000)
            Ussd.reavaliar()
            if (Ussd.semProgresso()) {
                Ussd.fecharAgora()
                Ussd.terminar(Resultado(false, "Sem resposta do menu USSD: " + Ussd.descricaoEspera(), "ERRO_ENVIO"))
            } else if (System.currentTimeMillis() - inicio > 240000) {
                Ussd.fecharAgora()
                Ussd.terminar(Resultado(false, "Tempo total esgotado", "ERRO_ENVIO"))
            }
        }
        Ussd.terminar(Resultado(false, "Serviço interrompido", "ERRO_APK"))
        return Ussd.resultado ?: Resultado(false, "Serviço interrompido", "ERRO_APK")
    }

    // resultados que ainda não chegaram ao servidor (sem rede) ficam guardados e são reenviados
    private fun reenviarResultados(cfg: Config) {
        val itens = Armazem.retirarFila(this)
        if (itens.isEmpty()) return
        val ficam = mutableListOf<JSONObject>()
        for (o in itens) {
            try {
                val r = Api.chamar(cfg, "POST", "/transfer/apk/resultado", o.getJSONObject("dados"))
                if (r.code >= 500 || r.code == 401) ficam.add(o)
            } catch (e: Exception) {
                ficam.add(o)
            }
        }
        Armazem.devolver(this, ficam)
    }

    private fun ligarUssd(codigo: String, slot: Int): Boolean {
        return try {
            val tm = getSystemService(TelecomManager::class.java)
            val extras = Bundle()
            val conta = contaDoSlot(tm, slot)
            if (conta != null) extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, conta)
            tm.placeCall(Uri.fromParts("tel", codigo, null), extras)
            true
        } catch (e: Throwable) {
            Armazem.log(this, "Erro ao ligar o USSD: ${e.message}")
            false
        }
    }

    // escolhe o chip certo (slot 0 = SIM1, slot 1 = SIM2)
    private fun contaDoSlot(tm: TelecomManager, slot: Int): PhoneAccountHandle? {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val contas = tm.callCapablePhoneAccounts
            val porChip = try {
                val subId = getSystemService(SubscriptionManager::class.java)
                    ?.getActiveSubscriptionInfoForSimSlotIndex(slot)?.subscriptionId
                val telefone = getSystemService(TelephonyManager::class.java)
                contas.firstOrNull { c ->
                    subId != null && telefone.createForPhoneAccountHandle(c)?.subscriptionId == subId
                }
            } catch (e: Throwable) {
                null // telemóveis mais antigos: usa a ordem das contas
            }
            porChip ?: contas.getOrNull(slot)
        } catch (e: Throwable) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun acordarEcra() {
        try {
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            val wl = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "transfer:tela"
            )
            wl.acquire(120000)
        } catch (e: Exception) {
        }
    }

    private fun criarCanal() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("tr", "Transferências", NotificationManager.IMPORTANCE_LOW))
    }

    private fun notificacao(texto: String): Notification =
        Notification.Builder(this, "tr")
            .setContentTitle("Transfer TechServices")
            .setContentText(texto)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .build()

    private fun atualizarNotificacao(texto: String) {
        getSystemService(NotificationManager::class.java).notify(1, notificacao(texto))
    }
}
