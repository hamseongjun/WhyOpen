package com.example.whyopen.stats;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;

import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.home.HomeModel;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 통계 탭.
 *  - 기간: 일별 · 주간별(오늘까지의 7일 묶음) · 월별, 이전·다음으로 이동
 *  - 일별 · 주간별: 이유별 / 앱별 / 시간대별 보기. 줄을 누르면 상세가 펼쳐진다
 *  - 주간별: 그 전 7일과 비교
 *  - 월별: 캘린더. 날짜를 누르면 그날의 일별 통계로 간다
 * 계산은 StatsModel이 하고, 이 클래스는 화면에 그리기만 한다.
 */
public class StatsFragment extends Fragment {

    private static final int MODE_DAY = 0;
    private static final int MODE_WEEK = 1;
    private static final int MODE_MONTH = 2;
    private static final int VIEW_REASON = 0;
    private static final int VIEW_APP = 1;
    private static final int VIEW_HOUR = 2;
    private static final long NOTHING_EXPANDED = Long.MIN_VALUE;
    private static final String[] WEEKDAYS = {"일", "월", "화", "수", "목", "금", "토"};

    // ---- 지금 보고 있는 것 ----
    private int mode = MODE_WEEK;
    private int viewMode = VIEW_REASON;
    private LocalDate day;            // 일별에서 보는 날
    private int weekOffset;           // 주간별: 0 = 오늘까지의 7일, 1 = 그 전 7일 …
    private YearMonth month;          // 월별에서 보는 달
    private long expandedReason = NOTHING_EXPANDED;
    private String expandedApp;

    // ---- 지금 기간의 범위 (load()에서 정한다) ----
    private LocalDate rangeStart, rangeEnd;   // 끝 날짜 포함
    private long rangeStartMs;

    // ---- 데이터 ----
    private UsageRepository repo;
    private AppLabels appLabels;
    private List<Reason> reasons;
    private boolean trackedLoaded;
    private List<UsageSession> loaded;        // 지금 기간(+주간별이면 그 전 7일)의 기록
    private LiveData<List<UsageSession>> source;

    private TextView modeDay, modeWeek, modeMonth, viewReason, viewApp, viewHour;
    private TextView periodTitle, periodSub, statsEmpty, hourCaption, compareHeadline;
    private ImageView periodNext;
    private View viewChips, cardHours, cardCompare, cardCalendar, cardCalendarLegend;
    private LinearLayout cardList, hourLegend, compareRows, calendarWeekdays, calendarRows, calendarLegend;
    private HourGridView hourGrid;

