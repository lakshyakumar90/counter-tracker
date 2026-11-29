package com.pace.app.tracking.steps

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.IconButton
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pace.app.PaceAppIcons
import com.pace.app.R
import com.pace.app.data.local.dao.DailyStepsDao
import com.pace.app.ui.components.PacePrimaryButton
import com.pace.app.ui.components.PaceSecondaryButton
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaceDailyStepsCard(dao: DailyStepsDao, imperial: Boolean) {
    val context = LocalContext.current
    val available = remember(context) { PaceSteps.sensor(context) != null }
    val widgetManager = remember(context) { AppWidgetManager.getInstance(context) }
    val today by produceState(LocalDate.now()) {
        while (true) {
            value = LocalDate.now()
            delay(30_000)
        }
    }
    val data by remember(dao, today) { dao.observeRange(today.toString(), today.toString()) }.collectAsState(initial = emptyList())
    val count = data.firstOrNull()?.count ?: 0L
    var dailyGoal by remember { mutableLongStateOf(PaceSteps.dailyGoal(context)) }
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var enabled by remember { mutableStateOf(PaceSteps.enabled(context) && PaceSteps.hasPermission(context)) }
    var warning by remember { mutableStateOf<Int?>(null) }
    val activityPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) warning = R.string.pace_steps_permission
        else {
            enabled = PaceSteps.start(context, userEnabled = true)
            warning = if (enabled) null else R.string.pace_steps_tracking_error
        }
    }
    val progress = (count.toFloat() / dailyGoal.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val percent = (progress * 100).toInt()

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            Icon(PaceAppIcons.Insights, null, modifier = Modifier.size(20.dp))
                        }
                    }
                    Column {
                        Text(stringResource(R.string.pace_steps_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (enabled) "Live sensor active" else "Tap to track daily steps",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TextButton(onClick = { showGoalDialog = true }) {
                    Text("Goal: ${NumberFormat.getIntegerInstance().format(dailyGoal)}")
                }
            }
            if (available) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        NumberFormat.getIntegerInstance().format(count),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "$percent% of goal",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StepMetricTile(stringResource(R.string.pace_steps_distance), estimatedDistance(count, imperial), Modifier.weight(1f))
                    StepMetricTile(stringResource(R.string.pace_steps_calories), stringResource(R.string.pace_steps_kcal, estimatedCalories(count)), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (enabled) {
                        PaceSecondaryButton(
                            stringResource(R.string.pace_steps_disable),
                            onClick = {
                                PaceSteps.stop(context)
                                enabled = false
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        PacePrimaryButton(
                            stringResource(R.string.pace_steps_enable),
                            onClick = {
                                if (Build.VERSION.SDK_INT >= 29 && !PaceSteps.hasPermission(context)) {
                                    activityPermission.launch(Manifest.permission.ACTIVITY_RECOGNITION)
                                } else {
                                    enabled = PaceSteps.start(context, userEnabled = true)
                                    warning = if (enabled) null else R.string.pace_steps_tracking_error
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedButton(onClick = { showHistory = true }) {
                        Text(stringResource(R.string.pace_steps_history))
                    }
                }
                if (enabled && PaceSteps.batteryOptimisationActive(context)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(stringResource(R.string.pace_steps_battery_title), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.pace_steps_battery_body), style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = {
                                runCatching { context.startActivity(PaceSteps.batterySettingsIntent()) }
                            }) { Text(stringResource(R.string.pace_steps_battery_action)) }
                        }
                    }
                }
                if (widgetManager.isRequestPinAppWidgetSupported) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(stringResource(R.string.pace_steps_add_widget), style = MaterialTheme.typography.titleSmall)
                                Text(
                                    stringResource(R.string.pace_steps_widget_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    widgetManager.requestPinAppWidget(ComponentName(context, PaceStepWidget::class.java), null, null)
                                },
                            ) {
                                Icon(PaceAppIcons.Add, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(4.dp))
                                Text(stringResource(R.string.pace_plan_use_starter))
                            }
                        }
                    }
                }
                warning?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            } else {
                Text(stringResource(R.string.pace_steps_unsupported), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (showGoalDialog) {
        AlertDialog(
            onDismissRequest = { showGoalDialog = false },
            title = { Text("Daily Step Goal") },
            text = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5_000L, 8_000L, 10_000L, 12_000L, 15_000L).forEach { target ->
                        FilterChip(
                            selected = dailyGoal == target,
                            onClick = {
                                dailyGoal = target
                                PaceSteps.setDailyGoal(context, target)
                                showGoalDialog = false
                            },
                            label = { Text(NumberFormat.getIntegerInstance().format(target)) },
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showGoalDialog = false }) { Text(stringResource(R.string.insights_done)) } },
        )
    }
    if (showHistory) StepHistory(dao, today, imperial) { showHistory = false }
}

