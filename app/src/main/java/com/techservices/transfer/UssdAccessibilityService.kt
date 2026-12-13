package com.techservices.transfer

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** Serviço de acessibilidade: lê o diálogo USSD e entrega-o à máquina de passos (Ussd). */
class UssdAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var instancia: UssdAccessibilityService? = null
    }

    override fun onServiceConnected() {
        instancia = this
        Ussd.servico = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instancia = null
        Ussd.servico = null
        return super.onUnbind(intent)
    }

    override fun onInterrupt() {}

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        if (!Ussd.emCurso) return
        val raiz = rootInActiveWindow ?: return
        Ussd.aoVerEcra(raiz, false)
    }
}
