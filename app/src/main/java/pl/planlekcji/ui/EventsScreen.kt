package pl.planlekcji.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import pl.planlekcji.R
import pl.planlekcji.domain.SchoolEvent
import pl.planlekcji.domain.TimeFormat
import java.time.LocalDate

/** Zakładka „Terminarz”: sprawdziany, kartkówki i inne wpisy klasy, dzień po dniu. */
@Composable
fun EventsRoute(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    viewModel: EventsViewModel = viewModel(factory = EventsViewModel.Factory),
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshIfStale() }
    EventsScreen(ui, contentPadding, onOpenSettings, onRefresh = viewModel::refresh)
}

@Composable
fun EventsScreen(
    ui: EventsUiState,
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
) {
    val direction = LocalLayoutDirection.current
    RefreshBox(ui.status.running, onRefresh, contentPadding) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().snowScroll(),
            contentPadding = PaddingValues(
                start = contentPadding.calculateStartPadding(direction) + 16.dp,
                end = contentPadding.calculateEndPadding(direction) + 16.dp,
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { TabHeader(stringResource(R.string.tab_events), ui.status.eventsAtMillis, onOpenSettings) }
            when {
                ui.events == null -> Unit
                ui.events.isEmpty() -> item { EmptyState(stringResource(R.string.events_empty)) }
                else -> ui.events.groupBy { it.date }.forEach { (date, events) ->
                    item(key = "e-$date") { EventDayCard(date, events) }
                }
            }
        }
    }
}

@Composable
private fun EventDayCard(date: LocalDate, events: List<SchoolEvent>) {
    val today = LocalDate.now()
    val title = when (date) {
        today -> stringResource(R.string.today)
        today.plusDays(1) -> stringResource(R.string.tomorrow).replaceFirstChar { it.uppercase() }
        else -> TimeFormat.dayName(date.dayOfWeek)
    }
    AppCard {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("$title, ${TimeFormat.dayAndMonth(date)}", style = MaterialTheme.typography.titleSmall)
            events.forEach { EventRow(it) }
        }
    }
}

@Composable
private fun EventRow(event: SchoolEvent) {
    val accent = if (event.isTest) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(verticalAlignment = Alignment.Top) {
        Surface(color = accent.copy(alpha = 0.14f), contentColor = accent, shape = RoundedCornerShape(8.dp)) {
            Text(
                event.categoryLabel,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).widthIn(max = 120.dp),
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                listOfNotNull(event.subject, event.lessonNo?.let { stringResource(R.string.lesson_no, it) }).joinToString(" · ")
                    .ifBlank { event.categoryLabel },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            if (event.content.isNotBlank()) {
                Text(event.content, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
