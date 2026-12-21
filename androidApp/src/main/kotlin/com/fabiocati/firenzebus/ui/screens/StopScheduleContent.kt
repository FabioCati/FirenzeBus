package com.fabiocati.firenzebus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fabiocati.firenzebus.shared.domain.model.DayPeriod
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.ScheduleHourGroup
import com.fabiocati.firenzebus.shared.domain.model.ScheduleSlot
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.presentation.ScheduleUiState
import com.fabiocati.firenzebus.ui.components.connectedListShape
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import com.fabiocati.firenzebus.ui.theme.parseHexColor
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

@Composable
fun StopScheduleContent(
    state: ScheduleUiState,
    hazeState: HazeState?,
    bottomContentPadding: PaddingValues,
    onSelectServiceDay: (ServiceDay) -> Unit,
    onSelectLineFilter: (String?) -> Unit,
    onOpenTrip: (lineId: String, stopId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val schedule = state.daySchedule ?: return
    val stop = state.stop ?: return
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Build flat period-grouped list for smooth jump-to-current-hour scrolling
    val groupedByPeriod = schedule.hours.groupBy { it.period }
    val orderedPeriods = listOf(DayPeriod.MORNING, DayPeriod.AFTERNOON, DayPeriod.EVENING)
        .filter { groupedByPeriod[it].orEmpty().isNotEmpty() }

    // Precompute index of current hour in LazyColumn for jump-to-now
    fun findNowItemIndex(): Int {
        var idx = 0
        for (period in orderedPeriods) {
            idx++ // period header
            val hours = groupedByPeriod[period].orEmpty()
            for (h in hours) {
                if (h.isCurrentHour) return idx
                idx++
            }
        }
        return 0
    }

    LaunchedEffect(stop.id, state.selectedLineFilter, state.serviceDay, state.isLoadingSchedule) {
        val targetIdx = findNowItemIndex()
        if (targetIdx > 0) {
            listState.scrollToItem(targetIdx)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        // Day selector + Jump-to-now clock pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ServiceDay.entries.forEach { day ->
                    val active = day == state.serviceDay
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .clip(CircleShape)
                            .background(if (active) colors.cobaltContainer else Color.Transparent)
                            .clickable(role = Role.RadioButton) { onSelectServiceDay(day) }
                            .semantics { selected = active }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = day.label,
                            color = if (active) colors.onCobaltContainer else colors.inkSecondary,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                            ),
                        )
                    }
                }
            }

            // Jump to current hour pill (17:32)
            Row(
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clip(CircleShape)
                    .background(colors.petrolBg)
                    .clickable(role = Role.Button) {
                        coroutineScope.launch {
                            listState.animateScrollToItem(findNowItemIndex())
                        }
                    }
                    .semantics { contentDescription = "Vai all'ora corrente ${schedule.currentClockText}" }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = colors.petrolFg,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = schedule.currentClockText,
                    color = colors.petrolFg,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }

        // Scrollable line filter rail using Ultra Thin Haze chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(vertical = 4.dp),
        ) {
            item(key = "all") {
                val active = state.selectedLineFilter == null
                ScheduleLineChip(
                    label = "Tutte",
                    swatchColor = null,
                    active = active,
                    hazeState = hazeState,
                    onClick = { onSelectLineFilter(null) },
                )
            }
            items(state.availableLines, key = { it.id }) { line ->
                val active = state.selectedLineFilter == line.id
                ScheduleLineChip(
                    label = line.id,
                    swatchColor = parseHexColor(line.colorHex),
                    active = active,
                    hazeState = hazeState,
                    onClick = { onSelectLineFilter(line.id) },
                )
            }
        }

        // Summary line: X linee · Y corse | 05:30 – 23:55 (with subtle spinner while loading full timetable)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.isLoadingSchedule) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 1.6.dp,
                        color = colors.petrolFg,
                    )
                }
                val prefix = if (state.selectedLineFilter == null) {
                    "${stop.lineIds.size} linee"
                } else {
                    "Linea ${state.selectedLineFilter}"
                }
                val summaryText = if (state.isLoadingSchedule && schedule.totalTrips == 0) {
                    "Caricamento orario completo…"
                } else {
                    "$prefix · ${schedule.totalTrips} corse"
                }
                Text(
                    text = summaryText,
                    color = colors.inkSecondary,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                )
            }
            Text(
                text = "${schedule.firstTime} – ${schedule.lastTime}",
                color = colors.inkSecondary,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
        }

        // Hours list grouped by Mattina / Pomeriggio / Sera
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 4.dp,
                bottom = bottomContentPadding.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.5.dp),
            modifier = Modifier.weight(1f),
        ) {
            orderedPeriods.forEach { period ->
                val periodHours = groupedByPeriod[period].orEmpty()
                item(key = "period_${period.name}") {
                    Text(
                        text = period.label.uppercase(),
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(start = 6.dp, top = 10.dp, bottom = 4.dp),
                    )
                }
                periodHours.forEachIndexed { idx, hourGroup ->
                    item(key = "hour_${hourGroup.hour}") {
                        ScheduleHourRow(
                            group = hourGroup,
                            indexInPeriod = idx,
                            totalInPeriod = periodHours.size,
                            showLineBadges = state.selectedLineFilter == null,
                            onSlotClick = { slot -> onOpenTrip(slot.lineId, stop.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleLineChip(
    label: String,
    swatchColor: Color?,
    active: Boolean,
    hazeState: HazeState?,
    onClick: () -> Unit,
) {
    val colors = LocalFirenzeColors.current
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 36.dp)
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.ULTRA_THIN,
                shape = CircleShape,
                containerTintOverride = if (active) colors.hazeCobaltContainer else null,
                borderColorOverride = if (active) Color.Transparent else null,
            )
            .clickable(role = Role.Checkbox, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (swatchColor != null) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(swatchColor),
            )
        }
        Text(
            text = label,
            color = if (active) colors.onCobaltContainer else colors.inkSecondary,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleHourRow(
    group: ScheduleHourGroup,
    indexInPeriod: Int,
    totalInPeriod: Int,
    showLineBadges: Boolean,
    onSlotClick: (ScheduleSlot) -> Unit,
) {
    val colors = LocalFirenzeColors.current
    val shape = connectedListShape(indexInPeriod, totalInPeriod, outerRadius = 18.dp, innerRadius = 6.dp)
    val bg = if (group.isCurrentHour) colors.hazeCobaltContainer else colors.hazeCard
    val fg = if (group.isCurrentHour) colors.onCobaltContainer else colors.ink

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (group.isPastHour) 0.52f else 1f)
            .clip(shape)
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.width(42.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = group.hourText,
                color = fg,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp,
                    fontFeatureSettings = "tnum",
                ),
            )
            if (group.isCurrentHour) {
                Text(
                    text = "ORA",
                    color = fg.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                )
            }
        }

        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            group.slots.forEach { slot ->
                ScheduleSlotChip(
                    slot = slot,
                    showLineBadge = showLineBadges,
                    parentTextColor = fg,
                    onClick = { onSlotClick(slot) },
                )
            }
        }
    }
}

@Composable
private fun ScheduleSlotChip(
    slot: ScheduleSlot,
    showLineBadge: Boolean,
    parentTextColor: Color,
    onClick: () -> Unit,
) {
    val colors = LocalFirenzeColors.current
    val chipBg = if (slot.isNext) {
        colors.cobalt
    } else {
        Color(0xFF78808C).copy(alpha = 0.13f)
    }
    val chipFg = if (slot.isNext) {
        if (colors.isDark) Color(0xFF041E49) else Color.White
    } else {
        parentTextColor
    }
    val delayColor = when {
        slot.isNext -> chipFg.copy(alpha = 0.92f)
        slot.status == PunctualityStatus.HEAVY_DELAY -> colors.lateFg
        slot.status == PunctualityStatus.SLIGHT_DELAY -> colors.warnFg
        else -> colors.onTimeFg
    }

    Row(
        modifier = Modifier
            .alpha(if (slot.isPast) 0.65f else 1f)
            .clip(RoundedCornerShape(8.dp))
            .background(chipBg)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Linea ${slot.lineId} alle ${slot.timeText}" +
                    if (slot.isLiveWindow && slot.delayMinutes != 0) ", scarto ${slot.delayMinutes} minuti" else ""
            }
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (showLineBadge) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(parseHexColor(slot.colorHex))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    text = slot.lineId,
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                )
            }
            Text(
                text = ":${slot.minuteText}",
                color = chipFg,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (slot.isNext) FontWeight.Bold else FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
            )
        } else {
            Text(
                text = slot.timeText,
                color = chipFg,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (slot.isNext) FontWeight.Bold else FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
            )
        }

        if (slot.isLiveWindow && slot.delayMinutes != 0) {
            val tag = if (slot.delayMinutes > 0) "+${slot.delayMinutes}m" else "${slot.delayMinutes}m"
            Text(
                text = tag,
                color = delayColor,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                ),
            )
        }
    }
}
