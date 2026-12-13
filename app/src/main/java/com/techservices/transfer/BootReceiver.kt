package com.techservices.transfer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Volta a ligar o serviço quando o telemóvel reinicia. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (Config(ctx).ativo) ctx.startForegroundService(Intent(ctx, TransferService::class.java))
    }
}
