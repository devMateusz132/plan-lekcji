package pl.planlekcji.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import pl.planlekcji.ui.theme.PlanLekcjiTheme
import pl.planlekcji.widget.WidgetRefresher

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PlanLekcjiTheme {
                TodayRoute()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Przy okazji otwarcia aplikacji: widgety na pewno aktualne, a alarm ustawiony.
        WidgetRefresher.refreshAsync(this)
    }
}
