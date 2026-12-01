package pl.planlekcji.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp

/** Odświeża widgety po dzwonku, po restarcie telefonu i po zmianie godziny lub strefy czasowej. */
class RefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlanLekcjiApp
        val pending = goAsync()
        // Tyknięcie paska postępu przychodzi tylko z naszego alarmu; zdarzenia systemowe zawsze odświeżają wszystko.
        val liveOnly = intent.action == ACTION_REFRESH && intent.getBooleanExtra(EXTRA_LIVE_ONLY, false)
        app.appScope.launch {
            try {
                WidgetRefresher.refresh(app, liveOnly)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "pl.planlekcji.action.REFRESH_WIDGETS"
        const val EXTRA_LIVE_ONLY = "live_only"
    }
}
