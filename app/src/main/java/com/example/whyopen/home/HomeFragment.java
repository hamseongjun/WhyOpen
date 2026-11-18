package com.example.whyopen.home;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.LiveData;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.popup.WatchService;
import com.example.whyopen.stats.AppLabels;
import com.example.whyopen.stats.ReasonColors;
import com.example.whyopen.stats.StackedBarView;
import com.example.whyopen.stats.TimeFormat;
import com.example.whyopen.stats.TimeRanges;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 홈 탭. "오늘 나는 왜 폰을 켰나"에 한눈에 답하는 화면.
 *  - 오늘의 한 줄: 가장 오래 쓴 이유를 크게, 그 아래에 "어느 앱에서 얼마나"
 *  - 오늘 총 사용 시간 · 실행 횟수 · 이유 비율 막대 (가장 큰 요소)
 *  - 빈 기록 채우기: 이유 없는 기록 수와 채우기 버튼
 *  - 최근 기록 5개
 */
public class HomeFragment extends Fragment {

    private static final int RECENT_COUNT = 5;

    private UsageRepository repo;
    private AppLabels appLabels;

    // DB에서 받은 데이터 (아직 안 왔으면 null)
    private List<UsageSession> weekSessions;       // 최근 7일 기록 (최근 순)
    private List<Reason> reasons;
    private Map<String, TrackedApp> tracked;
    private LiveData<List<UsageSession>> sessionSource;
    private long todayStart;

    private TextView homeDate, statusText, heroLabel, heroHeadline, heroSub, totalTime, totalCount, fillTitle;
    private View statusDot, heroDot, heroDetail, fillCard, recentTitle, offCard;
    private StackedBarView reasonBar;
    private LinearLayout legendRows, recentList;

