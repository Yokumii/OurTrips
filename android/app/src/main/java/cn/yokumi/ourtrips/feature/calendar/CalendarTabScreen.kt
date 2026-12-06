package cn.yokumi.ourtrips.feature.calendar

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import cn.yokumi.ourtrips.R
import cn.yokumi.ourtrips.core.designsystem.EditorialPullToRefreshBox
import cn.yokumi.ourtrips.core.designsystem.EditorialSegmentedControl
import cn.yokumi.ourtrips.core.designsystem.LocalFloatingChromeInsets
import cn.yokumi.ourtrips.core.designsystem.OurTripsTheme
import cn.yokumi.ourtrips.core.designsystem.OurTripsThemeDefaults
import cn.yokumi.ourtrips.core.model.BillDTO
import cn.yokumi.ourtrips.core.model.BillKind
import cn.yokumi.ourtrips.core.model.CostInfo
import cn.yokumi.ourtrips.core.model.CostKind
import cn.yokumi.ourtrips.core.model.CostVerdict
import cn.yokumi.ourtrips.core.model.MediaDTO
import cn.yokumi.ourtrips.core.model.MomentDTO
import cn.yokumi.ourtrips.core.model.MomentKind
import cn.yokumi.ourtrips.core.model.SpaceType
import cn.yokumi.ourtrips.core.state.ActiveSpaceState
import cn.yokumi.ourtrips.core.state.SnapshotIndexes
import cn.yokumi.ourtrips.core.text.DateText
import cn.yokumi.ourtrips.feature.root.PreviewSamples
import cn.yokumi.ourtrips.feature.root.SpaceTabShell
import java.util.Locale
import kotlinx.coroutines.launch

private const val AGENDA_DAYS_FIRST_ITEM_INDEX = 4

/** 从其他 Tab 跳转至日历指定日期的一次性请求；通过递增 [revision] 区分重复点击同一天。 */
internal data class CalendarFocusRequest(val revision: Int, val dateKey: String)

/**
 * 日历 Tab：支持「月历 / 时间流」双视图、圆角照片月历（含法定节假日休/班徽标）、
 * 快速年月选择抽屉、单日记录与账单详情、前后有记录日期跳转、旅程详情直达与下拉刷新。
 * 记一笔与记录编辑/删除随编辑器功能迁移。
 */
