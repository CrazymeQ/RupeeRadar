package com.expensetracker.capture

/**
 * Is capture still working? (spec Phase 5 "listener health"). Pure Kotlin;
 * [CaptureHealthStore] supplies the timestamps and permission state.
 */
object CaptureHealth {

    enum class Issue { SMS_PERMISSION_OFF, NOTIFICATION_ACCESS_OFF, NO_SMS_RECENTLY, NO_NOTIFICATIONS_RECENTLY }

    const val QUIET_DAYS = 3
    private const val DAY = 24 * 60 * 60 * 1000L

    /**
     * @param since          when health tracking started (so a new install is not "quiet")
     * @param usesSms        the user has granted SMS at some point
     * @param usesNotifications the user has enabled notification access at some point
     */
    fun issues(
        now: Long, since: Long, lastSms: Long?, lastNotification: Long?,
        smsGranted: Boolean, notificationAccess: Boolean, usesSms: Boolean, usesNotifications: Boolean
    ): List<Issue> = buildList {
        if (usesSms && !smsGranted) add(Issue.SMS_PERMISSION_OFF)
        if (usesNotifications && !notificationAccess) add(Issue.NOTIFICATION_ACCESS_OFF)
        if (smsGranted && quiet(now, lastSms ?: since)) add(Issue.NO_SMS_RECENTLY)
        if (notificationAccess && usesNotifications && quiet(now, lastNotification ?: since)) add(Issue.NO_NOTIFICATIONS_RECENTLY)
    }

    private fun quiet(now: Long, last: Long) = now - last > QUIET_DAYS * DAY

    fun message(i: Issue): String = when (i) {
        Issue.SMS_PERMISSION_OFF -> "SMS permission is off — bank SMS aren't being read"
        Issue.NOTIFICATION_ACCESS_OFF -> "Notification access is off — UPI app alerts aren't being read"
        Issue.NO_SMS_RECENTLY -> "No bank SMS read for $QUIET_DAYS+ days — the phone may be stopping the app"
        Issue.NO_NOTIFICATIONS_RECENTLY -> "No payment notifications read for $QUIET_DAYS+ days"
    }
}
