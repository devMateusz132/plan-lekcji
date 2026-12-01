package pl.planlekcji.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.sync.SyncScheduler
import pl.planlekcji.ui.theme.PlanLekcjiTheme
import pl.planlekcji.widget.WidgetRefresher

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PlanLekcjiTheme {
                var showAccount by rememberSaveable { mutableStateOf(false) }
                if (showAccount) {
                    BackHandler { showAccount = false }
                    AccountRoute(onBack = { showAccount = false })
                } else {
                    TodayRoute(onOpenAccount = { showAccount = true })
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Przy okazji otwarcia aplikacji: widgety na pewno aktualne, a alarm ustawiony.
        WidgetRefresher.refreshAsync(this)

        // Po otwarciu aplikacji odświeżamy plan, jeśli ostatnia synchronizacja była dawno.
        val app = application as PlanLekcjiApp
        if (app.sessionStore.session.value != null) {
            val last = app.syncStatus.status.value.lastSuccessAtMillis ?: 0L
            if (System.currentTimeMillis() - last > SYNC_ON_OPEN_AFTER_MILLIS) SyncScheduler.syncSoon(this)
        }
    }

    private companion object {
        const val SYNC_ON_OPEN_AFTER_MILLIS = 30 * 60 * 1000L
    }
}