@Composable
internal fun CalendarTabScreen(
    space: ActiveSpaceState,
    indexes: SnapshotIndexes?,
    onOpenTrip: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequest: CalendarFocusRequest? = null,
    todayKey: String = DateText.todayKey(),
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit = { _, _ -> },
    currentUserId: String = "",
    onDeleteBill: ((String) -> Unit)? = null,
    onEditMoment: ((MomentDTO) -> Unit)? = null,
    onDeleteMoment: ((String) -> Unit)? = null,
) {
    val snapshot = space.snapshot
    if (snapshot == null || indexes == null) {
        SpaceTabShell(
            space = space,
            icon = Icons.Outlined.CalendarMonth,
            title = stringResource(R.string.tab_calendar),
            summary = null,
            onRetry = onRefresh,
            modifier = modifier,
        )
        return
    }

    val calendarData = remember(snapshot) { CalendarModel.index(snapshot) }
    val todayCursor = remember(todayKey) { YearMonthCursor.fromDateKey(todayKey) ?: YearMonthCursor(2026, 1) }
    val initialCursor = remember(calendarData, todayKey) { CalendarModel.initialCursor(calendarData, todayKey) }

    var cursorYear by rememberSaveable { mutableIntStateOf(initialCursor.year) }
    var cursorMonth by rememberSaveable { mutableIntStateOf(initialCursor.month) }
    var selectedDateKey by rememberSaveable { mutableStateOf<String?>(null) }
    var displayMode by rememberSaveable { mutableStateOf(CalendarDisplayMode.GRID) }
    var showMonthPicker by remember { mutableStateOf(false) }
    var lastConsumedFocusRevision by rememberSaveable { mutableIntStateOf(0) }

    val cursor = YearMonthCursor(cursorYear, cursorMonth)
    val slots = remember(cursor, calendarData) { CalendarModel.buildMonthSlots(cursor, calendarData) }
    val activeDays = remember(slots) { CalendarModel.activeDaysInMonth(slots) }
    val selectedDayDetail = remember(selectedDateKey, calendarData, snapshot.trips) {
        selectedDateKey?.let { CalendarModel.dayDetail(it, calendarData, snapshot.trips) }
    }
    val isOrganization = snapshot.space.type == SpaceType.ORGANIZATION
    val showTodayAction = cursor != todayCursor || selectedDateKey != todayKey

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    fun stepMonth(delta: Int) {
        val moved = cursor.stepMonths(delta)
        cursorYear = moved.year
        cursorMonth = moved.month
        selectedDateKey = null
    }

    fun jumpToDate(dateKey: String) {
        val target = YearMonthCursor.fromDateKey(dateKey) ?: return
        cursorYear = target.year
        cursorMonth = target.month
        selectedDateKey = dateKey
    }

    LaunchedEffect(focusRequest) {
        val request = focusRequest ?: return@LaunchedEffect
        val (revision, dateKey) = request
        if (revision <= lastConsumedFocusRevision) return@LaunchedEffect
        lastConsumedFocusRevision = revision
        displayMode = CalendarDisplayMode.GRID
        jumpToDate(dateKey)
        listState.scrollToItem(0)
    }

    val shellBottom = LocalFloatingChromeInsets.current.calculateBottomPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    EditorialPullToRefreshBox(
        isRefreshing = space.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = 28.dp + shellBottom + navBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "mode-toggle") {
                CalendarDisplayModeToggle(
                    mode = displayMode,
                    onModeChange = { displayMode = it },
                )
            }

            item(key = "month-header") {
                CalendarMonthHeader(
                    cursor = cursor,
                    showTodayAction = showTodayAction,
                    onPrevMonth = { stepMonth(-1) },
                    onNextMonth = { stepMonth(1) },
                    onOpenMonthPicker = { showMonthPicker = true },
                    onJumpToToday = { jumpToDate(todayKey) },
                )
            }

            when (displayMode) {
                CalendarDisplayMode.GRID -> {
                    item(key = "month-grid") {
                        CalendarMonthGrid(
                            slots = slots,
                            selectedDateKey = selectedDateKey,
                            todayKey = todayKey,
                            onSelectDate = { dateKey ->
                                selectedDateKey = if (selectedDateKey == dateKey) null else dateKey
                            },
                        )
                    }

                    val isAdmin = snapshot.space.isAdmin
                    if (selectedDayDetail != null) {
                        selectedDayItems(
                            detail = selectedDayDetail,
                            indexes = indexes,
                            isOrganization = isOrganization,
                            isAdmin = isAdmin,
                            currentUserId = currentUserId,
                            onJumpToDate = ::jumpToDate,
                            onOpenTrip = onOpenTrip,
                            onOpenLightbox = onOpenLightbox,
                            onDeleteBill = onDeleteBill,
                            onEditMoment = onEditMoment,
                            onDeleteMoment = onDeleteMoment,
                        )
                    } else {
                        monthAgendaItems(
                            cursor = cursor,
                            activeDays = activeDays,
                            indexes = indexes,
                            isOrganization = isOrganization,
                            isAdmin = isAdmin,
                            currentUserId = currentUserId,
                            showQuickIndex = false,
                            onJumpToAgendaDay = {},
                            onOpenTrip = onOpenTrip,
                            onOpenLightbox = onOpenLightbox,
                            onDeleteBill = onDeleteBill,
                            onEditMoment = onEditMoment,
                            onDeleteMoment = onDeleteMoment,
                        )
                    }
                }

                CalendarDisplayMode.AGENDA -> {
                    val isAdmin = snapshot.space.isAdmin
                    monthAgendaItems(
                        cursor = cursor,
                        activeDays = activeDays,
                        indexes = indexes,
                        isOrganization = isOrganization,
                        isAdmin = isAdmin,
                        currentUserId = currentUserId,
                        showQuickIndex = activeDays.size > 1,
                        onJumpToAgendaDay = { dateKey ->
                            val targetIndex = activeDays.indexOfFirst { it.dateKey == dateKey }
                            if (targetIndex >= 0) {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(AGENDA_DAYS_FIRST_ITEM_INDEX + targetIndex)
                                }
                            }
                        },
                        onOpenTrip = onOpenTrip,
                        onOpenLightbox = onOpenLightbox,
                        onDeleteBill = onDeleteBill,
                        onEditMoment = onEditMoment,
                        onDeleteMoment = onDeleteMoment,
                    )
                }
            }
        }
    }

    if (showMonthPicker) {
        val pickerYears = remember(cursorYear, todayCursor.year, indexes.availableYears, calendarData) {
            CalendarModel.pickerYears(
                cursorYear = cursorYear,
                todayYear = todayCursor.year,
                availableYears = indexes.availableYears,
                data = calendarData,
            )
        }
        CalendarMonthPickerSheet(
            years = pickerYears,
            selectedCursor = cursor,
            activeMonthKeys = calendarData.activeMonthKeys,
            onSelectMonth = { selected ->
                cursorYear = selected.year
                cursorMonth = selected.month
                selectedDateKey = null
                showMonthPicker = false
            },
            onDismiss = { showMonthPicker = false },
        )
    }
}

