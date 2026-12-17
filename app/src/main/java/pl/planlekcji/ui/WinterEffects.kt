package pl.planlekcji.ui

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.planlekcji.PlanLekcjiApp
import pl.planlekcji.domain.WinterSeason
import pl.planlekcji.ui.theme.LocalDarkTheme
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Efekty zimowe są włączone w ustawieniach i trwa sezon (grudzień, styczeń, luty). */
@Composable
fun rememberWinterEffects(): Boolean {
    val app = LocalContext.current.applicationContext as PlanLekcjiApp
    val enabled by app.settings.winterEffects.collectAsStateWithLifecycle()
    val inSeason = remember { WinterSeason.isActive(LocalDate.now()) }
    return enabled && inSeason
}

/**
 * Ruch jest dozwolony: system nie ma wyłączonych animacji i nie oszczędza baterii.
 * Sprawdzane na nowo przy każdym powrocie do aplikacji.
 */
@Composable
private fun rememberMotionAllowed(resumed: Boolean): Boolean {
    val context = LocalContext.current
    return remember(resumed) { resumed && systemMotionEnabled(context) }
}

private fun systemMotionEnabled(context: Context): Boolean {
    val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    val powerSave = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
    return scale > 0f && !powerSave
}

/** Połączenie przewijania listy ze śniegiem; null, gdy śnieg jest wyłączony. */
private val LocalSnowScroll = staticCompositionLocalOf<NestedScrollConnection?> { null }

/** Obszary, nad którymi śnieg nie pada (np. dolny pasek zakładek); null, gdy śnieg jest wyłączony. */
private val LocalSnowShelter = staticCompositionLocalOf<SnowShelter?> { null }

/** Prostokąty (we współrzędnych okna) zasłaniające śnieg. Zmiana od razu przerysowuje warstwę. */
private class SnowShelter {
    val areas = mutableStateMapOf<Any, Rect>()
}

/**
 * Treść aplikacji z padającym śniegiem (warstwa nie łapie dotyku). Śnieg jest osadzony
 * w scenie: przewinięcie listy przesuwa płatki razem z treścią, bliższe mocniej niż dalsze,
 * więc nie wygląda jak naklejka na ekranie. Listy podpinają się przez [snowScroll],
 * a paski nawigacji chowają się spod śniegu przez [snowFree].
 */
@Composable
fun WithSnowfall(content: @Composable () -> Unit) {
    val winter = rememberWinterEffects()
    val field = remember { SnowField() }
    val shelter = remember { SnowShelter() }
    val scrollConnection = remember(field) {
        object : NestedScrollConnection {
            // Dostajemy przesunięcie, które lista faktycznie wykonała (także przy rzucie palcem).
            // Liczy się tylko pion: przesunięcie poziomego paska (np. ocen) to ruch małego
            // fragmentu treści, a nie całej sceny, więc śnieg ma wtedy stać.
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                field.scrollBy(consumed.y)
                return Offset.Zero
            }
        }
    }
    CompositionLocalProvider(
        LocalSnowScroll provides if (winter) scrollConnection else null,
        LocalSnowShelter provides if (winter) shelter else null,
    ) {
        Box(Modifier.fillMaxSize()) {
            content()
            if (winter) SnowfallOverlay(field, shelter)
        }
    }
}

/**
 * Śnieg przesuwa się razem z tą listą. Modyfikator kładzie się na samej liście (przed
 * `verticalScroll`, a w `LazyColumn` w parametrze `modifier`), czyli pod `PullToRefreshBox`.
 * Dzięki temu śnieg widzi tylko przewinięcie treści, a nie pociągnięcie do odświeżenia,
 * którego lista nie wykonuje (wcześniej płatki zjeżdżały wtedy w dół i już nie wracały).
 */
fun Modifier.snowScroll(): Modifier = composed {
    val connection = LocalSnowScroll.current
    if (connection == null) Modifier else Modifier.nestedScroll(connection)
}

/** Nad tym elementem (np. paskiem zakładek) śnieg nie pada: płatki znikają za nim. */
fun Modifier.snowFree(): Modifier = composed {
    val shelter = LocalSnowShelter.current
    if (shelter == null) {
        Modifier
    } else {
        val key = remember { Any() }
        DisposableEffect(shelter, key) { onDispose { shelter.areas.remove(key) } }
        Modifier.onGloballyPositioned { coordinates ->
            val bounds = coordinates.boundsInWindow()
            if (shelter.areas[key] != bounds) shelter.areas[key] = bounds
        }
    }
}

