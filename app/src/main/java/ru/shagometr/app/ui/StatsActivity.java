package ru.shagometr.app.ui;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.util.Pair;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import ru.shagometr.app.R;
import ru.shagometr.app.Settings;
import ru.shagometr.app.stats.PeriodType;
import ru.shagometr.app.stats.StatsRepository;
import ru.shagometr.app.stats.StatsSnapshot;
import ru.shagometr.app.util.Formatters;

public class StatsActivity extends AppCompatActivity {
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private StatsRepository repository;

    private MaterialToolbar toolbar;
    private ChipGroup chipGroup;
    private Chip chipHour;
    private Chip chipThreeHours;
    private Chip chipDay;
    private Chip chipWeek;
    private Chip chipMonth;
    private Chip chipYear;
    private Chip chipCustom;
    private TextView tvRange;
    private MaterialButton btnChangePeriod;
    private TextView tvTotal;
    private TextView tvAvgMinute;
    private TextView tvChartTitle;
    private TextView tvChartStyle;
    private MaterialSwitch swChartLine;
    private BarChartView chartView;
    private LineChartView lineChartView;
    private TextView tvChartEmpty;
    private TextView tvChartHint;
    private TextView tvChartZoomHint;
    private LinearLayout detailsContainer;

    private PeriodType currentType = PeriodType.DAY;
    private PeriodType lastNonCustomType = PeriodType.DAY;
    private LocalDate customFrom;
    private LocalDate customTo;
    private boolean suppressChipListener = false;
    private boolean loading = false;
    private boolean reloadPending = false;
    private boolean updatingUi = false;
    private StatsSnapshot lastSnapshot;
    private SwipeRightDetector swipeRightDetector;
    private static final int MAX_DAILY_BARS = 45;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_stats);
        repository = new StatsRepository(this);
        bindViews();
        updateChartStyleUi();
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        if (savedInstanceState != null) {
            String typeName = savedInstanceState.getString("currentType", PeriodType.DAY.name());
            try {
                currentType = PeriodType.valueOf(typeName);
            } catch (IllegalArgumentException ignored) {
                currentType = PeriodType.DAY;
            }
            try {
                lastNonCustomType = PeriodType.valueOf(savedInstanceState.getString("lastNonCustomType", PeriodType.DAY.name()));
            } catch (IllegalArgumentException ignored) {
                lastNonCustomType = PeriodType.DAY;
            }
            if (lastNonCustomType == PeriodType.CUSTOM) {
                lastNonCustomType = PeriodType.DAY;
            }
            if (savedInstanceState.containsKey("customFrom")) {
                customFrom = LocalDate.ofEpochDay(savedInstanceState.getLong("customFrom"));
                customTo = LocalDate.ofEpochDay(savedInstanceState.getLong("customTo"));
            }
        }
        selectChipSilently(currentType);
        btnChangePeriod.setVisibility(currentType == PeriodType.CUSTOM ? View.VISIBLE : View.GONE);
        setupListeners();
        swipeRightDetector = new SwipeRightDetector(
                ViewConfiguration.get(this).getScaledTouchSlop(),
                72f * getResources().getDisplayMetrics().density);
    }

    /**
     * Свайп слева направо возвращает на главный экран. Жесты, начавшиеся на самом
     * графике, остаются графику: там горизонтальное движение панорамирует данные.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        boolean goBack = false;
        if (swipeRightDetector != null) {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (isTouchOnVisibleChart(ev.getX(), ev.getY())) {
                        swipeRightDetector.cancel();
                    } else {
                        swipeRightDetector.onDown(ev.getX(), ev.getY());
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    swipeRightDetector.onMove(ev.getX(), ev.getY());
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    swipeRightDetector.cancel();
                    break;
                case MotionEvent.ACTION_UP:
                    goBack = swipeRightDetector.onUp(ev.getX(), ev.getY());
                    break;
                case MotionEvent.ACTION_CANCEL:
                    swipeRightDetector.cancel();
                    break;
                default:
                    break;
            }
        }
        boolean handled = super.dispatchTouchEvent(ev);
        if (goBack) {
            finish();
        }
        return handled;
    }

    private boolean isTouchOnVisibleChart(float x, float y) {
        if (lineChartView.getVisibility() == View.VISIBLE && isPointInside(lineChartView, x, y)) {
            return true;
        }
        return chartView.getVisibility() == View.VISIBLE && isPointInside(chartView, x, y);
    }

    private boolean isPointInside(View view, float x, float y) {
        int[] location = new int[2];
        view.getLocationInWindow(location);
        return x >= location[0] && x <= location[0] + view.getWidth()
                && y >= location[1] && y <= location[1] + view.getHeight();
    }

    private void bindViews() {
        toolbar = findViewById(R.id.toolbarStats);
        chipGroup = findViewById(R.id.chipGroup);
        chipHour = findViewById(R.id.chipHour);
        chipThreeHours = findViewById(R.id.chipThreeHours);
        chipDay = findViewById(R.id.chipDay);
        chipWeek = findViewById(R.id.chipWeek);
        chipMonth = findViewById(R.id.chipMonth);
        chipYear = findViewById(R.id.chipYear);
        chipCustom = findViewById(R.id.chipCustom);
        tvRange = findViewById(R.id.tvRange);
        btnChangePeriod = findViewById(R.id.btnChangePeriod);
        tvTotal = findViewById(R.id.tvTotal);
        tvAvgMinute = findViewById(R.id.tvAvgMinute);
        tvChartTitle = findViewById(R.id.tvChartTitle);
        tvChartStyle = findViewById(R.id.tvChartStyle);
        swChartLine = findViewById(R.id.swChartLine);
        chartView = findViewById(R.id.chartView);
        lineChartView = findViewById(R.id.lineChartView);
        tvChartEmpty = findViewById(R.id.tvChartEmpty);
        tvChartHint = findViewById(R.id.tvChartHint);
        tvChartZoomHint = findViewById(R.id.tvChartZoomHint);
        detailsContainer = findViewById(R.id.detailsContainer);
    }

    private void setupListeners() {
        btnChangePeriod.setOnClickListener(v -> openDateRangePicker(false));
        swChartLine.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (updatingUi) {
                return;
            }
            Settings.setLineChartMode(this, isChecked);
            updateChartStyleUi();
            if (lastSnapshot != null) {
                render(lastSnapshot);
            }
        });
        chipGroup.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (suppressChipListener || checkedIds == null || checkedIds.isEmpty()) {
                return;
            }
            PeriodType selected = typeForChipId(checkedIds.get(0));
            if (selected == null) {
                return;
            }
            if (selected == PeriodType.CUSTOM) {
                openDateRangePicker(true);
            } else {
                currentType = selected;
                lastNonCustomType = selected;
                btnChangePeriod.setVisibility(View.GONE);
                loadStats();
            }
        });
    }

    private PeriodType typeForChipId(int id) {
        if (id == R.id.chipHour) {
            return PeriodType.HOUR;
        }
        if (id == R.id.chipThreeHours) {
            return PeriodType.THREE_HOURS;
        }
        if (id == R.id.chipDay) {
            return PeriodType.DAY;
        }
        if (id == R.id.chipWeek) {
            return PeriodType.WEEK;
        }
        if (id == R.id.chipMonth) {
            return PeriodType.MONTH;
        }
        if (id == R.id.chipYear) {
            return PeriodType.YEAR;
        }
        if (id == R.id.chipCustom) {
            return PeriodType.CUSTOM;
        }
        return null;
    }

    private int chipIdFor(PeriodType type) {
        switch (type) {
            case HOUR:
                return R.id.chipHour;
            case THREE_HOURS:
                return R.id.chipThreeHours;
            case WEEK:
                return R.id.chipWeek;
            case MONTH:
                return R.id.chipMonth;
            case YEAR:
                return R.id.chipYear;
            case CUSTOM:
                return R.id.chipCustom;
            case DAY:
            default:
                return R.id.chipDay;
        }
    }

    private void selectChipSilently(PeriodType type) {
        suppressChipListener = true;
        chipGroup.check(chipIdFor(type));
        suppressChipListener = false;
    }

    private void openDateRangePicker(boolean openedFromChip) {
        LocalDate today = LocalDate.now();
        LocalDate from = customFrom;
        LocalDate to = customTo;
        if (from == null || to == null) {
            to = today;
            from = today.minusDays(6);
        }
        if (to.isAfter(today)) {
            to = today;
        }
        if (from.isAfter(to)) {
            from = to;
        }
        final LocalDate presetFrom = from;
        final LocalDate presetTo = to;
        MaterialDatePicker.Builder<Pair<Long, Long>> builder = MaterialDatePicker.Builder.dateRangePicker();
        builder.setTitleText(R.string.date_picker_title);
        builder.setPositiveButtonText(R.string.date_picker_ok);
        builder.setNegativeButtonText(R.string.date_picker_cancel);
        builder.setSelection(new Pair<>(
                presetFrom.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                presetTo.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()));
        MaterialDatePicker<Pair<Long, Long>> picker = builder.build();
        picker.addOnPositiveButtonClickListener(selection -> {
            if (selection == null || selection.first == null || selection.second == null) {
                if (openedFromChip) {
                    revertChipAfterCustomCancel();
                }
                return;
            }
            LocalDate pickedFrom = Instant.ofEpochMilli(selection.first).atZone(ZoneOffset.UTC).toLocalDate();
            LocalDate pickedTo = Instant.ofEpochMilli(selection.second).atZone(ZoneOffset.UTC).toLocalDate();
            LocalDate now = LocalDate.now();
            if (pickedTo.isAfter(now)) {
                pickedTo = now;
            }
            if (pickedFrom.isAfter(pickedTo)) {
                pickedFrom = pickedTo;
            }
            customFrom = pickedFrom;
            customTo = pickedTo;
            currentType = PeriodType.CUSTOM;
            selectChipSilently(PeriodType.CUSTOM);
            btnChangePeriod.setVisibility(View.VISIBLE);
            loadStats();
        });
        picker.addOnCancelListener(dialog -> {
            if (openedFromChip) {
                revertChipAfterCustomCancel();
            }
        });
        picker.show(getSupportFragmentManager(), "date_range_picker");
    }

    private void revertChipAfterCustomCancel() {
        currentType = lastNonCustomType;
        selectChipSilently(currentType);
        btnChangePeriod.setVisibility(currentType == PeriodType.CUSTOM ? View.VISIBLE : View.GONE);
    }

    private void loadStats() {
        if (loading) {
            reloadPending = true;
            return;
        }
        loading = true;
        final PeriodType type = currentType;
        final LocalDate from = customFrom;
        final LocalDate to = customTo;
        final ZonedDateTime now = ZonedDateTime.now();
        final int goal = Settings.getGoalSteps(this);
        try {
            executor.execute(() -> {
                StatsSnapshot snapshot = null;
                try {
                    snapshot = repository.load(type, from, to, now, goal);
                } catch (RuntimeException ignored) {
                }
                final StatsSnapshot result = snapshot;
                mainHandler.post(() -> {
                    loading = false;
                    if (isFinishing() || isDestroyed()) {
                        return;
                    }
                    if (result != null) {
                        render(result);
                    }
                    if (reloadPending) {
                        reloadPending = false;
                        loadStats();
                    }
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            loading = false;
        }
    }

    private void render(StatsSnapshot s) {
        if (s.type != currentType) {
            return;
        }
        lastSnapshot = s;
        tvRange.setText(s.rangeLabel);
        btnChangePeriod.setVisibility(s.type == PeriodType.CUSTOM ? View.VISIBLE : View.GONE);
        tvTotal.setText(Formatters.formatSteps(s.totalSteps));
        tvAvgMinute.setText(getString(R.string.stats_avg_minute, Formatters.oneDecimal(s.avgPerMinute)));
        tvChartTitle.setText(chartTitleRes(s.type));
        updateChartStyleUi();

        boolean empty = s.totalSteps == 0 && s.recordedMs == 0;
        boolean rollingShort = s.type == PeriodType.HOUR || s.type == PeriodType.THREE_HOURS;
        boolean lineMode = Settings.isLineChartMode(this);
        chartView.setVisibility(!empty && !lineMode ? View.VISIBLE : View.GONE);
        lineChartView.setVisibility(!empty && lineMode ? View.VISIBLE : View.GONE);
        tvChartEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
        tvChartHint.setVisibility(!empty && lineMode ? View.VISIBLE : View.GONE);
        tvChartZoomHint.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (!empty) {
            if (lineMode) {
                lineChartView.setData(s.chartValues, s.chartLabels);
                tvChartHint.setText(lineHintRes(s));
            } else {
                chartView.setData(s.chartValues, s.chartLabels);
            }
        }

        List<String[]> rows = new ArrayList<>();
        if (!rollingShort) {
            rows.add(new String[]{getString(R.string.stats_avg_day), Formatters.oneDecimal(s.avgPerDay)});
            if (s.bestDay != null && s.bestDaySteps > 0) {
                rows.add(new String[]{getString(R.string.stats_best_day),
                        getString(R.string.stats_best_day_value, Formatters.formatSteps(s.bestDaySteps),
                                Formatters.dayMonth(s.bestDay))});
            }
        }
        rows.add(new String[]{getString(R.string.stats_max_minute), Formatters.formatSteps(s.maxMinuteSteps)});
        rows.add(new String[]{getString(R.string.stats_recorded_time),
                getString(R.string.stats_minutes_value, Formatters.oneDecimal(s.recordedMs / 60_000.0))});
        if (!rollingShort) {
            rows.add(new String[]{getString(R.string.stats_days_with_data),
                    getString(R.string.stats_days_value, s.dataDays, s.calendarDays)});
            rows.add(new String[]{getString(R.string.stats_goal_days), String.valueOf(s.goalDays)});
        }

        detailsContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(this);
        for (String[] row : rows) {
            View rowView = inflater.inflate(R.layout.item_stat_row, detailsContainer, false);
            ((TextView) rowView.findViewById(R.id.tvStatLabel)).setText(row[0]);
            ((TextView) rowView.findViewById(R.id.tvStatValue)).setText(row[1]);
            detailsContainer.addView(rowView);
        }
    }

    private int chartTitleRes(PeriodType type) {
        switch (type) {
            case HOUR:
                return R.string.chart_title_hour;
            case THREE_HOURS:
                return R.string.chart_title_three_hours;
            case WEEK:
                return R.string.chart_title_week;
            case MONTH:
                return R.string.chart_title_month;
            case YEAR:
                return R.string.chart_title_year;
            case CUSTOM:
                return R.string.chart_title_custom;
            case DAY:
            default:
                return R.string.chart_title_day;
        }
    }

    /**
     * Включает/выключает линейный вид и обновляет подпись рядом со свитчем.
     * Слушатель свитча не срабатывает на программное обновление (updatingUi).
     */
    private void updateChartStyleUi() {
        boolean lineMode = Settings.isLineChartMode(this);
        updatingUi = true;
        try {
            if (swChartLine.isChecked() != lineMode) {
                swChartLine.setChecked(lineMode);
            }
            tvChartStyle.setText(lineMode ? R.string.chart_style_line : R.string.chart_style_bars);
            swChartLine.setContentDescription(getString(lineMode ? R.string.chart_style_line : R.string.chart_style_bars));
        } finally {
            updatingUi = false;
        }
    }

    private int lineHintRes(StatsSnapshot s) {
        switch (s.type) {
            case HOUR:
            case THREE_HOURS:
                return R.string.three_hours_chart_hint;
            case DAY:
                return R.string.line_chart_hint_hour;
            case YEAR:
                return R.string.line_chart_hint_month;
            case WEEK:
            case MONTH:
                return R.string.line_chart_hint_day;
            case CUSTOM:
            default:
                long span = ChronoUnit.DAYS.between(s.fromDay, s.toDay) + 1;
                if (span <= MAX_DAILY_BARS) {
                    return R.string.line_chart_hint_day;
                }
                if (span <= 3 * 366L) {
                    return R.string.line_chart_hint_month;
                }
                return R.string.line_chart_hint_year;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadStats();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString("currentType", currentType.name());
        outState.putString("lastNonCustomType", lastNonCustomType.name());
        if (customFrom != null && customTo != null) {
            outState.putLong("customFrom", customFrom.toEpochDay());
            outState.putLong("customTo", customTo.toEpochDay());
        }
    }

    @Override
    protected void onDestroy() {
        mainHandler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        super.onDestroy();
    }
}