    public StatsFragment() {
        super(R.layout.fragment_stats);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        modeDay = view.findViewById(R.id.modeDay);
        modeWeek = view.findViewById(R.id.modeWeek);
        modeMonth = view.findViewById(R.id.modeMonth);
        viewReason = view.findViewById(R.id.viewReason);
        viewApp = view.findViewById(R.id.viewApp);
        viewHour = view.findViewById(R.id.viewHour);
        periodTitle = view.findViewById(R.id.periodTitle);
        periodSub = view.findViewById(R.id.periodSub);
        periodNext = view.findViewById(R.id.periodNext);
        viewChips = view.findViewById(R.id.viewChips);
        statsEmpty = view.findViewById(R.id.statsEmpty);
        cardList = view.findViewById(R.id.cardList);
        cardHours = view.findViewById(R.id.cardHours);
        hourGrid = view.findViewById(R.id.hourGrid);
        hourCaption = view.findViewById(R.id.hourCaption);
        hourLegend = view.findViewById(R.id.hourLegend);
        cardCompare = view.findViewById(R.id.cardCompare);
        compareHeadline = view.findViewById(R.id.compareHeadline);
        compareRows = view.findViewById(R.id.compareRows);
        cardCalendar = view.findViewById(R.id.cardCalendar);
        calendarWeekdays = view.findViewById(R.id.calendarWeekdays);
        calendarRows = view.findViewById(R.id.calendarRows);
        cardCalendarLegend = view.findViewById(R.id.cardCalendarLegend);
        calendarLegend = view.findViewById(R.id.calendarLegend);

        // 저장해 둔 위치가 있으면 되살리고, 없으면 오늘 기준으로 시작한다
        day = LocalDate.now();
        month = YearMonth.now();
        if (state != null) {
            mode = state.getInt("mode", MODE_WEEK);
            viewMode = state.getInt("view", VIEW_REASON);
            day = LocalDate.ofEpochDay(state.getLong("day", day.toEpochDay()));
            weekOffset = state.getInt("week", 0);
            month = YearMonth.parse(state.getString("month", month.toString()));
        }

        modeDay.setOnClickListener(v -> setMode(MODE_DAY));
        modeWeek.setOnClickListener(v -> setMode(MODE_WEEK));
        modeMonth.setOnClickListener(v -> setMode(MODE_MONTH));
        viewReason.setOnClickListener(v -> setView(VIEW_REASON));
        viewApp.setOnClickListener(v -> setView(VIEW_APP));
        viewHour.setOnClickListener(v -> setView(VIEW_HOUR));
        view.findViewById(R.id.periodPrev).setOnClickListener(v -> move(-1));
        periodNext.setOnClickListener(v -> move(1));

        repo = UsageRepository.getInstance(requireContext());
        appLabels = new AppLabels(requireContext());
        repo.observeReasons().observe(getViewLifecycleOwner(), list -> {
            reasons = list;
            render();
        });
        repo.observeTrackedApps().observe(getViewLifecycleOwner(), apps -> {
            appLabels.setTrackedApps(apps);
            trackedLoaded = true;
            render();
        });

        buildWeekdayHeader();
        source = null;
        load();
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        if (day == null) return;
        out.putInt("mode", mode);
        out.putInt("view", viewMode);
        out.putLong("day", day.toEpochDay());
        out.putInt("week", weekOffset);
        out.putString("month", month.toString());
    }

    // =====================================================================
    // 기간 · 보기 바꾸기
    // =====================================================================

    private void setMode(int newMode) {
        if (mode == newMode) return;
        mode = newMode;
        load();
    }

    private void setView(int newView) {
        if (viewMode == newView) return;
        viewMode = newView;
        render();
    }

    /** 이전(-1) / 다음(+1) 기간으로. 오늘보다 뒤로는 가지 않는다 */
    private void move(int direction) {
        if (direction > 0 && !canGoNext()) return;
        if (mode == MODE_DAY) day = day.plusDays(direction);
        else if (mode == MODE_WEEK) weekOffset -= direction;
        else month = month.plusMonths(direction);
        load();
    }

    private boolean canGoNext() {
        if (mode == MODE_DAY) return day.isBefore(LocalDate.now());
        if (mode == MODE_WEEK) return weekOffset > 0;
        return month.isBefore(YearMonth.now());
    }

    /** 지금 기간의 기록을 DB에서 읽기 시작한다 */
    private void load() {
        LocalDate today = LocalDate.now();
        LocalDate loadStart;
        if (mode == MODE_DAY) {
            rangeStart = rangeEnd = day;
            loadStart = day;
        } else if (mode == MODE_WEEK) {
            rangeEnd = today.minusDays(7L * weekOffset);
            rangeStart = rangeEnd.minusDays(6);
            loadStart = rangeStart.minusDays(7);   // 비교용으로 그 전 7일도 함께 읽는다
        } else {
            rangeStart = month.atDay(1);
            rangeEnd = month.atEndOfMonth();
            loadStart = rangeStart;
        }
        ZoneId zone = ZoneId.systemDefault();
        rangeStartMs = rangeStart.atStartOfDay(zone).toInstant().toEpochMilli();
        long from = loadStart.atStartOfDay(zone).toInstant().toEpochMilli();
        long to = rangeEnd.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;

        if (source != null) source.removeObservers(getViewLifecycleOwner());
        loaded = null;
        source = repo.observeSessions(from, to);
        source.observe(getViewLifecycleOwner(), list -> {
            loaded = list;
            render();
        });
        showHeader();
    }