@Composable
private fun SnowfallOverlay(field: SnowField, shelter: SnowShelter) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    // Aplikacja w tle albo zasłonięta: pętla klatek staje, telefon nic nie liczy.
    if (!rememberMotionAllowed(lifecycleState.isAtLeast(Lifecycle.State.RESUMED))) return

    val dark = LocalDarkTheme.current
    // Na jasnym tle biały płatek znika, więc tam jest chłodny szaroniebieski.
    val color = if (dark) Color.White else Color(0xFF8DA2BA)
    val density = LocalDensity.current.density
    var frame by remember { mutableLongStateOf(0L) }

    LaunchedEffect(field) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                field.step(((now - last) / 1e9f).coerceAtMost(0.05f))
                last = now
                frame = now
            }
        }
    }

    // Położenie warstwy w oknie: obszary bez śniegu są zapisane we współrzędnych okna.
    var origin by remember { mutableStateOf(Offset.Zero) }

    Canvas(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        frame // odczyt stanu: płótno rysuje się na nowo co klatkę, bez rekompozycji
        field.resize(size, density)
        val hidden = Path()
        for (area in shelter.areas.values) hidden.addRect(area.translate(-origin))
        if (hidden.isEmpty) {
            field.draw(this, color)
        } else {
            // Płatki nad paskiem zakładek nie są rysowane: wyglądają, jakby spadały za pasek.
            clipPath(hidden, clipOp = ClipOp.Difference) { field.draw(this, color) }
        }
    }
}

/** Jeden płatek. Pozycje w pikselach, prędkości w pikselach na sekundę. */
private class Flake(
    var x: Float,
    var y: Float,
    val radius: Float,
    val speed: Float,
    val alpha: Float,
    val swayAmplitude: Float,
    val swayFrequency: Float,
    val phase: Float,
    val windFactor: Float,
    /** Jaką część przewinięcia płatek wykonuje razem z treścią (paralaksa: dalsze mniej). */
    val scrollFactor: Float,
    /** Obrót płatka w stopniach i prędkość obrotu w stopniach na sekundę. */
    var rotation: Float,
    val spin: Float,
)

/**
 * Kształt płatka śniegu o promieniu 1: sześć ramion, każde z dwiema parami gałązek.
 * Rysowany kreską i skalowany do rozmiaru płatka, więc liczy się go tylko raz.
 */
private val FLAKE_SHAPE: Path = Path().apply {
    for (arm in 0 until 6) {
        val a = arm * PI.toFloat() / 3f
        val dx = cos(a)
        val dy = sin(a)
        moveTo(0f, 0f)
        lineTo(dx, dy)
        for ((at, len) in listOf(0.45f to 0.32f, 0.72f to 0.22f)) {
            val bx = dx * at
            val by = dy * at
            for (side in listOf(-1f, 1f)) {
                val b = a + side * PI.toFloat() / 4f
                moveTo(bx, by)
                lineTo(bx + cos(b) * len, by + sin(b) * len)
            }
        }
    }
}
private val FLAKE_STROKE = Stroke(width = 0.17f, cap = StrokeCap.Round)

/**
 * Płatki w trzech warstwach głębi: dalsze są mniejsze, wolniejsze i bledsze, co daje
 * lekką paralaksę. Co kilkanaście sekund przechodzi podmuch wiatru.
 */
private class SnowField {
    private val random = Random(System.nanoTime())
    private var flakes: List<Flake> = emptyList()
    private var width = 0f
    private var height = 0f
    private var density = 1f
    private var time = 0f

    private var nextGustAt = 6f
    private var gustStart = -100f
    private var gustDirection = 1f

    fun resize(size: Size, density: Float) {
        if (size.width == width && size.height == height) return
        width = size.width
        height = size.height
        this.density = density
        val areaDp = (width / density) * (height / density)
        val count = (areaDp / DP2_PER_FLAKE).roundToInt().coerceIn(MIN_FLAKES, MAX_FLAKES)
        flakes = List(count) { newFlake(y = random.nextFloat() * height) }
    }

    private fun newFlake(y: Float): Flake {
        val depth = random.nextInt(3) // 0 daleko, 2 blisko
        val d = density
        return Flake(
            x = random.nextFloat() * width,
            y = y,
            radius = (2.4f + 1.2f * depth + random.nextFloat() * 0.8f) * d,
            speed = (16f + 15f * depth + random.nextFloat() * 8f) * d,
            alpha = 0.35f + 0.2f * depth + random.nextFloat() * 0.08f,
            swayAmplitude = (5f + random.nextFloat() * 9f) * d,
            swayFrequency = 0.25f + random.nextFloat() * 0.4f,
            phase = random.nextFloat() * 2f * PI.toFloat(),
            windFactor = 0.5f + 0.25f * depth,
            scrollFactor = 0.55f + 0.225f * depth,
            rotation = random.nextFloat() * 60f,
            spin = (8f + random.nextFloat() * 22f) * (if (random.nextBoolean()) 1f else -1f),
        )
    }

