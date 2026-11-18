package com.example.whyopen.setup;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.whyopen.R;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.stats.AppLabels;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 추적 앱. 지금 사용 시간을 기록하는 앱만 보여 준다.
 *  - 스위치: 이 앱을 켤 때 이유를 물을지 (끄면 시간만 기록)
 *  - × 버튼: 추적에서 뺀다
 *  - 맨 아래 '앱 추가': 설치된 앱 목록에서 골라 넣는다
 */
public class TrackedAppsActivity extends AppCompatActivity {

    private UsageRepository repo;
    private AppLabels appLabels;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private List<TrackedApp> apps = new ArrayList<>();
    private Map<String, Long> usage = new HashMap<>();   // 최근 7일 사용 시간 (정렬·표시용)
    private LinearLayout list;
    private View columnLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_tracked_apps);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.trackedRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        repo = UsageRepository.getInstance(this);
        appLabels = new AppLabels(this);
        list = findViewById(R.id.trackedList);
        columnLabel = findViewById(R.id.trackedColumnLabel);
        findViewById(R.id.trackedBack).setOnClickListener(v -> finish());

        repo.observeTrackedApps().observe(this, tracked -> {
            apps = tracked;
            appLabels.setTrackedApps(tracked);
            render();
        });

        // 사용 시간은 읽는 데 시간이 걸려 백그라운드에서 읽고, 도착하면 순서를 다시 잡는다
        loader.execute(() -> {
            Map<String, Long> recent = AppUsage.recent(getApplicationContext());
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                usage = recent;
                render();
            });
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loader.shutdownNow();
    }

    private long usageOf(TrackedApp app) {
        Long ms = usage.get(app.packageName);
        return ms == null ? 0 : ms;
    }

    private void render() {
        // 많이 쓴 순, 같으면 이름순
        List<TrackedApp> sorted = new ArrayList<>(apps);
        Collections.sort(sorted, (a, b) -> {
            long ua = usageOf(a), ub = usageOf(b);
            if (ua != ub) return Long.compare(ub, ua);
            return String.valueOf(a.label).compareToIgnoreCase(String.valueOf(b.label));
        });

        columnLabel.setVisibility(sorted.isEmpty() ? View.GONE : View.VISIBLE);
        LayoutInflater inflater = getLayoutInflater();
        list.removeAllViews();
        for (final TrackedApp app : sorted) {
            View row = inflater.inflate(R.layout.item_tracked_app, list, false);
            ((ImageView) row.findViewById(R.id.appIcon)).setImageDrawable(appLabels.icon(app.packageName));
            ((TextView) row.findViewById(R.id.appName)).setText(app.label);
            ((TextView) row.findViewById(R.id.appUsage)).setText(AppUsage.format(this, usageOf(app)));

            MaterialSwitch ask = row.findViewById(R.id.switchAsk);
            ask.setChecked(app.popupEnabled);
            ask.setContentDescription(getString(R.string.tracked_ask_for, app.label));
            ask.setOnCheckedChangeListener((button, checked) ->
                    repo.setTrackedApp(app.packageName, app.label, checked));

            View remove = row.findViewById(R.id.appRemove);
            remove.setContentDescription(getString(R.string.tracked_remove_for, app.label));
            remove.setOnClickListener(v -> repo.removeTrackedApp(app));
            list.addView(row);
        }

        // 마지막 줄: 앱 추가
        View add = inflater.inflate(R.layout.item_tracked_add, list, false);
        add.setOnClickListener(v -> startActivity(new Intent(this, AddAppsActivity.class)));
        list.addView(add);
    }
}
