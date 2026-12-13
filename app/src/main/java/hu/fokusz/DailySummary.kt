package hu.fokusz

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import java.time.LocalDate
import java.time.LocalTime

/** Esti értesítés a napról: szerzett idő, közösségi használat, teljesített feladatok. */
internal object DailySummary {
    private const val CHANNEL = "fokusz-daily-summary"
    private const val ID = 7
    private val AT: LocalTime = LocalTime.of(21, 0)

    private fun prefs(c: Context) = c.getSharedPreferences("fokusz_options_v1", Context.MODE_PRIVATE)

    fun enabled(c: Context): Boolean = prefs(c).getBoolean("daily_summary", true)
    fun setEnabled(c: Context, value: Boolean) { prefs(c).edit().putBoolean("daily_summary", value).apply() }

    /** A szöveg külön függvényben, hogy a Statisztika is használhassa. */
    fun text(c: Context): String {
        val day = ProgressStore.recent(c, 1).lastOrNull()
        val earned = day?.earned ?: 0
        val used = day?.usage ?: 0
        val tasks = day?.tasks ?: 0
        val streak = ProgressStore.streak(c)
        return buildString {
            append("Ma $tasks feladat, +${duration(earned)} szerzett idő, ${duration(used)} a figyelt appokban.")
            if (streak > 0) append(" Sorozat: $streak nap.")
            if (tasks == 0) append(" Még belefér egy rövid quest a sorozatodért!")
        }
    }

    /** A háttérfigyelés hívja: 21:00 után naponta egyszer. */
    fun maybePost(c: Context) {
        if (!enabled(c) || LocalTime.now().isBefore(AT)) return
        val today = LocalDate.now().toString()
        val p = prefs(c)
        if (p.getString("daily_summary_day", null) == today) return
        p.edit().putString("daily_summary_day", today).apply()
        runCatching {
            val manager = c.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Esti összegzés", NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(c, ID, Intent(c, MainActivity::class.java).putExtra("focus_tab", 3)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val body = text(c)
            manager.notify(ID, Notification.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
                .setContentTitle("Fókusz – a mai napod")
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
        }
    }
}

/** Gyorsbeállítás-csempe: egy koppintással 25 perces fókuszblokk indul, és megnyílik a Fókuszmód fül. */
class FocusTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val timer = FocusPrefs.focusTimer(this)
        val running = timer != null && timer.secondsLeft > 0
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = if (running) "Fókusz · ${clock(timer!!.secondsLeft)}" else "Fókusz 25 perc"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = if (running) "Tanulás folyamatban" else "Koppints az indításhoz"
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (FocusPrefs.focusPhase(this) == 2) FocusPrefs.clearFocus(this)
        if (FocusPrefs.focusPhase(this) == 0) {
            FocusPrefs.startFocus(this, 1500, FocusPrefs.selectedSubject(this))
        }
        val intent = Intent(this, MainActivity::class.java).putExtra("focus_tab", 5)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching {
            if (Build.VERSION.SDK_INT >= 34) {
                startActivityAndCollapse(PendingIntent.getActivity(this, 25, intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            } else {
                startActivityAndCollapse(intent)
            }
        }
        onStartListening()
    }
}
