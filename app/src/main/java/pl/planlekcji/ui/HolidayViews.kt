package pl.planlekcji.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.R
import pl.planlekcji.domain.HolidayBreak
import pl.planlekcji.domain.HolidayGreeting
import pl.planlekcji.domain.TimeFormat
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun holidayTitle(greeting: HolidayGreeting): Int = when (greeting) {
    HolidayGreeting.CHRISTMAS -> R.string.holiday_christmas_title
    HolidayGreeting.NEW_YEAR -> R.string.holiday_new_year_title
}

private fun holidayText(greeting: HolidayGreeting): Int = when (greeting) {
    HolidayGreeting.CHRISTMAS -> R.string.holiday_christmas_text
    HolidayGreeting.NEW_YEAR -> R.string.holiday_new_year_text
}

/** Okno z życzeniami przy wejściu do aplikacji: raz na święta i raz na Nowy Rok. */
@Composable
fun HolidayDialog() {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val seen by app.settings.holidaySeen.collectAsStateWithLifecycle()
    val greeting = HolidayBreak.greeting(LocalDate.now()) ?: return
    if (seen == greeting.name) return
    val close = { app.settings.setHolidaySeen(greeting.name) }

    Dialog(onDismissRequest = close) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(28.dp)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
            ) {
                ChristmasTree(Modifier.size(width = 120.dp, height = 140.dp))
                Greeting(greeting)
                Button(onClick = close, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(stringResource(R.string.holiday_thanks))
                }
            }
        }
    }
}

/** Karta świąteczna w zakładce „Plan”, pokazywana zamiast planu lekcji. */
@Composable
fun HolidayCard(greeting: HolidayGreeting, today: LocalDate) {
    AppCard {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        ) {
            ChristmasTree(Modifier.size(width = 190.dp, height = 220.dp))
            Greeting(greeting)
            val days = HolidayBreak.daysLeft(today)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(
                        stringResource(R.string.holiday_plan_back, TimeFormat.dayAndMonth(HolidayBreak.BACK_TO_SCHOOL)),
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        stringResource(if (days == 1) R.string.holiday_days_one else R.string.holiday_days_many, days),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun Greeting(greeting: HolidayGreeting) {
    Text(
        stringResource(holidayTitle(greeting)),
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
    )
    Text(
        stringResource(holidayText(greeting)),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
}

private class Light(val x: Float, val y: Float, val color: Color, val phase: Float)

private val Gold = Color(0xFFFFCB52)
private val Red = Color(0xFFFF6B5E)
private val Blue = Color(0xFF85B7EB)

/** Światełka na choince; położenie jako ułamek szerokości i wysokości rysunku. */
private val lights = listOf(
    Light(0.50f, 0.27f, Red, 0.0f),
    Light(0.41f, 0.37f, Gold, 0.35f),
    Light(0.59f, 0.40f, Blue, 0.7f),
    Light(0.36f, 0.53f, Blue, 0.15f),
    Light(0.50f, 0.55f, Gold, 0.55f),
    Light(0.65f, 0.58f, Red, 0.85f),
    Light(0.27f, 0.76f, Red, 0.45f),
    Light(0.42f, 0.72f, Gold, 0.9f),
    Light(0.57f, 0.77f, Blue, 0.25f),
    Light(0.74f, 0.76f, Gold, 0.65f),
)

/** Prosta choinka z gwiazdą i spokojnie migającymi światełkami. */
@Composable
private fun ChristmasTree(modifier: Modifier = Modifier) {
    // Wartość czytana dopiero przy rysowaniu, więc animacja nie przebudowuje ekranu.
    val time = rememberInfiniteTransition(label = "lights")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "time")
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = Color(0xFF8A5A3C),
            topLeft = Offset(w * 0.45f, h * 0.84f),
            size = Size(w * 0.10f, h * 0.15f),
            cornerRadius = CornerRadius(w * 0.02f),
        )
        // Od dołu, żeby wyższe piętra nachodziły na niższe.
        tier(top = 0.44f, bottom = 0.87f, halfWidth = 0.38f, color = Color(0xFF2E7D4F))
        tier(top = 0.27f, bottom = 0.64f, halfWidth = 0.30f, color = Color(0xFF37935D))
        tier(top = 0.12f, bottom = 0.44f, halfWidth = 0.21f, color = Color(0xFF43A86C))
        star(Offset(w * 0.5f, h * 0.10f), radius = h * 0.075f)
        for (light in lights) {
            val glow = 0.5f + 0.5f * sin(2 * PI * (time.value + light.phase)).toFloat()
            val center = Offset(w * light.x, h * light.y)
            drawCircle(light.color.copy(alpha = 0.30f * glow), radius = h * 0.038f, center = center)
            drawCircle(light.color.copy(alpha = 0.55f + 0.45f * glow), radius = h * 0.018f, center = center)
        }
    }
}

private fun DrawScope.tier(top: Float, bottom: Float, halfWidth: Float, color: Color) {
    val path = Path().apply {
        moveTo(size.width * 0.5f, size.height * top)
        lineTo(size.width * (0.5f + halfWidth), size.height * bottom)
        lineTo(size.width * (0.5f - halfWidth), size.height * bottom)
        close()
    }
    drawPath(path, color, style = Fill)
    // Obrys tym samym kolorem zaokrągla rogi.
    drawPath(path, color, style = Stroke(width = size.width * 0.05f, join = StrokeJoin.Round))
}

private fun DrawScope.star(center: Offset, radius: Float) {
    val path = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) radius else radius * 0.45f
        val angle = -PI / 2 + i * PI / 5
        val x = center.x + r * cos(angle).toFloat()
        val y = center.y + r * sin(angle).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, Gold)
}
