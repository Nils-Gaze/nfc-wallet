package io.github.temenossavant.lattice.quick

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import io.github.temenossavant.lattice.LatticeApp
import io.github.temenossavant.lattice.MainActivity
import io.github.temenossavant.lattice.R
import io.github.temenossavant.lattice.data.CrashLog

/**
 * Home-screen widget and Quick Settings tile. Both just open the app straight to your chosen
 * quick-access pass after you authenticate; neither shows any wallet content on its own.
 */
object QuickAccess {
    const val ACTION_QUICK = "io.github.temenossavant.lattice.QUICK"

    fun intent(context: Context): Intent =
        Intent(context, MainActivity::class.java).setAction(ACTION_QUICK)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun pending(context: Context, code: Int, i: Intent): PendingIntent =
        PendingIntent.getActivity(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun refresh(context: Context) {
        try {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, QuickWidget::class.java))
            if (ids.isNotEmpty()) QuickWidget.update(context, mgr, ids)
        } catch (e: Exception) {
            CrashLog.record("widget refresh", e)
        }
        runCatching { TileService.requestListeningState(context, ComponentName(context, QuickTileService::class.java)) }
    }
}

class QuickWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        try { update(context, appWidgetManager, appWidgetIds) } catch (e: Exception) { CrashLog.record("widget", e) }
    }

    companion object {
        fun update(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val app = context.applicationContext as LatticeApp
            val hasQuick = app.settings.quickItemId != null
            val views = RemoteViews(context.packageName, R.layout.widget_quick).apply {
                setTextViewText(R.id.widget_quick, if (hasQuick) "Quick pass" else "Choose a quick pass")
                setOnClickPendingIntent(R.id.widget_quick, QuickAccess.pending(context, 1, QuickAccess.intent(context)))
                setOnClickPendingIntent(
                    R.id.widget_open,
                    QuickAccess.pending(context, 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)),
                )
            }
            mgr.updateAppWidget(ids, views)
        }
    }
}

class QuickTileService : TileService() {
    override fun onStartListening() {
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = "Quick pass"
            subtitle = "Lattice Wallet"
            updateTile()
        }
    }

    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated") // the Intent overload is only used below API 34
    override fun onClick() {
        val i = QuickAccess.intent(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(QuickAccess.pending(this, 3, i))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
