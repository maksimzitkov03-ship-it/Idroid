package com.idroid.launcher

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Нужен для шторки: отдаёт лаунчеру список активных уведомлений (после разрешения в настройках). */
class NotifService : NotificationListenerService() {

    companion object {
        @Volatile var instance: NotifService? = null
        @Volatile var listener: (() -> Unit)? = null
    }

    override fun onListenerConnected() {
        instance = this
        listener?.invoke()
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        listener?.invoke()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        listener?.invoke()
    }
}