    private void showHeader() {
        modeDay.setSelected(mode == MODE_DAY);
        modeWeek.setSelected(mode == MODE_WEEK);
        modeMonth.setSelected(mode == MODE_MONTH);
        setBold(modeDay, mode == MODE_DAY);
        setBold(modeWeek, mode == MODE_WEEK);
        setBold(modeMonth, mode == MODE_MONTH);

        String title;
        if (mode == MODE_DAY) {
            title = day.getMonthValue() + "월 " + day.getDayOfMonth() + "일 " + weekday(day) + "요일";
            if (day.equals(LocalDate.now())) title = getString(R.string.stats_today_suffix, title);
        } else if (mode == MODE_WEEK) {
            String left = rangeStart.getMonthValue() + "월 " + rangeStart.getDayOfMonth() + "일";
            String right = (rangeStart.getMonthValue() == rangeEnd.getMonthValue() ? "" : rangeEnd.getMonthValue() + "월 ")
                    + rangeEnd.getDayOfMonth() + "일";
            title = left + " ~ " + right;
        } else {
            title = month.getYear() + "년 " + month.getMonthValue() + "월";
        }
        periodTitle.setText(title);

        boolean next = canGoNext();
        periodNext.setEnabled(next);
        periodNext.setAlpha(next ? 1f : 0.3f);
    }

    // =====================================================================
    // 그리기
    // =====================================================================

    private void render() {
        if (loaded == null || reasons == null || !trackedLoaded || getView() == null) return;

        // 지금 기간과 (주간별의) 그 전 7일로 나눈다
        List<UsageSession> current = new ArrayList<>();
        List<UsageSession> previous = new ArrayList<>();
        for (UsageSession s : loaded) {
            if (s.startTime >= rangeStartMs) current.add(s);
            else previous.add(s);
        }
        StatsModel.Summary summary = StatsModel.summarize(current, reasons);
        ReasonColors colors = new ReasonColors(reasons);

        periodSub.setText(summary.count == 0 ? getString(R.string.stats_period_none)
                : getString(R.string.stats_period_total, TimeFormat.duration(summary.totalMs), summary.count));

        boolean monthly = mode == MODE_MONTH;
        boolean empty = summary.count == 0;
        viewChips.setVisibility(monthly ? View.GONE : View.VISIBLE);
        viewReason.setSelected(viewMode == VIEW_REASON);
        viewApp.setSelected(viewMode == VIEW_APP);
        viewHour.setSelected(viewMode == VIEW_HOUR);

        statsEmpty.setVisibility(!monthly && empty ? View.VISIBLE : View.GONE);
        cardList.setVisibility(!monthly && !empty && viewMode != VIEW_HOUR ? View.VISIBLE : View.GONE);
        cardHours.setVisibility(!monthly && !empty && viewMode == VIEW_HOUR ? View.VISIBLE : View.GONE);
        cardCompare.setVisibility(mode == MODE_WEEK ? View.VISIBLE : View.GONE);
        cardCalendar.setVisibility(monthly ? View.VISIBLE : View.GONE);
        cardCalendarLegend.setVisibility(monthly && !empty ? View.VISIBLE : View.GONE);

        if (monthly) {
            renderCalendar(current, colors);
            return;
        }
        if (!empty) {
            if (viewMode == VIEW_REASON) renderReasons(summary, colors);
            else if (viewMode == VIEW_APP) renderApps(summary, colors);
            else renderHours(current, colors);
        }
        if (mode == MODE_WEEK) renderCompare(summary, StatsModel.summarize(previous, reasons), colors);
    }