@Composable
private fun StepMetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun StepMetrics(count: Long, imperial: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            R.string.pace_steps_title to NumberFormat.getIntegerInstance().format(count),
            R.string.pace_steps_distance to estimatedDistance(count, imperial),
            R.string.pace_steps_calories to stringResource(R.string.pace_steps_kcal, estimatedCalories(count)),
        ).forEach { (label, value) ->
            Column(Modifier.weight(1f)) {
                Text(value, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(label), style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun StepHistory(dao: DailyStepsDao, today: LocalDate, imperial: Boolean, close: () -> Unit) {
    var offset by rememberSaveable { mutableStateOf(0L) }
    var selected by rememberSaveable { mutableStateOf(today.toString()) }
    val month = YearMonth.from(today).plusMonths(offset)
    val rows by remember(dao, month) {
        dao.observeRange(month.atDay(1).toString(), month.atEndOfMonth().toString())
    }.collectAsState(initial = emptyList())
    val counts = rows.associate { it.day to it.count }
    val first = month.atDay(1)
    val blanks = first.dayOfWeek.value - 1
    val max = counts.values.maxOrNull()?.takeIf { it > 0 } ?: 1L
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = close) {
                        Icon(PaceAppIcons.Back, contentDescription = stringResource(R.string.pace_action_back))
                    }
                    Text(stringResource(R.string.pace_steps_history), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { offset--; selected = month.minusMonths(1).atDay(1).toString() }) {
                        Icon(PaceAppIcons.Back, stringResource(R.string.pace_plan_previous_month))
                    }
                    Text(month.format(DateTimeFormatter.ofPattern("LLLL yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(enabled = offset < 0, onClick = { offset++; selected = month.plusMonths(1).atDay(1).toString() }) {
                        Icon(PaceAppIcons.Chevron, stringResource(R.string.pace_plan_next_month))
                    }
                }
                (0 until blanks + month.lengthOfMonth()).chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        week.forEach { index ->
                            val date = (index - blanks + 1).takeIf { it > 0 }?.let(month::atDay)
                            val key = date?.toString()
                            val count = counts[key] ?: 0L
                            if (date == null) Spacer(Modifier.weight(1f))
                            else Surface(
                                enabled = date <= today,
                                onClick = { selected = date.toString() },
                                modifier = Modifier.weight(1f).semantics {
                                    contentDescription = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)) +
                                        ": " + NumberFormat.getIntegerInstance().format(count)
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected == key) MaterialTheme.colorScheme.primaryContainer
                                else if (count == 0L) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.primary.copy(alpha = .18f + .45f * count.toFloat() / max),
                            ) {
                                Box(Modifier.height(42.dp), contentAlignment = Alignment.Center) {
                                    Text(date.dayOfMonth.toString(), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(LocalDate.parse(selected).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        StepMetrics(counts[selected] ?: 0L, imperial)
                    }
                }
            }
        }
    }
}

internal fun estimatedDistance(steps: Long, imperial: Boolean): String {
    val meters = steps.coerceAtLeast(0) * .75
    val unit = if (imperial) "mi" else "km"
    return String.format(Locale.getDefault(), "%.2f %s", meters / if (imperial) 1609.344 else 1000.0, unit)
}

internal fun estimatedCalories(steps: Long): Long = (steps.coerceAtLeast(0) * .04).roundToLong()
