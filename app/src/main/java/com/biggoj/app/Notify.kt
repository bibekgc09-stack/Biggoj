package com.biggoj.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.CompletableDeferred

/** dialog और notification के buttons, दोनों इसी अनुमति का जवाब देते हैं। */
object Approvals {
    @Volatile var pending: CompletableDeferred<Boolean>? = null
    @Volatile var id = 0
    @Volatile var foreground = false
}

object Notify {
    private const val CHANNEL = "agent"
    private const val APPROVAL = 7001
    private const val DONE = 7002

    private fun manager(c: Context) = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun builder(c: Context, title: String, text: String): Notification.Builder? {
        if (Build.VERSION.SDK_INT < 26) return null
        manager(c).createNotificationChannel(NotificationChannel(CHANNEL, "AI काम", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(c, 0,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(c, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE)
    }

    private fun answer(c: Context, label: String, yes: Boolean): Notification.Action {
        val intent = Intent(c, ApprovalReceiver::class.java).setAction(if (yes) "yes" else "no").putExtra("id", Approvals.id)
        val pi = PendingIntent.getBroadcast(c, if (yes) 1 else 2, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val action = Notification.Action.Builder(null, label, pi)
        if (Build.VERSION.SDK_INT >= 31) action.setAuthenticationRequired(yes)
        return action.build()
    }

    fun approval(c: Context, text: String) {
        val b = builder(c, "अनुमति चाहिए", text.take(400)) ?: return
        b.addAction(answer(c, "हाँ, करें", true)).addAction(answer(c, "नहीं", false))
        manager(c).notify(APPROVAL, b.build())
    }

    fun done(c: Context, text: String) {
        val b = builder(c, "AI का जवाब तैयार है", text.take(200)) ?: return
        manager(c).notify(DONE, b.build())
    }

    fun clearApproval(c: Context) = manager(c).cancel(APPROVAL)
}

class ApprovalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.getIntExtra("id", -1) == Approvals.id) Approvals.pending?.complete(intent.action == "yes")
        Notify.clearApproval(context)
    }
}