    /** 이유별 보기: 이유마다 시간·횟수와 막대. 누르면 그 이유로 연 앱들이 펼쳐진다 */
    private void renderReasons(StatsModel.Summary summary, ReasonColors colors) {
        cardList.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        long max = summary.reasons.isEmpty() ? 0 : maxReason(summary.reasons);
        for (int i = 0; i < summary.reasons.size(); i++) {
            final StatsModel.ReasonStat stat = summary.reasons.get(i);
            View row = inflater.inflate(R.layout.item_stats_row, cardList, false);
            boolean expanded = stat.key == expandedReason;

            TextView name = row.findViewById(R.id.rowName);
            name.setText(stat.label);
            setBold(name, expanded);
            ((TextView) row.findViewById(R.id.rowTime)).setText(TimeFormat.duration(stat.totalMs));
            ((TextView) row.findViewById(R.id.rowCount)).setText(getString(R.string.stats_count, stat.count));
            StackedBarView bar = row.findViewById(R.id.rowBar);
            bar.setSegments(Collections.singletonList(new StackedBarView.Segment(1f, colors.colorOf(stat.key))),
                    max > 0 ? (float) stat.totalMs / max : 0f);

            if (expanded) {
                LinearLayout detail = row.findViewById(R.id.rowDetail);
                detail.setVisibility(View.VISIBLE);
                if (stat.key == HomeModel.KEY_MEMO) {
                    // 직접 입력: 어떤 글을 썼는지 글별로 보여 준다
                    for (StatsModel.Part text : stat.texts) {
                        addPart(detail, null, text.name, getString(R.string.stats_time_count,
                                TimeFormat.duration(text.ms), text.count));
                    }
                } else {
                    for (StatsModel.Part app : stat.apps) {
                        addPart(detail, null, appLabels.label(app.name), TimeFormat.duration(app.ms));
                    }
                }
            }
            row.findViewById(R.id.rowMain).setOnClickListener(v -> {
                expandedReason = expanded ? NOTHING_EXPANDED : stat.key;
                render();
            });
            if (i == summary.reasons.size() - 1) row.findViewById(R.id.rowDivider).setVisibility(View.GONE);
            cardList.addView(row);
        }
    }

    /** 앱별 보기: 앱마다 사용 시간을 이유 색으로 나눈 막대. 누르면 이유 비율과 직접 쓴 글이 펼쳐진다 */
    private void renderApps(StatsModel.Summary summary, ReasonColors colors) {
        cardList.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        long max = summary.apps.isEmpty() ? 0 : summary.apps.get(0).totalMs;
        for (int i = 0; i < summary.apps.size(); i++) {
            final StatsModel.AppStat stat = summary.apps.get(i);
            View row = inflater.inflate(R.layout.item_stats_row, cardList, false);
            boolean expanded = stat.packageName.equals(expandedApp);

            ImageView icon = row.findViewById(R.id.rowIcon);
            icon.setImageDrawable(appLabels.icon(stat.packageName));
            icon.setVisibility(View.VISIBLE);
            TextView name = row.findViewById(R.id.rowName);
            name.setText(appLabels.label(stat.packageName));
            setBold(name, expanded);
            ((TextView) row.findViewById(R.id.rowTime)).setText(TimeFormat.duration(stat.totalMs));
            ((TextView) row.findViewById(R.id.rowCount)).setText(getString(R.string.stats_count, stat.count));

            List<StackedBarView.Segment> segments = new ArrayList<>();
            for (StatsModel.Part part : stat.reasons) {
                segments.add(new StackedBarView.Segment(part.ms, colors.colorOf(part.key)));
            }
            ((StackedBarView) row.findViewById(R.id.rowBar)).setSegments(segments,
                    max > 0 ? (float) stat.totalMs / max : 0f);

            if (expanded) {
                LinearLayout detail = row.findViewById(R.id.rowDetail);
                detail.setVisibility(View.VISIBLE);
                for (StatsModel.Part part : stat.reasons) {
                    addPart(detail, colors.colorOf(part.key), part.name, getString(R.string.stats_part_time_percent,
                            TimeFormat.duration(part.ms), TimeFormat.percent(part.ms, stat.totalMs)));
                    if (part.key == HomeModel.KEY_MEMO) {
                        // '직접 입력' 바로 아래에, 실제로 쓴 글을 한 칸 들여서 보여 준다
                        for (StatsModel.Part text : stat.memos) {
                            View textRow = addPart(detail, null, text.name, TimeFormat.duration(text.ms));
                            textRow.setPadding(dp(18), textRow.getPaddingTop(), 0, textRow.getPaddingBottom());
                            ((TextView) textRow.findViewById(R.id.partName))
                                    .setTextColor(requireContext().getColor(R.color.app_muted));
                        }
                    }
                }
            }
            row.findViewById(R.id.rowMain).setOnClickListener(v -> {
                expandedApp = expanded ? null : stat.packageName;
                render();
            });
            if (i == summary.apps.size() - 1) row.findViewById(R.id.rowDivider).setVisibility(View.GONE);
            cardList.addView(row);
        }
    }