    /** Treść przewinęła się w pionie o [deltaY] pikseli: płatki jadą razem z nią i zawijają się na brzegach. */
    fun scrollBy(deltaY: Float) {
        if (width <= 0f || height <= 0f || deltaY == 0f) return
        for (f in flakes) {
            f.y += deltaY * f.scrollFactor
            wrap(f)
        }
    }

    /** Płatek, który wyjechał za ekran, wraca z przeciwnej strony (śniegu nie ubywa). */
    private fun wrap(f: Flake) {
        val spanY = height + f.radius * 2
        val spanX = width + f.radius * 8
        while (f.y < -f.radius) f.y += spanY
        while (f.y - f.radius > height) f.y -= spanY
        while (f.x < -f.radius * 4) f.x += spanX
        while (f.x > width + f.radius * 4) f.x -= spanX
    }

    private fun wind(): Float {
        if (time >= nextGustAt) {
            gustStart = time
            gustDirection = if (random.nextBoolean()) 1f else -1f
            nextGustAt = time + GUST_SECONDS + 8f + random.nextFloat() * 10f
        }
        val progress = (time - gustStart) / GUST_SECONDS
        val gust = if (progress in 0f..1f) sin(PI.toFloat() * progress) else 0f
        return (BASE_DRIFT_DP + gustDirection * GUST_DP * gust) * density
    }

    fun step(dt: Float) {
        if (width <= 0f || height <= 0f) return
        time += dt
        val wind = wind()
        for (f in flakes) {
            f.y += f.speed * dt
            f.x += wind * f.windFactor * dt
            f.rotation = (f.rotation + f.spin * dt) % 360f
            if (f.y - f.radius > height) {
                f.y = -f.radius - random.nextFloat() * 20f * density
                f.x = random.nextFloat() * width
            }
            if (f.x < -f.radius * 4) f.x += width + f.radius * 8
            if (f.x > width + f.radius * 4) f.x -= width + f.radius * 8
        }
    }

    fun draw(scope: DrawScope, color: Color) {
        val twoPi = 2f * PI.toFloat()
        for (f in flakes) {
            val sway = sin(f.phase + time * f.swayFrequency * twoPi) * f.swayAmplitude
            scope.withTransform({
                translate(f.x + sway, f.y)
                rotate(f.rotation, pivot = Offset.Zero)
                scale(f.radius, f.radius, pivot = Offset.Zero)
            }) {
                drawPath(FLAKE_SHAPE, color.copy(alpha = f.alpha), style = FLAKE_STROKE)
            }
        }
    }

    private companion object {
        const val DP2_PER_FLAKE = 6500f
        const val MIN_FLAKES = 18
        const val MAX_FLAKES = 55
        const val BASE_DRIFT_DP = 3f
        const val GUST_DP = 22f
        const val GUST_SECONDS = 3f
    }
}

/**
 * Karta z czapką śniegu na górnej krawędzi. Czapka powoli rośnie, a dotknięcie karty
 * ją strąca (okruchy spadają po karcie) i po chwili śnieg zaczyna osiadać od nowa.
 */
@Composable
fun SnowCapped(enabled: Boolean, cornerRadius: Dp, content: @Composable () -> Unit) {
    if (!enabled) {
        content()
        return
    }
    val context = LocalContext.current
    val dark = LocalDarkTheme.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val motion = remember { systemMotionEnabled(context) }
    // Bez animacji w systemie czapka jest od razu pełna i nie da się jej strącić.
    val amount = remember { Animatable(if (motion) START_AMOUNT else 1f) }
    val shape = remember { CapShape(Random.nextInt()) }
    val crumbs = remember { Crumbs() }
    var crumbFrame by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        if (motion) amount.animateTo(1f, tween(GROW_MILLIS, easing = LinearOutSlowInEasing))
    }

    val snow = if (dark) Color(0xFFF3F7FC) else Color.White
    val shadow = Color.Black.copy(alpha = if (dark) 0.28f else 0.12f)

    Box(
        modifier = Modifier
            .pointerInput(motion) {
                if (!motion) return@pointerInput
                detectTapGestures {
                    if (amount.value < 0.2f || crumbs.active) return@detectTapGestures
                    scope.launch {
                        crumbs.spawn(size.width.toFloat(), capTopPx(density), amount.value, density, shape)
                        launch {
                            var last = withFrameNanos { it }
                            while (crumbs.active) {
                                withFrameNanos { now ->
                                    crumbs.step(((now - last) / 1e9f).coerceAtMost(0.05f), density)
                                    last = now
                                    crumbFrame = now
                                }
                            }
                            crumbFrame = 0L
                        }
                        amount.animateTo(0f, tween(220))
                        delay(REGROW_DELAY_MILLIS)
                        amount.animateTo(1f, tween(GROW_MILLIS, easing = LinearOutSlowInEasing))
                    }
                }
            }
            .drawWithContent {
                drawContent()
                val top = capTopPx(density)
                val path = shape.path(size.width, top, cornerRadius.toPx(), amount.value, density)
                if (path != null) {
                    translate(top = 1.2f * density) { drawPath(path, shadow) }
                    drawPath(path, snow)
                }
                crumbFrame // odczyt stanu: okruchy rysują się co klatkę, gdy spadają
                crumbs.draw(this, snow)
            }
            .padding(top = CAP_SPACE),
    ) {
        content()
    }
}

