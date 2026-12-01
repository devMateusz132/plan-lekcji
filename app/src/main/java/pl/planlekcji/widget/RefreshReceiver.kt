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
        app.appScope.launch {
            try {
                WidgetRefresher.refresh(app)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "pl.planlekcji.action.REFRESH_WIDGETS"
    }
}
