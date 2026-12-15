package pl.planlekcji.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.notify.AppTheme
import pl.planlekcji.widget.WidgetRefresher

/** Wybór wyglądu: trzy karty z miniaturką (tło + akcent + kolor przedmiotu). */
@Composable
fun ThemePicker() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val current by app.settings.theme.collectAsStateWithLifecycle()

    Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        ThemeOption(AppTheme.SYSTEM, R.string.theme_system, Color(0xFF2B2C31), Color(0xFF8E93A6), current, Modifier.weight(1f)) { app.settings.setTheme(it) }
        ThemeOption(AppTheme.NAVY_CORAL, R.string.theme_navy_coral, Color(0xFFF6F6FB), Color(0xFF1F2A5C), current, Modifier.weight(1f)) { app.settings.setTheme(it) }
        ThemeOption(AppTheme.AMOLED, R.string.theme_amoled, Color.Black, Color(0xFFF0997B), current, Modifier.weight(1f)) { app.settings.setTheme(it) }
    }

    val weekLandscape by app.settings.weekLandscape.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.setting_week_landscape), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.setting_week_landscape_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = weekLandscape, onCheckedChange = app.settings::setWeekLandscape)
    }

    val winterEffects by app.settings.winterEffects.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(R.string.setting_winter_effects), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.setting_winter_effects_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = winterEffects,
            onCheckedChange = { on ->
                app.settings.setWinterEffects(on)
                WidgetRefresher.refreshAsync(app) // czapka śniegu na widgetach
            },
        )
    }
}

@Composable
private fun ThemeOption(
    theme: AppTheme,
    label: Int,
    background: Color,
    accent: Color,
    current: AppTheme,
    modifier: Modifier,
    onSelect: (AppTheme) -> Unit,
) {
    val selected = theme == current
    Surface(
        onClick = { onSelect(theme) },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(10.dp)) {
            // Miniaturka: tło motywu, pasek akcentu i „lekcja” w kolorze przedmiotu.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .background(background, RoundedCornerShape(10.dp))
                    .padding(8.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.width(28.dp).height(6.dp).background(accent, CircleShape))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                            .background(if (theme == AppTheme.AMOLED) Color(0xFF0E0E11) else Color(0xFFE1F5EE), RoundedCornerShape(5.dp)),
                    ) {
                        Box(Modifier.width(4.dp).height(18.dp).background(Color(0xFF1D9E75), RoundedCornerShape(2.dp)))
                    }
                }
            }
            Text(
                stringResource(label),
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .size(6.dp)
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape),
            )
        }
    }
}
