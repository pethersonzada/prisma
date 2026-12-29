package br.com.xwatch.xs1

import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * Explicitly opt-in local filter. Real forwarding remains disabled until the user confirms the test on hardware. Never stores or logs notification content.
 */
class XWatchNotificationListener : NotificationListenerService() {
    private val policy=NotificationPolicy()
    override fun onNotificationPosted(sbn:StatusBarNotification) {
        val prefs=getSharedPreferences("companion",MODE_PRIVATE)
        if(!prefs.getBoolean("notification_opt_in",false) || sbn.packageName==packageName)return
        val allowed=try{CompanionStore(this).use{it.allowedApps()}}catch(_:Exception){return}
        val awake=getSystemService(PowerManager::class.java).isInteractive
        if(policy.accept(sbn.packageName,allowed,true,awake,prefs.getBoolean("notification_screen_filter",true),SystemClock.elapsedRealtime())){
            // Count only; the content is forwarded in memory exclusively after the user confirms the test.
            prefs.edit().putLong("notification_eligible_count",prefs.getLong("notification_eligible_count",0)+1).apply()
            if(prefs.getBoolean("notification_verified",false)){
                val extras=sbn.notification.extras
                val title=policy.text(extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty())
                val body=policy.text(extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString().orEmpty())
                if(title.isNotBlank() || body.isNotBlank())BleSessionOwner.deliverNotification(sbn.packageName,title,body)
            }
        }
    }
}

