package pl.planlekcji.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import android.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.planlekcji.ui.theme.isAppInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import pl.planlekcji.domain.HolidayBreak
import pl.planlekcji.notify.Notifications
import java.time.LocalDate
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
        val app = application as PlanLekcjiApp
        setContent {
            val theme by app.settings.theme.collectAsStateWithLifecycle()
            val dark = isAppInDarkTheme(theme)
            // Ikony paska stanu muszą być jasne także wtedy, gdy AMOLED jest ciemny przy jasnym telefonie.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose { }
            }
            // Zimą nad całą aplikacją pada delikatny śnieg (warstwa nie łapie dotyku).
            PlanLekcjiTheme(theme = theme) { WithSnowfall {
                // Powiadomienie o ocenach, terminarzu lub frekwencji otwiera od razu swoją zakładkę.
                val requested = intent?.getStringExtra(Notifications.EXTRA_TAB)
                var tab by rememberSaveable {
                    mutableStateOf(
                        when (requested) {
                            Notifications.TAB_GRADES -> Tab.GRADES
                            Notifications.TAB_EVENTS -> Tab.EVENTS
                            Notifications.TAB_ATTENDANCE -> Tab.ATTENDANCE
                            else -> Tab.TODAY
                        },
                    )
                }
                // Zakładka „Plan” ma przełącznik: dzień albo tydzień.
                var planMode by rememberSaveable { mutableStateOf(ViewMode.DAY) }
                var showAccount by rememberSaveable { mutableStateOf(false) }
                // Ustawienia otwiera zębatka w nagłówku ekranów (dolny pasek ma tylko zakładki z treścią).
                var showSettings by rememberSaveable { mutableStateOf(false) }
                val weekLandscape by app.settings.weekLandscape.collectAsStateWithLifecycle()

                // Tydzień obraca ekran do poziomu; pozostałe ekrany wracają do ustawienia telefonu.
                // W przerwie świątecznej zamiast planu są życzenia, więc nie ma czego obracać.
                val wantLandscape = tab == Tab.TODAY && planMode == ViewMode.WEEK && weekLandscape && !showAccount && !showSettings &&
                    !HolidayBreak.isActive(LocalDate.now())
                DisposableEffect(wantLandscape) {
                    requestedOrientation = if (wantLandscape) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    onDispose { }
                }

                // Pytanie o aktualizację — przy wejściu do aplikacji, także na ekranie logowania.
                UpdateDialog()

                // Logowanie jest wymagane: bez konta Librus widać tylko ekran logowania.
                val session by app.sessionStore.session.collectAsStateWithLifecycle()
                if (session == null) {
                    AccountRoute(onBack = null)
                    return@WithSnowfall
                }

                HolidayDialog()

                if (showAccount) {
                    BackHandler { showAccount = false }
                    AccountRoute(onBack = { showAccount = false })
                    return@WithSnowfall
                }
                if (showSettings) {
                    BackHandler { showSettings = false }
                    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                        SettingsRoute(
                            contentPadding = WindowInsets.safeDrawing.asPaddingValues(),
                            onOpenAccount = { showAccount = true },
                            onBack = { showSettings = false },
                        )
                    }
                    return@WithSnowfall
                }
                // Wstecz: z innej zakładki do planu, a z tygodnia do dnia.
                BackHandler(enabled = tab != Tab.TODAY || planMode == ViewMode.WEEK) {
                    if (tab != Tab.TODAY) tab = Tab.TODAY else planMode = ViewMode.DAY
                }
                val openSettings = { showSettings = true }

                val content: @Composable (PaddingValues) -> Unit = { padding ->
                    // Zmiana zakładki albo widoku planu: krótkie przenikanie zamiast twardego przeskoku.
                    Crossfade(targetState = tab to planMode, animationSpec = tween(220), label = "tab") { (current, mode) ->
                        when (current) {
                            Tab.TODAY -> TodayRoute(
                                mode = mode,
                                contentPadding = padding,
                                onOpenAccount = { showAccount = true },
                                onOpenSettings = openSettings,
                                onMode = { planMode = it },
                                onOpenEvents = { tab = Tab.EVENTS },
                            )
                            Tab.EVENTS -> EventsRoute(contentPadding = padding, onOpenSettings = openSettings)
                            Tab.GRADES -> GradesRoute(contentPadding = padding, onOpenSettings = openSettings)
                            Tab.ATTENDANCE -> AttendanceRoute(contentPadding = padding, onOpenSettings = openSettings)
                        }
                    }
                }

                if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                    // Poziomo: nawigacja z boku, cała wysokość ekranu dla planu.
                    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
                        Row {
                            NavigationRail(
                                modifier = Modifier.snowFree(),
                                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start),
                            ) {
                                Spacer(Modifier.weight(1f))
                                Tab.entries.forEach { item ->
                                    NavigationRailItem(
                                        selected = tab == item,
                                        onClick = { tab = item },
                                        icon = { Icon(item.icon, contentDescription = null) },
                                        label = { Text(stringResource(item.label), maxLines = 1, softWrap = false) },
                                    )
                                }
                                Spacer(Modifier.weight(1f))
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                content(
                                    WindowInsets.safeDrawing
                                        .only(WindowInsetsSides.Top + WindowInsetsSides.End + WindowInsetsSides.Bottom)
                                        .asPaddingValues(),
                                )
                            }
                        }
                    }
                } else {
                    Scaffold(
                        bottomBar = {
                            // Pasek zakładek jest „pod dachem”: śnieg za nim nie pada.
                            NavigationBar(modifier = Modifier.snowFree()) {
                                Tab.entries.forEach { item ->
                                    NavigationBarItem(
                                        selected = tab == item,
                                        onClick = { tab = item },
                                        icon = { Icon(item.icon, contentDescription = null) },
                                        label = { Text(stringResource(item.label), maxLines = 1, softWrap = false) },
                                    )
                                }
                            }
                        },
                        content = content,
                    )
                }
            } }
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
            if (System.currentTimeMillis() - last > SYNC_ON_OPEN_AFTER_MILLIS) {
                SyncScheduler.syncSoon(this) // pełna synchronizacja pobierze też szczęśliwy numerek
            } else {
                // Plan świeży, ale numerek po południu zmienia się na następny dzień: pobieramy tylko jego.
                app.appScope.launch { app.librusSync.refreshLuckyNumberOnOpen() }
            }
            // Rozpiska sal: każde wejście sprawdza na GitHubie, czy jest nowsza (mały plik, bez Librusa).
            app.appScope.launch { app.librusSync.refreshPresetOnOpen() }
        }
        // Nowa wersja na GitHubie? Sprawdzamy przy każdym wejściu (zapytanie warunkowe, ETag);
        // jeśli jest, od razu pojawia się okno z pytaniem.
        lifecycleScope.launch { app.updater.checkIfDue() }
    }

    private enum class Tab(val label: Int, val icon: ImageVector) {
        // Nazwa TODAY zostaje: zapisany stan ekranu z poprzedniej wersji odczytuje ją po aktualizacji.
        TODAY(R.string.tab_plan, Icons.Filled.DateRange),
        EVENTS(R.string.tab_events, Icons.AutoMirrored.Filled.List),
        GRADES(R.string.tab_grades, Icons.Filled.Star),
        ATTENDANCE(R.string.tab_attendance, Icons.Filled.CheckCircle),
    }

    private companion object {
        const val SYNC_ON_OPEN_AFTER_MILLIS = 15 * 60 * 1000L
        // Domyślne przyciemnienie paska nawigacji w trybie przycisków (jak w enableEdgeToEdge).
        val LIGHT_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}
