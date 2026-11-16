package com.example.whyopen.stats;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.whyopen.R;
import com.example.whyopen.data.HourlyTotal;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageTotal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 주간 리포트: 최근 7일 vs 그 전 7일
 * - 한눈에 보기: 가장 많이 쓴 이유, 가장 오래 머문 앱×이유 조합, 가장 많이 쓴 시간대
 * - 지난 7일과 비교: 이유별 사용 시간 변화
 * - 시간대별 사용 이유: 0~23시 누적 막대
 * - 많이 쓴 조합 TOP 5
 * - AI 인사이트 자리 (FR6, 함성준 담당) — lastSummary를 Gemini에 보내면 됨
 */
public class ReportActivity extends AppCompatActivity {

    private UsageRepository repo;
    private AppLabels appLabels;
    private ReasonColors colors = new ReasonColors(Collections.emptyList());

    private List<UsageTotal> nowRows;      // 최근 7일 앱×이유
    private List<UsageTotal> beforeRows;   // 그 전 7일 앱×이유
    private List<HourlyTotal> hourly;      // 최근 7일 시간대×이유

    /** AI 인사이트용 통계 요약 (render 때마다 갱신) */
    private String lastSummary = "";

    private TextView emptyText, headlineText, headlineSub, compareTotal, legendText, insightText;
    private View content;
    private LinearLayout compareContainer, comboContainer;
    private HourlyChartView hourlyChart;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_report);
        StatsViews.applySystemBarPadding(findViewById(R.id.reportRoot));

        emptyText = findViewById(R.id.emptyText);
        content = findViewById(R.id.content);
        headlineText = findViewById(R.id.headlineText);
        headlineSub = findViewById(R.id.headlineSub);
        compareTotal = findViewById(R.id.compareTotal);
        compareContainer = findViewById(R.id.compareContainer);
        hourlyChart = findViewById(R.id.hourlyChart);
        legendText = findViewById(R.id.legendText);
        comboContainer = findViewById(R.id.comboContainer);
        insightText = findViewById(R.id.insightText);

        long from = TimeRanges.startOfDay(6);
        long to = TimeRanges.endOfToday();
        long prevFrom = TimeRanges.startOfDay(13);
        long prevTo = from - 1;
        ((TextView) findViewById(R.id.rangeText)).setText(
                "최근 7일 · " + TimeRanges.label(from, to));

        repo = UsageRepository.getInstance(this);
        appLabels = new AppLabels(this);

        repo.observeReasons().observe(this, reasons -> {
            colors = new ReasonColors(reasons);
            render();
        });
        repo.observeTrackedApps().observe(this, apps -> {
            appLabels.setTrackedApps(apps);
            render();
        });
        repo.observeTotalsByAppAndReason(from, to).observe(this, r -> {
            nowRows = r;
            render();
        });
        repo.observeTotalsByAppAndReason(prevFrom, prevTo).observe(this, r -> {
            beforeRows = r;
            render();
        });
        repo.observeHourlyByReason(from, to).observe(this, r -> {
            hourly = r;
            render();
        });
    }

    private void render() {
        if (nowRows == null || beforeRows == null || hourly == null) return;   // 세 결과가 다 올 때까지 대기

        boolean empty = nowRows.isEmpty();
        emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
        content.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        LayoutInflater inflater = getLayoutInflater();
        List<StatsCalculator.ReasonStat> reasonsNow = StatsCalculator.byReason(nowRows);
        List<StatsCalculator.ReasonStat> reasonsBefore = StatsCalculator.byReason(beforeRows);
        StatsCalculator.Summary sNow = StatsCalculator.summarize(nowRows);
        StatsCalculator.Summary sBefore = StatsCalculator.summarize(beforeRows);
        List<UsageTotal> combos = StatsCalculator.topCombos(nowRows, 5, false);
        int peak = StatsCalculator.peakHour(hourly);

        // 1) 한눈에 보기
        StatsCalculator.ReasonStat topReason = reasonsNow.get(0);   // 미입력은 정렬상 맨 뒤
        if (topReason.key == StatsCalculator.NO_REASON) {
            headlineText.setText("최근 7일은 이유가 입력된 기록이 없어요");
        } else {
            headlineText.setText("최근 7일 가장 많이 쓴 이유는 ‘" + topReason.label + "’예요");
        }
        StringBuilder sub = new StringBuilder();
        sub.append("총 ").append(TimeFormat.duration(sNow.totalMs))
           .append(" 중 ").append(TimeFormat.duration(topReason.totalMs))
           .append(" (").append(TimeFormat.percent(topReason.totalMs, sNow.totalMs)).append(")");
        if (!combos.isEmpty()) {
            UsageTotal c = combos.get(0);
            sub.append("\n가장 오래 머문 조합: ").append(appLabels.label(c.packageName))
               .append(" × ‘").append(c.label).append("’ ").append(TimeFormat.duration(c.totalMs));
        }
        if (peak >= 0) {
            sub.append("\n가장 많이 쓴 시간대: ").append(TimeFormat.hour(peak))
               .append("~").append(TimeFormat.hour((peak + 1) % 24));
        }
        headlineSub.setText(sub);

        // 2) 지난 7일과 비교
        compareTotal.setText("전체 " + TimeFormat.duration(sNow.totalMs)
                + " · 지난 7일 대비 " + TimeFormat.change(sNow.totalMs, sBefore.totalMs));
        compareContainer.removeAllViews();
        for (StatsCalculator.ReasonChange c : StatsCalculator.compare(reasonsNow, reasonsBefore)) {
            StatsViews.addRow(inflater, compareContainer, colors.colorOf(c.key), c.label,
                    TimeFormat.duration(c.nowMs), TimeFormat.change(c.nowMs, c.beforeMs));
        }

        // 3) 시간대별 사용 이유 — 이유 순서는 '많이 쓴 이유가 아래'가 되도록 reasonsNow 순서
        Map<Long, long[]> byHour = StatsCalculator.hourlyByReason(hourly);
        List<List<StackedBarView.Segment>> perHour = new ArrayList<>();
        for (int h = 0; h < 24; h++) {
            List<StackedBarView.Segment> segs = new ArrayList<>();
            for (StatsCalculator.ReasonStat r : reasonsNow) {
                long[] arr = byHour.get(r.key);
                if (arr != null && arr[h] > 0) segs.add(new StackedBarView.Segment(arr[h], colors.colorOf(r.key)));
            }
            perHour.add(segs);
        }
        hourlyChart.setData(perHour);
        legendText.setText(StatsViews.legend(reasonsNow, colors));

        // 4) 많이 쓴 조합 TOP 5
        comboContainer.removeAllViews();
        if (combos.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("이유가 입력된 기록이 아직 없어요");
            none.setTextColor(getColor(R.color.stats_muted));
            comboContainer.addView(none);
        }
        for (UsageTotal c : combos) {
            StatsViews.addRow(inflater, comboContainer, colors.colorOf(StatsCalculator.keyOf(c.reasonId)),
                    appLabels.label(c.packageName) + " × ‘" + c.label + "’",
                    TimeFormat.duration(c.totalMs), c.count + "회");
        }

        // 5) AI 인사이트용 요약 — TODO(함성준): lastSummary를 Gemini API에 보내고 결과를 insightText에 표시
        lastSummary = StatsCalculator.buildInsightSummary(nowRows, beforeRows, hourly, appLabels::label);
    }

    /** AI 인사이트 담당이 가져다 쓸 통계 요약 문장 */
    public String getLastSummary() {
        return lastSummary;
    }
}