    public HomeFragment() {
        super(R.layout.fragment_home);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        homeDate = view.findViewById(R.id.homeDate);
        statusDot = view.findViewById(R.id.statusDot);
        statusText = view.findViewById(R.id.statusText);
        heroLabel = view.findViewById(R.id.heroLabel);
        heroHeadline = view.findViewById(R.id.heroHeadline);
        heroDot = view.findViewById(R.id.heroDot);
        heroSub = view.findViewById(R.id.heroSub);
        heroDetail = view.findViewById(R.id.heroDetail);
        totalTime = view.findViewById(R.id.totalTime);
        totalCount = view.findViewById(R.id.totalCount);
        reasonBar = view.findViewById(R.id.reasonBar);
        legendRows = view.findViewById(R.id.legendRows);
        fillCard = view.findViewById(R.id.fillCard);
        fillTitle = view.findViewById(R.id.fillTitle);
        recentTitle = view.findViewById(R.id.recentTitle);
        recentList = view.findViewById(R.id.recentList);
        offCard = view.findViewById(R.id.offCard);

        // 기록이 꺼져 있을 때의 '켜기' 버튼
        view.findViewById(R.id.offButton).setOnClickListener(v -> {
            AppPrefs.setRecordingEnabled(requireContext(), true);
            WatchService.start(requireContext());
            showHeader();
        });

        repo = UsageRepository.getInstance(requireContext());
        appLabels = new AppLabels(requireContext());

        view.findViewById(R.id.fillButton).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), FillEmptyActivity.class)));

        repo.observeReasons().observe(getViewLifecycleOwner(), list -> {
            reasons = list;
            render();
        });
        repo.observeTrackedApps().observe(getViewLifecycleOwner(), apps -> {
            Map<String, TrackedApp> map = new HashMap<>();
            for (TrackedApp app : apps) map.put(app.packageName, app);
            tracked = map;
            appLabels.setTrackedApps(apps);
            render();
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        // 화면에 돌아올 때마다 '오늘'의 범위를 다시 잡는다 (자정이 지났을 수 있으므로)
        long start = TimeRanges.startOfDay(0);
        if (sessionSource == null || start != todayStart) {
            if (sessionSource != null) sessionSource.removeObservers(getViewLifecycleOwner());
            todayStart = start;
            sessionSource = repo.observeSessions(TimeRanges.startOfDay(6), TimeRanges.endOfToday());
            sessionSource.observe(getViewLifecycleOwner(), list -> {
                weekSessions = list;
                render();
            });
        }
        showHeader();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        sessionSource = null;   // 화면을 다시 만들 때 새로 연결하도록
    }

    // =====================================================================

    private void showHeader() {
        homeDate.setText(new SimpleDateFormat("M월 d일 EEEE", Locale.KOREAN).format(new Date()));
        boolean on = AppPrefs.isRecordingEnabled(requireContext());
        boolean paused = AppPrefs.isPaused(requireContext(), System.currentTimeMillis());
        offCard.setVisibility(on ? View.GONE : View.VISIBLE);
        if (!on) {
            statusText.setText(R.string.home_status_off);
            tintDot(statusDot, ContextCompat.getColor(requireContext(), R.color.app_switch_off));
        } else {
            statusText.setText(paused ? R.string.home_status_paused : R.string.home_status_on);
            tintDot(statusDot, ContextCompat.getColor(requireContext(), paused ? R.color.app_warn : R.color.app_ok));
        }
    }

    /** 데이터가 하나라도 바뀌면 화면 전체를 다시 그린다 */
    private void render() {
        if (weekSessions == null || reasons == null || tracked == null) return;   // 세 가지가 다 올 때까지 기다림

        List<UsageSession> todaySessions = new ArrayList<>();
        for (UsageSession s : weekSessions) {
            if (s.startTime >= todayStart) todaySessions.add(s);
        }
        HomeModel.Today today = HomeModel.summarize(todaySessions, reasons, tracked);
        ReasonColors colors = new ReasonColors(reasons);

        renderHero(today, colors);
        renderFillCard(today);
        renderRecent(colors);
    }

    private void renderHero(HomeModel.Today today, ReasonColors colors) {
        if (today.count == 0) {
            // 오늘 기록이 하나도 없을 때
            heroLabel.setVisibility(View.GONE);
            heroDot.setVisibility(View.GONE);
            heroHeadline.setText(R.string.home_hero_empty);
            heroSub.setText(R.string.home_hero_empty_sub);
            heroSub.setVisibility(View.VISIBLE);
            heroDetail.setVisibility(View.GONE);
            return;
        }
        heroDetail.setVisibility(View.VISIBLE);

        // 오늘의 한 줄: 이유만 크게 보여 주고(어떤 말이든 어색하지 않게), 앱과 시간은 아랫줄에
        if (today.topPackage != null) {
            heroLabel.setVisibility(View.VISIBLE);
            tintDot(heroDot, colors.colorOf(today.topReasonKey));
            heroHeadline.setText(today.topReasonLabel);
            heroSub.setText(getString(R.string.home_hero_sub,
                    appLabels.label(today.topPackage), TimeFormat.duration(today.topMs)));
            heroSub.setVisibility(View.VISIBLE);
        } else {
            heroLabel.setVisibility(View.GONE);
            heroDot.setVisibility(View.GONE);
            heroHeadline.setText(R.string.home_hero_no_reason);
            heroSub.setVisibility(View.GONE);
        }

        // "오늘 총 3시간 5분" (시간만 굵게) · "42회 실행"
        SpannableStringBuilder total = new SpannableStringBuilder(getString(R.string.home_total_prefix)).append(" ");
        int from = total.length();
        total.append(TimeFormat.duration(today.totalMs));
        total.setSpan(new StyleSpan(Typeface.BOLD), from, total.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        totalTime.setText(total);
        totalCount.setText(getString(R.string.home_total_count, today.count));

        // 이유 비율 막대
        List<StackedBarView.Segment> segments = new ArrayList<>();
        for (HomeModel.Bucket b : today.buckets) {
            segments.add(new StackedBarView.Segment(b.totalMs, colors.colorOf(b.key)));
        }
        reasonBar.setSegments(segments);

        // 이유 목록: 한 줄에 두 칸씩
        LayoutInflater inflater = getLayoutInflater();
        legendRows.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < today.buckets.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(requireContext());
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) params.topMargin = dp(10);
                legendRows.addView(row, params);
            }
            HomeModel.Bucket b = today.buckets.get(i);
            View cell = inflater.inflate(R.layout.item_legend_cell, row, false);
            tintDot(cell.findViewById(R.id.legendDot), colors.colorOf(b.key));
            ((TextView) cell.findViewById(R.id.legendLabel)).setText(b.label);
            ((TextView) cell.findViewById(R.id.legendValue)).setText(TimeFormat.duration(b.totalMs));
            if (i % 2 == 1) ((LinearLayout.LayoutParams) cell.getLayoutParams()).leftMargin = dp(16);
            row.addView(cell);
        }
        // 칸이 홀수 개면 마지막 줄 오른쪽을 빈칸으로 채워 폭을 맞춘다
        if (today.buckets.size() % 2 == 1 && row != null) {
            View filler = new View(requireContext());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, 1, 1f);
            params.leftMargin = dp(16);
            row.addView(filler, params);
        }
    }

    private void renderFillCard(HomeModel.Today today) {
        int empty = today.unanswered.size();
        fillCard.setVisibility(empty > 0 ? View.VISIBLE : View.GONE);
        fillTitle.setText(getString(R.string.home_fill_title, empty));
    }

    private void renderRecent(ReasonColors colors) {
        Map<Long, String> labels = new HashMap<>();
        for (Reason r : reasons) labels.put(r.id, r.label);

        int count = Math.min(RECENT_COUNT, weekSessions.size());
        recentTitle.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        recentList.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        recentList.removeAllViews();

        LayoutInflater inflater = getLayoutInflater();
        for (int i = 0; i < count; i++) {
            final UsageSession s = weekSessions.get(i);
            View row = inflater.inflate(R.layout.item_recent_row, recentList, false);

            ((TextView) row.findViewById(R.id.recentTime)).setText(timeLabel(s.startTime));
            ((TextView) row.findViewById(R.id.recentApp)).setText(appLabels.label(s.packageName));
            ((TextView) row.findViewById(R.id.recentDuration)).setText(
                    s.endTime == null ? getString(R.string.home_recent_running) : TimeFormat.duration(s.durationMs));

            View dot = row.findViewById(R.id.recentDot);
            TextView reason = row.findViewById(R.id.recentReason);
            long key = HomeModel.keyOf(s);
            if (key == HomeModel.KEY_MEMO) {
                reason.setText(s.memo.trim());                    // 직접 쓴 글을 그대로 보여 준다
                tintDot(dot, colors.colorOf(key));
            } else if (key != HomeModel.KEY_NONE) {
                reason.setText(HomeModel.labelOf(key, labels));
                tintDot(dot, colors.colorOf(key));
            } else if (HomeModel.isFillable(s, tracked)) {
                // 이유 없는 기록은 눌러서 바로 채울 수 있다
                dot.setVisibility(View.GONE);
                reason.setText(R.string.home_recent_fill);
                reason.setTextColor(ContextCompat.getColor(requireContext(), R.color.app_accent_text));
                row.setOnClickListener(v -> startActivity(
                        new Intent(requireContext(), FillEmptyActivity.class)
                                .putExtra(FillEmptyActivity.EXTRA_SESSION_ID, s.id)));
            } else {
                dot.setVisibility(View.GONE);
                TrackedApp app = tracked.get(s.packageName);
                boolean timeOnly = app != null && !app.popupEnabled;
                reason.setText(timeOnly ? R.string.home_recent_time_only : R.string.home_recent_none);
            }

            if (i == count - 1) row.findViewById(R.id.recentDivider).setVisibility(View.GONE);
            recentList.addView(row);
        }
    }

    // ---------- 도우미 ----------

    /** 오늘이면 "오후 4:12", 어제면 "어제 오후 4:12", 그 전이면 "11/16 오후 4:12" */
    private String timeLabel(long millis) {
        String time = new SimpleDateFormat("a h:mm", Locale.KOREAN).format(new Date(millis));
        if (millis >= todayStart) return time;
        if (millis >= TimeRanges.startOfDay(1)) return getString(R.string.home_yesterday) + "\n" + time;
        return new SimpleDateFormat("M/d", Locale.KOREAN).format(new Date(millis)) + "\n" + time;
    }

    private static void tintDot(View dot, int color) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        dot.setBackground(circle);
        dot.setVisibility(View.VISIBLE);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