@Composable
private fun CalendarDisplayModeToggle(mode: CalendarDisplayMode, onModeChange: (CalendarDisplayMode) -> Unit) {
    val options = listOf(
        CalendarDisplayMode.GRID to stringResource(R.string.calendar_mode_grid),
        CalendarDisplayMode.AGENDA to stringResource(R.string.calendar_mode_agenda),
    )
    EditorialSegmentedControl(
        options = options,
        selected = mode,
        onSelect = onModeChange,
    )
}

@Composable
private fun CalendarMonthHeader(
    cursor: YearMonthCursor,
    showTodayAction: Boolean,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onOpenMonthPicker: () -> Unit,
    onJumpToToday: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        RoundChromeIconButton(
            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = stringResource(R.string.calendar_prev_month),
            onClick = onPrevMonth,
        )

        val pickMonthDesc = stringResource(R.string.calendar_pick_month)
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .testTag("calendar.monthPickerButton")
                .semantics { contentDescription = pickMonthDesc }
                .clickable(role = Role.Button, onClick = onOpenMonthPicker),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 12.dp),
            ) {
                Text(
                    text = DateText.formatMonthYear(cursor.year, cursor.month),
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        RoundChromeIconButton(
            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(R.string.calendar_next_month),
            onClick = onNextMonth,
        )

        Spacer(Modifier.weight(1f))

        if (showTodayAction) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .height(36.dp)
                    .clip(CircleShape)
                    .testTag("calendar.todayButton")
                    .clickable(role = Role.Button, onClick = onJumpToToday),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.calendar_today),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoundChromeIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    sizeDp: Int = 36,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun LazyListScope.selectedDayItems(
    detail: CalendarDayDetail,
    indexes: SnapshotIndexes,
    isOrganization: Boolean,
    isAdmin: Boolean,
    currentUserId: String,
    onJumpToDate: (String) -> Unit,
    onOpenTrip: (String) -> Unit,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onDeleteBill: ((String) -> Unit)?,
    onEditMoment: ((MomentDTO) -> Unit)?,
    onDeleteMoment: ((String) -> Unit)?,
) {
    item(key = "selected-day-header-${detail.dateKey}") {
        SelectedDayHeader(
            detail = detail,
            onJumpToDate = onJumpToDate,
            onOpenTrip = onOpenTrip,
        )
    }

    if (detail.moments.isEmpty() && detail.bills.isEmpty()) {
        item(key = "selected-day-empty-${detail.dateKey}") {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.calendar_day_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                )
            }
        }
    } else {
        for (moment in detail.moments) {
            item(key = "selected-moment-${moment.id}") {
                EditorialMomentCard(
                    moment = moment,
                    place = moment.placeId?.let { indexes.placesById[it] },
                    trip = moment.tripId?.let { indexes.tripsById[it] },
                    isOrganization = isOrganization,
                    onOpenTrip = onOpenTrip,
                    onOpenLightbox = onOpenLightbox,
                    canModify = isAdmin || (currentUserId.isNotEmpty() && moment.authorId == currentUserId),
                    onEdit = onEditMoment?.let { edit -> { edit(moment) } },
                    onDelete = onDeleteMoment?.let { delete -> { delete(moment.id) } },
                )
            }
        }
        for (bill in detail.bills) {
            item(key = "selected-bill-${bill.id}") {
                EditorialBillCard(
                    bill = bill,
                    isOrganization = isOrganization,
                    canDelete = isAdmin || (currentUserId.isNotEmpty() && bill.authorId == currentUserId),
                    onDelete = onDeleteBill?.let { delete -> { delete(bill.id) } },
                )
            }
        }
    }
}