    /** 시간대별 보기: 하루는 24시간 막대, 한 주는 날짜 × 시간 칸 */
    private void renderHours(List<UsageSession> current, ReasonColors colors) {
        int days = mode == MODE_DAY ? 1 : 7;
        StatsModel.HourGrid grid = StatsModel.hourGrid(current, rangeStart, days, ZoneId.systemDefault());
        String[] labels = new String[days == 1 ? 0 : days];
        for (int i = 0; i < labels.length; i++) labels[i] = weekday(rangeStart.plusDays(i));
        hourGrid.setData(grid, labels, colors);
        hourCaption.setText(days == 1 ? R.string.stats_hour_caption_day : R.string.stats_hour_caption_week);

        Set<Long> keys = new LinkedHashSet<>();
        for (long[] row : grid.topKey) {
            for (long key : row) {
                if (key != StatsModel.NO_DATA) keys.add(key);
            }
        }
        fillLegend(hourLegend, keys, colors);
    }

    /** 그 전 7일과 비교: 전체 사용 시간의 변화와, 변화가 큰 이유 3개 */
    private void renderCompare(StatsModel.Summary now, StatsModel.Summary before, ReasonColors colors) {
        compareRows.removeAllViews();
        if (before.count == 0) {
            compareHeadline.setText(R.string.stats_compare_no_data);
            return;
        }
        long diff = now.totalMs - before.totalMs;
        if (Math.abs(diff) < 60_000L) {
            compareHeadline.setText(R.string.stats_compare_same);
        } else {
            compareHeadline.setText(getString(diff < 0 ? R.string.stats_compare_less : R.string.stats_compare_more,
                    TimeFormat.duration(Math.abs(diff))));
        }
        List<StatsModel.Change> changes = StatsModel.changes(now, before);
        for (int i = 0; i < Math.min(3, changes.size()); i++) {
            StatsModel.Change c = changes.get(i);
            addPart(compareRows, colors.colorOf(c.key), c.label, getString(
                    c.diffMs < 0 ? R.string.stats_change_down : R.string.stats_change_up,
                    TimeFormat.duration(Math.abs(c.diffMs))));
        }
    }

    // ---------- 월별 캘린더 ----------

    private void buildWeekdayHeader() {
        calendarWeekdays.removeAllViews();
        for (String name : WEEKDAYS) {
            TextView cell = new TextView(requireContext());
            cell.setText(name);
            cell.setTextSize(12);
            cell.setTextColor(requireContext().getColor(R.color.app_muted));
            cell.setGravity(Gravity.CENTER);
            calendarWeekdays.addView(cell, new LinearLayout.LayoutParams(0, dp(20), 1f));
        }
    }