/** Miejsce nad kartą na czapkę (karta zaczyna się tyle niżej). */
private val CAP_SPACE = 10.dp
private const val MAX_THICKNESS_DP = 9f
private const val START_AMOUNT = 0.55f
private const val GROW_MILLIS = 45_000
private const val REGROW_DELAY_MILLIS = 1_500L

private fun capTopPx(density: Float) = CAP_SPACE.value * density

/**
 * Kształt czapki: gruba na środku, cienka przy brzegach, z kilkoma miękkimi garbami.
 * Na zaokrąglonych rogach śnieg zsuwa się po łuku karty.
 */
private class CapShape(seed: Int) {
    private val random = Random(seed)
    private val phase1 = random.nextFloat()
    private val phase2 = random.nextFloat()
    private val phase3 = random.nextFloat()

    /** Grubość czapki w punkcie u (0 lewy brzeg, 1 prawy), od 0 do 1. */
    fun thickness(u: Float): Float {
        val envelope = sin(PI.toFloat() * u).coerceAtLeast(0f).pow(0.55f)
        val bumps = 0.72f +
            0.16f * sin(2f * PI.toFloat() * (u * 2.3f + phase1)) +
            0.08f * sin(2f * PI.toFloat() * (u * 5.1f + phase2)) +
            0.04f * sin(2f * PI.toFloat() * (u * 11.7f + phase3))
        return envelope * bumps
    }

    fun path(width: Float, top: Float, radius: Float, amount: Float, density: Float): Path? {
        if (amount <= 0.01f || width <= 0f) return null
        val maxThickness = MAX_THICKNESS_DP * density * amount
        val overlap = 1.5f * density
        val steps = 48
        val r = radius.coerceAtMost(width / 2f)

        fun edge(x: Float): Float = when {
            x < r -> r - sqrt((r * r - (r - x) * (r - x)).coerceAtLeast(0f))
            x > width - r -> r - sqrt((r * r - (x - (width - r)) * (x - (width - r))).coerceAtLeast(0f))
            else -> 0f
        }

        val path = Path()
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val x = u * width
            val y = top + edge(x) - maxThickness * thickness(u)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        for (i in steps downTo 0) {
            val u = i / steps.toFloat()
            val x = u * width
            val t = maxThickness * thickness(u)
            path.lineTo(x, top + edge(x) + t.coerceAtMost(overlap))
        }
        path.close()
        return path
    }
}

/** Okruchy strąconej czapki: lecą w dół po karcie i bledną. */
private class Crumbs {
    private class Crumb(var x: Float, var y: Float, var vx: Float, var vy: Float, val radius: Float, var life: Float)

    private val items = mutableListOf<Crumb>()
    val active: Boolean get() = items.isNotEmpty()

    fun spawn(width: Float, top: Float, amount: Float, density: Float, shape: CapShape) {
        val count = (CRUMBS * amount).roundToInt().coerceAtLeast(4)
        repeat(count) {
            val u = 0.08f + Random.nextFloat() * 0.84f
            items += Crumb(
                x = u * width,
                y = top - MAX_THICKNESS_DP * density * amount * shape.thickness(u) * Random.nextFloat(),
                vx = (Random.nextFloat() - 0.5f) * 60f * density,
                vy = (-30f + Random.nextFloat() * 40f) * density,
                radius = (1.2f + Random.nextFloat() * 1.8f) * density,
                life = 1f,
            )
        }
    }

    fun step(dt: Float, density: Float) {
        val gravity = 520f * density
        val iterator = items.iterator()
        while (iterator.hasNext()) {
            val c = iterator.next()
            c.vy += gravity * dt
            c.x += c.vx * dt
            c.y += c.vy * dt
            c.life -= dt / CRUMB_SECONDS
            if (c.life <= 0f) iterator.remove()
        }
    }

    fun draw(scope: DrawScope, color: Color) {
        for (c in items) scope.drawCircle(color.copy(alpha = c.life.coerceIn(0f, 1f)), c.radius, Offset(c.x, c.y))
    }

    private companion object {
        const val CRUMBS = 18
        const val CRUMB_SECONDS = 0.9f
    }
}