@Composable
private fun SelectedDayHeader(
    detail: CalendarDayDetail,
    onJumpToDate: (String) -> Unit,
    onOpenTrip: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(
                        R.string.calendar_day_header,
                        DateText.formatDate(detail.dateKey, includeYear = true),
                        DateText.weekday(detail.dateKey),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                detail.chinaDay?.let { chinaDay ->
                    val badgeColor = chinaHolidayColor(chinaDay)
                    Text(
                        text = chinaHolidayDescription(chinaDay),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = badgeColor,
                        maxLines = 1,
                        modifier = Modifier
                            .background(badgeColor.copy(alpha = 0.14f), CircleShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }

            if (detail.prevActiveDateKey != null || detail.nextActiveDateKey != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    detail.prevActiveDateKey?.let { prev ->
                        RoundChromeIconButton(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.calendar_prev_active_day),
                            onClick = { onJumpToDate(prev) },
                            sizeDp = 30,
                        )
                    }
                    detail.nextActiveDateKey?.let { next ->
                        RoundChromeIconButton(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.calendar_next_active_day),
                            onClick = { onJumpToDate(next) },
                            sizeDp = 30,
                        )
                    }
                }
            }
        }

        val trip = detail.trip
        if (trip != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { onOpenTrip(trip.id) }
                    .padding(vertical = 2.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Route,
                    contentDescription = null,
                    tint = OurTripsThemeDefaults.colors.accent,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = stringResource(R.string.calendar_day_trip, trip.title),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = OurTripsThemeDefaults.colors.accent,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (detail.moments.isNotEmpty() || detail.bills.isNotEmpty()) {
            val momentsText = detail.moments
                .takeIf { it.isNotEmpty() }
                ?.let { stringResource(R.string.calendar_day_moments_count, it.size) }
            val billsText = detail.bills
                .takeIf { it.isNotEmpty() }
                ?.let { stringResource(R.string.calendar_day_bills_count, it.size) }
            val summary = when {
                momentsText != null && billsText != null -> {
                    stringResource(R.string.calendar_day_summary_join, momentsText, billsText)
                }

                else -> momentsText ?: billsText.orEmpty()
            }
            Text(
                text = summary,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

private fun LazyListScope.monthAgendaItems(
    cursor: YearMonthCursor,
    activeDays: List<CalendarGridSlot.Day>,
    indexes: SnapshotIndexes,
    isOrganization: Boolean,
    isAdmin: Boolean,
    currentUserId: String,
    showQuickIndex: Boolean,
    onJumpToAgendaDay: (String) -> Unit,
    onOpenTrip: (String) -> Unit,
    onOpenLightbox: (List<MediaDTO>, Int) -> Unit,
    onDeleteBill: ((String) -> Unit)?,
    onEditMoment: ((MomentDTO) -> Unit)?,
    onDeleteMoment: ((String) -> Unit)?,
) {
    item(key = "agenda-header-${cursor.monthKey}") {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(
                    R.string.calendar_month_agenda_title,
                    DateText.formatMonthLabel(cursor.month),
                ),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.calendar_month_active_days, activeDays.size),
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }

    if (showQuickIndex) {
        item(key = "agenda-quick-index-${cursor.monthKey}") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                for (day in activeDays.asReversed()) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .height(28.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { onJumpToAgendaDay(day.dateKey) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp),
                        ) {
                            Text(
                                text = String.format(Locale.ROOT, "%02d", day.dayOfMonth),
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }

    if (activeDays.isEmpty()) {
        item(key = "agenda-empty-${cursor.monthKey}") {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 28.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.EventNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = stringResource(
                            R.string.calendar_month_empty,
                            DateText.formatMonthYear(cursor.year, cursor.month),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    } else {
        for (day in activeDays) {
            item(key = "agenda-day-${day.dateKey}") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 4.dp),
                    ) {
                        Text(
                            text = stringResource(
                                R.string.calendar_day_header,
                                DateText.formatDate(day.dateKey),
                                DateText.weekday(day.dateKey),
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        day.chinaDay?.let { chinaDay ->
                            Text(
                                text = chinaHolidayName(chinaDay),
                                style = MaterialTheme.typography.labelSmall,
                                color = chinaHolidayColor(chinaDay),
                                maxLines = 1,
                            )
                        }
                    }

                    for (moment in day.moments) {
                        EditorialMomentCard(
                            moment = moment,
                            place = moment.placeId?.let { indexes.placesById[it] },
                            trip = moment.tripId?.let { indexes.tripsById[it] },
                            isOrganization = isOrganization,
                            onOpenTrip = onOpenTrip,
                            onOpenLightbox = onOpenLightbox,
                            canModify = isAdmin || (currentUserId.isNotEmpty() && moment.authorId == currentUserId),
                            onEdit = onEditMoment?.let { edit -> { edit(moment) } },
                            onDelete = onDeleteMoment?.let { delete -> { delete(moment.id) } },
                        )
                    }

                    for (bill in day.bills) {
                        EditorialBillCard(
                            bill = bill,
                            isOrganization = isOrganization,
                            canDelete = isAdmin || (currentUserId.isNotEmpty() && bill.authorId == currentUserId),
                            onDelete = onDeleteBill?.let { delete -> { delete(bill.id) } },
                        )
                    }
                }
            }
        }
    }
}

private fun calendarPreviewSnapshot() = PreviewSamples.snapshot(placeCount = 2, tripCount = 1, momentCount = 0).copy(
    moments = listOf(
        MomentDTO(
            id = "mom_preview_1",
            spaceId = "spc_demo",
            tripId = "trp_0",
            placeId = "plc_0",
            authorId = "usr_demo",
            authorName = "示例用户",
            authorAvatarColor = "#3b82f6",
            kind = MomentKind.MOMENT,
            occurredAt = "2026-05-01T12:30:00.000Z",
            dateKey = "2026-05-01",
            text = "五一假期的第一顿早茶，虾饺和凤爪都很在线。",
            cost = CostInfo(
                kind = CostKind.FOOD,
                items = listOf("虾饺", "凤爪"),
                verdict = CostVerdict.GOOD,
                amount = 168.0,
                currency = "CNY",
                people = 2,
            ),
            media = emptyList(),
            createdAt = "2026-05-01T12:30:00.000Z",
            updatedAt = "2026-05-01T12:30:00.000Z",
        ),
    ),
    bills = listOf(
        BillDTO(
            id = "bill_preview_1",
            spaceId = "spc_demo",
            tripId = "trp_0",
            authorId = "usr_demo",
            authorName = "示例用户",
            authorAvatarColor = "#3b82f6",
            occurredAt = "2026-05-01T18:20:00.000Z",
            dateKey = "2026-05-01",
            kind = BillKind.EXPENSE,
            amount = 320.0,
            currency = "CNY",
            category = "住宿",
            note = "老城区民宿一晚",
        ),
    ),
)

@Preview(showBackground = true)
@Composable
private fun CalendarTabScreenLightPreview() {
    OurTripsTheme {
        val snapshot = calendarPreviewSnapshot()
        CalendarTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onOpenTrip = {},
            onRefresh = {},
            todayKey = "2026-05-03",
        )
    }
}

@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CalendarTabScreenDarkPreview() {
    OurTripsTheme {
        val snapshot = calendarPreviewSnapshot()
        CalendarTabScreen(
            space = ActiveSpaceState(slug = snapshot.space.slug, snapshot = snapshot),
            indexes = SnapshotIndexes(snapshot),
            onOpenTrip = {},
            onRefresh = {},
            todayKey = "2026-05-03",
        )
    }
}
