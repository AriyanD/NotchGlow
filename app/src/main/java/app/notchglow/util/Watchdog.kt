package app.notchglow.util

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import app.notchglow.receiver.WatchdogReceiver

/**
 * AlarmManager based safety nets that keep working after the app process has been killed:
 *  - a short "brightness guard" armed while a ring has borrowed the system brightness, so a
 *    killed/crashed session can never leave the phone stuck at a dark brightness;
 *  - a slow "health check" that revives the notification listener / accessibility service.
 */
object Watchdog {
    const val ACTION_HEALTH = "app.notchglow.action.HEALTH_CHECK"
    const val ACTION_BRIGHTNESS = "app.notchglow.action.BRIGHTNESS_GUARD"
    private const val REQ_HEALTH = 4103
    private const val REQ_BRIGHTNESS = 4104
    private const val HEALTH_INTERVAL_MS = 15 * 60_000L
    const val BRIGHTNESS_GUARD_MS = 30_000L

    private fun pending(ctx: Context, action: String, req: Int, create: Boolean): PendingIntent? =
        PendingIntent.getBroadcast(
            ctx, req,
            Intent(ctx, WatchdogReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or
                if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE
        )

    private fun arm(ctx: Context, action: String, req: Int, delayMs: Long) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pending(ctx, action, req, create = true) ?: return
        runCatching {
            am.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs, pi
            )
        }
    }

    private fun cancel(ctx: Context, action: String, req: Int) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        pending(ctx, action, req, create = false)?.let { runCatching { am.cancel(it) } }
    }

    fun armBrightnessGuard(ctx: Context) = arm(ctx, ACTION_BRIGHTNESS, REQ_BRIGHTNESS, BRIGHTNESS_GUARD_MS)
    fun cancelBrightnessGuard(ctx: Context) = cancel(ctx, ACTION_BRIGHTNESS, REQ_BRIGHTNESS)
    fun scheduleHealthCheck(ctx: Context) = arm(ctx, ACTION_HEALTH, REQ_HEALTH, HEALTH_INTERVAL_MS)
    fun cancelHealthCheck(ctx: Context) = cancel(ctx, ACTION_HEALTH, REQ_HEALTH)
}
