package com.example.whyopen.setup;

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
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.whyopen.R;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageRepository;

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
 * 앱 추가. 설치된 앱을 최근 7일 사용 시간이 긴 순으로 보여 주고, 누르면 추적 앱에 넣는다.
 * (처음 넣을 때는 '켤 때 이유 묻기'가 켜진 상태. 끄는 것은 추적 앱 화면에서)
 *
 * 추적 앱 화면의 '앱 추가'와 온보딩 2단계에서 연다.
 */
public class AddAppsActivity extends AppCompatActivity {

    /** 온보딩에서 열었을 때 true → 아래 버튼이 '다음'이 되고, 앱을 하나 이상 골라야 넘어감 */
    public static final String EXTRA_ONBOARDING = "onboarding";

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
        setContentView(R.layout.activity_add_apps);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.addRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        repo = UsageRepository.getInstance(this);
        progress = findViewById(R.id.progress);
        findViewById(R.id.addBack).setOnClickListener(v -> finish());

        findViewById(R.id.appListCard).setClipToOutline(true);   // 목록이 카드의 둥근 모서리 밖으로 나가지 않게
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

        // DB의 추적 앱 목록이 바뀔 때마다 '추가됨' 표시를 다시 그린다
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
        Map<String, Long> usage = AppUsage.recent(context);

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
            Long ms = usage.get(pkg);
            row.usageMs = ms == null ? 0 : ms;
            list.add(row);
        }

        // 많이 쓴 순, 같으면 이름순
        Collections.sort(list, (a, b) -> {
            if (a.usageMs != b.usageMs) return Long.compare(b.usageMs, a.usageMs);
            return a.label.compareToIgnoreCase(b.label);
        });
        return list;
    }

    // ---------- 목록 ----------

    private class AppAdapter extends RecyclerView.Adapter<AppHolder> {

        @NonNull
        @Override
        public AppHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_add_app, parent, false);
            return new AppHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull AppHolder h, int position) {
            final AppRow row = rows.get(position);
            final boolean added = tracked.containsKey(row.packageName);

            h.icon.setImageDrawable(row.icon);
            h.name.setText(row.label);
            h.usage.setText(AppUsage.format(AddAppsActivity.this, row.usageMs));

            // 넣은 앱은 '추가됨'으로 바뀌고, 다시 누르면 뺀다
            h.action.setText(added ? R.string.add_apps_added : R.string.add_apps_add);
            h.action.setSelected(added);
            h.action.setTextColor(ContextCompat.getColor(AddAppsActivity.this,
                    added ? R.color.app_muted : android.R.color.white));
            h.itemView.setOnClickListener(v -> {
                if (added) {
                    TrackedApp current = tracked.get(row.packageName);
                    if (current != null) repo.removeTrackedApp(current);
                } else {
                    repo.setTrackedApp(row.packageName, row.label, true);
                }
            });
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
        final TextView action;

        AppHolder(View view) {
            super(view);
            icon = view.findViewById(R.id.appIcon);
            name = view.findViewById(R.id.appName);
            usage = view.findViewById(R.id.appUsage);
            action = view.findViewById(R.id.appAction);
        }
    }
}
