package com.example.whyopen.stats;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;

import com.example.whyopen.R;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageTotal;

import java.util.Collections;
import java.util.List;

/**
 * 통계 대시보드 (FR5): 오늘 / 최근 7일
 * - 요약: 총 사용 시간, 실행 횟수, 이유 입력률
 * - 이유별 사용 시간: 전체 비율 막대 + 이유 목록
 * - 앱별 사용 시간: 막대 길이 = 사용 시간, 색 구간 = 그 앱의 이유 비율
 *
 * 하단 탭의 '통계' 화면으로 쓰기 위해 Activity에서 Fragment로 옮겼다. (내용은 그대로)
 */
public class DashboardFragment extends Fragment {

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

    public DashboardFragment() {
        super(R.layout.activity_dashboard);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        rangeText = view.findViewById(R.id.rangeText);
        periodToday = view.findViewById(R.id.periodToday);
        periodWeek = view.findViewById(R.id.periodWeek);
        emptyText = view.findViewById(R.id.emptyText);
        content = view.findViewById(R.id.content);
        summaryTime = view.findViewById(R.id.summaryTime);
        summaryCount = view.findViewById(R.id.summaryCount);
        summaryRate = view.findViewById(R.id.summaryRate);
        overallBar = view.findViewById(R.id.overallBar);
        reasonContainer = view.findViewById(R.id.reasonContainer);
        appContainer = view.findViewById(R.id.appContainer);

        repo = UsageRepository.getInstance(requireContext());
        appLabels = new AppLabels(requireContext());

        // 기간과 상관없는 데이터: 이유 목록(색 배정), 추적 앱(이름)
        repo.observeReasons().observe(getViewLifecycleOwner(), reasons -> {
            colors = new ReasonColors(reasons);
            render();
        });
        repo.observeTrackedApps().observe(getViewLifecycleOwner(), apps -> {
            appLabels.setTrackedApps(apps);
            render();
        });

        periodToday.setOnClickListener(v -> loadPeriod(false));
        periodWeek.setOnClickListener(v -> loadPeriod(true));
        view.findViewById(R.id.openReport).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ReportActivity.class)));

        currentSource = null;   // 화면을 다시 만들면 새로 연결한다
        if (savedInstanceState != null) showingWeek = savedInstanceState.getBoolean("week", false);
        loadPeriod(showingWeek);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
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

        if (currentSource != null) currentSource.removeObservers(getViewLifecycleOwner());
        rows = null;
        currentSource = repo.observeTotalsByAppAndReason(from, to);
        currentSource.observe(getViewLifecycleOwner(), result -> {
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