    private void renderCalendar(List<UsageSession> sessions, ReasonColors colors) {
        Map<LocalDate, StatsModel.DayStat> days = StatsModel.byDay(sessions, ZoneId.systemDefault());
        LocalDate today = LocalDate.now();
        LayoutInflater inflater = getLayoutInflater();
        calendarRows.removeAllViews();

        int lead = rangeStart.getDayOfWeek() == DayOfWeek.SUNDAY ? 0 : rangeStart.getDayOfWeek().getValue();   // 1일 앞의 빈칸 수
        int length = month.lengthOfMonth();
        int cells = (int) Math.ceil((lead + length) / 7.0) * 7;
        Set<Long> keys = new LinkedHashSet<>();
        LinearLayout row = null;
        for (int i = 0; i < cells; i++) {
            if (i % 7 == 0) {
                row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                calendarRows.addView(row);
            }
            View cell = inflater.inflate(R.layout.item_calendar_day, row, false);
            TextView number = cell.findViewById(R.id.dayNumber);
            TextView time = cell.findViewById(R.id.dayTime);
            View bar = cell.findViewById(R.id.dayBar);

            int dayOfMonth = i - lead + 1;
            if (dayOfMonth >= 1 && dayOfMonth <= length) {
                final LocalDate date = month.atDay(dayOfMonth);
                number.setText(String.valueOf(dayOfMonth));
                StatsModel.DayStat stat = days.get(date);
                boolean isToday = date.equals(today);
                if (isToday) {
                    cell.setBackgroundResource(R.drawable.bg_calendar_today);
                    setBold(number, true);
                }
                if (stat != null) {
                    long minutes = stat.totalMs / 60_000L;
                    time.setText(minutes / 60 + ":" + (minutes % 60 < 10 ? "0" : "") + minutes % 60);
                    if (stat.topKey != StatsModel.NO_DATA) {
                        keys.add(stat.topKey);
                        bar.setBackground(roundRect(colors.colorOf(stat.topKey)));
                    }
                    if (!isToday) cell.setBackgroundResource(R.drawable.bg_calendar_day);
                }
                if (stat != null || isToday) {
                    // 날짜를 누르면 그날의 일별 통계로
                    cell.setClickable(true);
                    cell.setOnClickListener(v -> {
                        day = date;
                        mode = MODE_DAY;
                        load();
                    });
                }
            }
            row.addView(cell);
        }
        fillLegend(calendarLegend, keys, colors);
    }

    // ---------- 도우미 ----------

    /** 색 점 · 이름 · 값으로 된 작은 줄을 붙인다. color가 null이면 점 없이 */
    private View addPart(LinearLayout parent, @Nullable Integer color, String name, String value) {
        View part = getLayoutInflater().inflate(R.layout.item_stats_part, parent, false);
        if (color != null) {
            View dot = part.findViewById(R.id.partDot);
            dot.setBackground(circle(color));
            dot.setVisibility(View.VISIBLE);
        }
        ((TextView) part.findViewById(R.id.partName)).setText(name);
        ((TextView) part.findViewById(R.id.partValue)).setText(value);
        parent.addView(part);
        return part;
    }

    /** 그림에 쓰인 색이 어떤 이유인지 알려 주는 목록 (한 줄에 두 칸) */
    private void fillLegend(LinearLayout container, Set<Long> keys, ReasonColors colors) {
        Map<Long, String> labels = new HashMap<>();
        for (Reason r : reasons) labels.put(r.id, r.label);

        container.removeAllViews();
        LayoutInflater inflater = getLayoutInflater();
        LinearLayout row = null;
        int i = 0;
        for (long key : keys) {
            if (i % 2 == 0) {
                row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) params.topMargin = dp(8);
                container.addView(row, params);
            }
            View cell = inflater.inflate(R.layout.item_legend_cell, row, false);
            cell.findViewById(R.id.legendDot).setBackground(circle(colors.colorOf(key)));
            ((TextView) cell.findViewById(R.id.legendLabel)).setText(HomeModel.labelOf(key, labels));
            ((TextView) cell.findViewById(R.id.legendValue)).setText("");
            row.addView(cell);
            i++;
        }
        if (i % 2 == 1 && row != null) {
            row.addView(new View(requireContext()), new LinearLayout.LayoutParams(0, 1, 1f));
        }
        container.setVisibility(i > 0 ? View.VISIBLE : View.GONE);
    }

    private static long maxReason(List<StatsModel.ReasonStat> list) {
        long max = 0;
        for (StatsModel.ReasonStat stat : list) max = Math.max(max, stat.totalMs);
        return max;
    }

    private static String weekday(LocalDate date) {
        return WEEKDAYS[date.getDayOfWeek().getValue() % 7];
    }

    private static void setBold(TextView view, boolean bold) {
        view.setTypeface(null, bold ? Typeface.BOLD : Typeface.NORMAL);
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color);
        return shape;
    }

    private GradientDrawable roundRect(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(2));
        shape.setColor(color);
        return shape;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
