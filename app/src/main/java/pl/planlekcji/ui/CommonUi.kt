package pl.planlekcji.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.planlekcji.R
import pl.planlekcji.domain.AttendanceKind
import pl.planlekcji.ui.theme.subjectColor

/** Nagłówek zakładki: czas pobrania z Librusa, tytuł i zębatka (Terminarz, Oceny, Frekwencja). */
@Composable
internal fun TabHeader(title: String, updatedAtMillis: Long?, onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            SyncLine(
                updatedAtMillis?.let { stringResource(R.string.synced_at, clock(it)) } ?: stringResource(R.string.never_synced),
            )
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        }
        SettingsIconButton(onOpenSettings)
    }
}

/** Mała linia „Zsynchronizowano: 21:57” z ikoną, żeby godzina nie wyglądała na część daty. */
@Composable
internal fun SyncLine(text: String, error: Boolean = false, modifier: Modifier = Modifier) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
        Icon(
            if (error) Icons.Filled.Warning else Icons.Filled.Refresh,
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** Szczęśliwy numerek: zielona ramka, delikatne tło i zielony tekst, np. „Numerek 12”. */
@Composable
internal fun LuckyBadge(lucky: String, compact: Boolean = false) {
    val green = kindColor(AttendanceKind.PRESENT)
    val description = stringResource(R.string.lucky_number_description, lucky)
    Surface(
        color = green.copy(alpha = 0.14f),
        contentColor = green,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, green.copy(alpha = 0.7f)),
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            stringResource(if (compact) R.string.lucky_number_short else R.string.lucky_number_chip, lucky),
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = if (compact) 8.dp else 12.dp, vertical = if (compact) 4.dp else 6.dp),
        )
    }
}

/** Pociągnięcie w dół odświeża dane. Kółko wysuwa się spod paska stanu, a nie zza niego na nagłówek. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RefreshBox(
    running: Boolean,
    onRefresh: () -> Unit,
    contentPadding: PaddingValues,
    content: @Composable BoxScope.() -> Unit,
) {
    val pullState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = running,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        state = pullState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullState,
                isRefreshing = running,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = contentPadding.calculateTopPadding()),
            )
        },
        content = content,
    )
}

/** Przełącznik widoku planu: dzień albo tydzień. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlanModeSwitch(mode: ViewMode, onMode: (ViewMode) -> Unit, modifier: Modifier = Modifier) {
    val options = listOf(ViewMode.DAY to R.string.mode_day, ViewMode.WEEK to R.string.mode_week)
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = mode == value,
                onClick = { onMode(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                icon = {},
            ) { Text(stringResource(label), maxLines = 1, softWrap = false) }
        }
    }
}

/** Lista przedmiotów w jednej karcie, wiersze oddzielone cienką linią (Oceny i Frekwencja). */
@Composable
internal fun <T> SubjectListCard(items: List<T>, name: (T) -> String, row: @Composable (T) -> Unit) {
    AppCard {
        Column {
            items.forEachIndexed { index, item ->
                key(name(item)) {
                    if (index > 0) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(start = 32.dp, end = 16.dp),
                        )
                    }
                    row(item)
                }
            }
        }
    }
}

/**
 * Wiersz przedmiotu: pasek w jego kolorze (jak w planie dnia), nazwa, wartość po prawej
 * i krótkie [summary]; dotknięcie rozwija [details].
 */
@Composable
internal fun SubjectListRow(
    subject: String,
    value: String,
    valueColor: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    summary: @Composable ColumnScope.() -> Unit,
    details: @Composable ColumnScope.() -> Unit,
) {
    val accent = subjectColor(subject).accent
    val arrow by animateFloatAsState(if (expanded) 180f else 0f, label = "arrow")
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            // Bez systemowego kółka po dotknięciu: na rozwijanym wierszu rozlewa się na cały ekran.
            // Reakcję na dotknięcie pokazuje obracająca się strzałka.
            .clickable(interactionSource = null, indication = null, onClick = onToggle)
            .drawBehind {
                val inset = 14.dp.toPx()
                val width = 4.dp.toPx()
                drawRoundRect(
                    color = accent,
                    topLeft = Offset(16.dp.toPx(), inset),
                    size = Size(width, (size.height - 2 * inset).coerceAtLeast(0f)),
                    cornerRadius = CornerRadius(width / 2),
                )
            }
            .padding(start = 32.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                subject,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                modifier = Modifier.padding(start = 12.dp),
            )
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp).size(20.dp).rotate(arrow),
            )
        }
        summary()
        AnimatedVisibility(visible = expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp), content = details)
        }
    }
}
