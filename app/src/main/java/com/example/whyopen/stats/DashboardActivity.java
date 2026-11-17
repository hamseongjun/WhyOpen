package com.example.whyopen.stats;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.LiveData;

import com.example.whyopen.R;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageTotal;
import com.example.whyopen.setup.SettingsActivity;

import java.util.Collections;
import java.util.List;

/**
 * 통계 대시보드 (FR5): 오늘 / 최근 7일
 * - 요약: 총 사용 시간, 실행 횟수, 이유 입력률
 * - 이유별 사용 시간: 전체 비율 막대 + 이유 목록
 * - 앱별 사용 시간: 막대 길이 = 사용 시간, 색 구간 = 그 앱의 이유 비율
 */
public class DashboardActivity extends AppCompatActivity {

    private UsageRepository repo;
    private AppLabels appLabels;
    private ReasonColors colors = new ReasonColors(Collections.emptyList());

    /** 지금 보고 있는 기간의 LiveData (기간을 바꾸면 관찰을 끊고 새로 연결) */
    private LiveData<List<UsageTotal>> currentSource;
    private List<UsageTotal> rows;      // 지금 기간의 '앱 × 이유' 합계
    private boolean showingWeek = false;

    private TextView rangeText, periodToday, periodWeek, emptyText;
    private TextView summaryTime, summaryCount, summaryRate;
    private View content;
    private StackedBarView overallBar;
    private LinearLayout reasonContainer, appContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dashboard);
        StatsViews.applySystemBarPadding(findViewById(R.id.dashboardRoot));

        rangeText = findViewById(R.id.rangeText);
        periodToday = findViewById(R.id.periodToday);
        periodWeek = findViewById(R.id.periodWeek);
        emptyText = findViewById(R.id.emptyText);
        content = findViewById(R.id.content);
        summaryTime = findViewById(R.id.summaryTime);
        summaryCount = findViewById(R.id.summaryCount);
        summaryRate = findViewById(R.id.summaryRate);
        overallBar = findViewById(R.id.overallBar);
        reasonContainer = findViewById(R.id.reasonContainer);
        appContainer = findViewById(R.id.appContainer);

        repo = UsageRepository.getInstance(this);
        appLabels = new AppLabels(this);

        // 기간과 상관없는 데이터: 이유 목록(색 배정), 추적 앱(이름)
        repo.observeReasons().observe(this, reasons -> {
            colors = new ReasonColors(reasons);
            render();
        });
        repo.observeTrackedApps().observe(this, apps -> {
            appLabels.setTrackedApps(apps);
            render();
        });

        periodToday.setOnClickListener(v -> loadPeriod(false));
        periodWeek.setOnClickListener(v -> loadPeriod(true));
        findViewById(R.id.openReport).setOnClickListener(v ->
                startActivity(new Intent(this, ReportActivity.class)));
        findViewById(R.id.openSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));

        if (savedInstanceState != null) showingWeek = savedInstanceState.getBoolean("week", false);
        loadPeriod(showingWeek);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putBoolean("week", showingWeek);   // 화면 회전 후에도 선택 기간 유지
    }

    private void loadPeriod(boolean week) {
        showingWeek = week;
        periodToday.setSelected(!week);
        periodWeek.setSelected(week);

        long from = week ? TimeRanges.startOfDay(6) : TimeRanges.startOfDay(0);
        long to = TimeRanges.endOfToday();
        rangeText.setText(TimeRanges.label(from, to));

        if (currentSource != null) currentSource.removeObservers(this);
        rows = null;
        currentSource = repo.observeTotalsByAppAndReason(from, to);
        currentSource.observe(this, result -> {
            rows = result;
            render();
        });
    }

    /** 데이터가 하나라도 바뀌면 화면 전체를 다시 그림 (항목 수가 적어서 충분히 빠름) */
    private void render() {
        if (rows == null) return;   // 아직 첫 조회 결과가 오지 않음

        boolean empty = rows.isEmpty();
        emptyText.setVisibility(empty ? View.VISIBLE : View.GONE);
        content.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty) return;

        LayoutInflater inflater = getLayoutInflater();

        // 1) 요약
        StatsCalculator.Summary s = StatsCalculator.summarize(rows);
        summaryTime.setText(TimeFormat.duration(s.totalMs));
        summaryCount.setText(s.count + "회");
        summaryRate.setText(TimeFormat.percent(s.answeredCount, s.count));

        // 2) 이유별
        List<StatsCalculator.ReasonStat> reasons = StatsCalculator.byReason(rows);
        overallBar.setSegments(StatsViews.segmentsOf(reasons, colors));
        reasonContainer.removeAllViews();
        for (StatsCalculator.ReasonStat r : reasons) {
            StatsViews.addRow(inflater, reasonContainer, colors.colorOf(r.key), r.label,
                    TimeFormat.duration(r.totalMs),
                    TimeFormat.percent(r.totalMs, s.totalMs) + " · " + r.count + "회");
        }

        // 3) 앱별
        List<StatsCalculator.AppStat> apps = StatsCalculator.byApp(rows);
        long maxApp = apps.get(0).totalMs;
        appContainer.removeAllViews();
        for (StatsCalculator.AppStat a : apps) {
            View row = inflater.inflate(R.layout.item_app_row, appContainer, false);

            ImageView icon = row.findViewById(R.id.appIcon);
            Drawable d = appLabels.icon(a.packageName);
            if (d != null) icon.setImageDrawable(d); else icon.setVisibility(View.INVISIBLE);

            ((TextView) row.findViewById(R.id.appName)).setText(appLabels.label(a.packageName));
            ((TextView) row.findViewById(R.id.appValue)).setText(TimeFormat.duration(a.totalMs));

            float fill = maxApp > 0 ? (float) a.totalMs / maxApp : 0f;
            ((StackedBarView) row.findViewById(R.id.appBar))
                    .setSegments(StatsViews.segmentsOf(a.byReason, colors), fill);

            StatsCalculator.ReasonStat top = a.byReason.get(0);
            String sub = a.count + "회 · 주로 ‘" + top.label + "’ "
                    + TimeFormat.percent(top.totalMs, a.totalMs);
            ((TextView) row.findViewById(R.id.appSub)).setText(sub);

            appContainer.addView(row);
        }
    }
}
