package io.github.x4cesu.sabi.kit

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.x4cesu.sabi.MainActivity
import io.github.x4cesu.sabi.R
import io.github.x4cesu.sabi.container
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One notification. [page] opens when it is tapped. A newer notice with the same [tag] replaces it. */
data class Notice(val tag: String, val title: String, val text: String, val lockScreenText: String, val page: Page)

/** Decides what to remind about. It has no side effects, so it is easy to test. */
interface ReminderSource {
    /** Everything that became due after [from], up to and including [to]. */
    suspend fun between(from: Instant, to: Instant): List<Notice>

    suspend fun nextAfter(time: Instant): Instant?

    /** Tags whose notice is still true. Others are removed from the notification bar. */
    suspend fun stillTrue(tags: Set<String>): Set<String> = tags
}

/** Older reminders than this are no longer useful after a phone was off. */
private val CATCH_UP: Duration = Duration.ofDays(7)

/** The shortest one Android allows without a special permission. */
private val WINDOW: Duration = Duration.ofMinutes(10)

class Reminders(
    private val context: Context,
    private val source: ReminderSource,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) {
    private val lock = Mutex()
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Shows what is due and sets one alarm for the next one. Safe to call at any time. */
    suspend fun refresh() = lock.withLock {
        val now = time.now()
        val saved = settings.current()
        // Nothing saved means a fresh app. A time in the future means the clock was set back.
        val last = Instant.ofEpochMilli(saved.remindedUntil).takeIf { saved.remindedUntil > 0 && it <= now } ?: now
        source.between(maxOf(last, now - CATCH_UP), now).forEach(::show)
        settings.update { it.copy(remindedUntil = now.toEpochMilli()) }
        val shown = manager.activeNotifications.mapNotNull { it.tag }.toSet()
        (shown - source.stillTrue(shown)).forEach { manager.cancel(it, ID) }
        setAlarm(source.nextAfter(now))
    }

    fun clear() = manager.cancelAll()

    fun areAllowed(): Boolean {
        createChannel()
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL).importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Two alarms for one moment, because neither is good at both. Whichever comes first does the work, and the other finds nothing to do. */
    private fun setAlarm(at: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val asleep = ReminderReceiver.alarm(context, 0)
        val awake = ReminderReceiver.alarm(context, 1)
        alarms.cancel(asleep)
        alarms.cancel(awake)
        if (at == null) return
        // Also works while the phone sleeps, but Android may take up to an hour.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), asleep)
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), WINDOW.toMillis(), awake)
    }

    private fun show(notice: Notice) {
        createChannel()
        fun base() = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification).setColor(context.getColor(R.color.notification_accent))
        val notification = base()
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setStyle(Notification.BigTextStyle().bigText(notice.text))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(MainActivity.pageIntent(context, notice.page))
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(base().setContentTitle(notice.lockScreenText).build())
            .build()
        manager.notify(notice.tag, ID, notification)
    }

    private fun createChannel() = manager.createNotificationChannel(
        NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        },
    )

    private companion object {
        const val CHANNEL = "reminders"
        const val ID = 1
    }
}

/** The alarm itself, and restarts, updates or clock changes, after which Android forgets the alarm. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.container
        val pending = goAsync()
        container.scope.launch {
            try {
                container.refresh()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        fun alarm(context: Context, code: Int): PendingIntent = PendingIntent.getBroadcast(
            context, code, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
