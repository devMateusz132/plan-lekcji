package pl.planlekcji.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.sync.SyncScheduler
import pl.planlekcji.ui.theme.PlanLekcjiTheme
import pl.planlekcji.widget.WidgetRefresher

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PlanLekcjiTheme {
                var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
                var showAccount by rememberSaveable { mutableStateOf(false) }

                if (showAccount) {
                    BackHandler { showAccount = false }
                    AccountRoute(onBack = { showAccount = false })
                    return@PlanLekcjiTheme
                }
                if (tab != Tab.TODAY) BackHandler { tab = Tab.TODAY }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            Tab.entries.forEach { item ->
                                NavigationBarItem(
                                    selected = tab == item,
                                    onClick = { tab = item },
                                    icon = { Icon(item.icon, contentDescription = null) },
                                    label = { Text(stringResource(item.label)) },
                                )
                            }
                        }
                    },
                ) { padding ->
                    when (tab) {
                        Tab.TODAY, Tab.WEEK -> TodayRoute(
                            mode = if (tab == Tab.WEEK) ViewMode.WEEK else ViewMode.DAY,
                            contentPadding = padding,
                            onOpenAccount = { showAccount = true },
                            onShowDay = { tab = Tab.TODAY },
                        )
                        Tab.SETTINGS -> SettingsRoute(contentPadding = padding, onOpenAccount = { showAccount = true })
                    }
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
        // Nowa wersja na GitHubie? (najwyżej raz na kilka godzin)
        lifecycleScope.launch { app.updater.checkIfDue() }
    }

    private enum class Tab(val label: Int, val icon: ImageVector) {
        TODAY(R.string.tab_today, Icons.Filled.Home),
        WEEK(R.string.tab_week, Icons.Filled.DateRange),
        SETTINGS(R.string.tab_settings, Icons.Filled.Settings),
    }

    private companion object {
        const val SYNC_ON_OPEN_AFTER_MILLIS = 30 * 60 * 1000L
    }
}
