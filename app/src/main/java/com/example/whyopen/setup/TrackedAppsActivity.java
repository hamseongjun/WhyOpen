package com.example.whyopen.setup;

import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.whyopen.R;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageRepository;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 추적 앱 고르기.
 * - 설치된 앱을 최근 7일 사용 시간이 긴 순으로 보여 준다
 * - 스위치: 이 앱의 사용 시간을 기록할지
 * - 체크박스: 기록하는 앱 중 이유 팝업을 띄울지 (예: 카카오톡은 시간만 기록)
 */
public class TrackedAppsActivity extends AppCompatActivity {

    /** 온보딩에서 열었을 때 true → 아래 버튼이 '다음'이 되고, 앱을 하나 이상 골라야 넘어감 */
    public static final String EXTRA_ONBOARDING = "onboarding";

    private static final long WEEK_MS = 7L * 24 * 60 * 60 * 1000;

    /** 화면에 보여 줄 앱 한 줄 */
    private static class AppRow {
        String packageName;
        String label;
        Drawable icon;
        long usageMs;   // 최근 7일 사용 시간
    }

    private UsageRepository repo;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final List<AppRow> rows = new ArrayList<>();
    /** DB에 저장된 추적 앱 (패키지 이름 → 추적 앱) */
    private final Map<String, TrackedApp> tracked = new HashMap<>();
    private AppAdapter adapter;
    private View progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_tracked_apps);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.trackedRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        repo = UsageRepository.getInstance(this);
        progress = findViewById(R.id.progress);

        RecyclerView list = findViewById(R.id.appList);
        list.setLayoutManager(new LinearLayoutManager(this));
        adapter = new AppAdapter();
        list.setAdapter(adapter);

        boolean onboarding = getIntent().getBooleanExtra(EXTRA_ONBOARDING, false);
        Button btnDone = findViewById(R.id.btnDone);
        btnDone.setText(onboarding ? R.string.onboarding_next : R.string.tracked_done);
        btnDone.setOnClickListener(v -> {
            if (onboarding && tracked.isEmpty()) {
                Toast.makeText(this, R.string.tracked_need_one, Toast.LENGTH_SHORT).show();
                return;
            }
            setResult(RESULT_OK);
            finish();
        });

        // DB의 추적 앱 목록이 바뀔 때마다 화면을 다시 그린다
        repo.observeTrackedApps().observe(this, apps -> {
            tracked.clear();
            for (TrackedApp app : apps) tracked.put(app.packageName, app);
            adapter.notifyDataSetChanged();
        });

        loadInstalledApps();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loader.shutdownNow();
    }

    /** 설치된 앱 목록과 사용 시간은 읽는 데 시간이 걸려 백그라운드에서 읽는다 */
    private void loadInstalledApps() {
        progress.setVisibility(View.VISIBLE);
        final Context app = getApplicationContext();
        loader.execute(() -> {
            List<AppRow> loaded = queryInstalledApps(app);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                rows.clear();
                rows.addAll(loaded);
                progress.setVisibility(View.GONE);
                adapter.notifyDataSetChanged();
            });
        });
    }

    private static List<AppRow> queryInstalledApps(Context context) {
        PackageManager pm = context.getPackageManager();

        // 홈 화면에 아이콘이 있는(직접 켤 수 있는) 앱만
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(launcher, 0);

        // 최근 7일 앱별 사용 시간 (사용 정보 접근 권한이 없으면 빈 결과)
        Map<String, UsageStats> usage = Collections.emptyMap();
        UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (usm != null) {
            long now = System.currentTimeMillis();
            Map<String, UsageStats> result = usm.queryAndAggregateUsageStats(now - WEEK_MS, now);
            if (result != null) usage = result;
        }

        List<AppRow> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo info : infos) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(context.getPackageName())) continue;   // 우리 앱은 제외
            if (!seen.add(pkg)) continue;                         // 아이콘이 여러 개인 앱은 한 번만
            AppRow row = new AppRow();
            row.packageName = pkg;
            row.label = String.valueOf(info.loadLabel(pm));
            row.icon = info.loadIcon(pm);
            UsageStats stats = usage.get(pkg);
            row.usageMs = stats == null ? 0 : stats.getTotalTimeInForeground();
            list.add(row);
        }

        // 많이 쓴 순, 같으면 이름순
        Collections.sort(list, (a, b) -> {
            if (a.usageMs != b.usageMs) return Long.compare(b.usageMs, a.usageMs);
            return a.label.compareToIgnoreCase(b.label);
        });
        return list;
    }

    private String formatUsage(long ms) {
        long minutes = ms / 60000;
        if (minutes <= 0) return getString(R.string.tracked_usage_none);
        long h = minutes / 60;
        long m = minutes % 60;
        if (h > 0) return getString(R.string.tracked_usage_hm, h, m);
        return getString(R.string.tracked_usage_m, m);
    }

    // ---------- 목록 ----------

    private class AppAdapter extends RecyclerView.Adapter<AppHolder> {

        @NonNull
        @Override
        public AppHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_tracked_app, parent, false);
            return new AppHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull AppHolder h, int position) {
            AppRow row = rows.get(position);
            TrackedApp saved = tracked.get(row.packageName);
            boolean isTracked = saved != null;

            h.icon.setImageDrawable(row.icon);
            h.name.setText(row.label);
            h.usage.setText(formatUsage(row.usageMs));

            // 화면을 다시 그릴 때 리스너가 잘못 불리지 않게, 값을 넣기 전에 리스너를 뗀다
            h.track.setOnCheckedChangeListener(null);
            h.popup.setOnCheckedChangeListener(null);

            h.track.setChecked(isTracked);
            h.popup.setVisibility(isTracked ? View.VISIBLE : View.GONE);
            h.popup.setChecked(isTracked && saved.popupEnabled);

            h.track.setOnCheckedChangeListener((button, checked) -> {
                if (checked) {
                    repo.setTrackedApp(row.packageName, row.label, true);   // 처음엔 팝업도 켠 상태
                } else {
                    TrackedApp current = tracked.get(row.packageName);
                    if (current != null) repo.removeTrackedApp(current);
                }
            });
            h.popup.setOnCheckedChangeListener((button, checked) ->
                    repo.setTrackedApp(row.packageName, row.label, checked));
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }
    }

    private static class AppHolder extends RecyclerView.ViewHolder {
        final ImageView icon;
        final TextView name;
        final TextView usage;
        final MaterialSwitch track;
        final CheckBox popup;

        AppHolder(View view) {
            super(view);
            icon = view.findViewById(R.id.appIcon);
            name = view.findViewById(R.id.appName);
            usage = view.findViewById(R.id.appUsage);
            track = view.findViewById(R.id.switchTrack);
            popup = view.findViewById(R.id.checkPopup);
        }
    }
}
