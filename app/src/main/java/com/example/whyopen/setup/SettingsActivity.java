package com.example.whyopen.setup;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.R;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.popup.WatchService;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * 설정 화면.
 *  - 기록 대상: 추적 앱 화면으로 가는 입구
 *  - 팝업 동작: 같은 실행으로 볼 시간, 일시정지 시간
 *  - 알림: 상주 알림에 오늘 기록 수를 보일지
 *  - 기타: 권한 상태 다시 확인
 * 값은 모두 AppPrefs에 저장하고, 팝업·감지 서비스는 거기서 읽는다.
 */
public class SettingsActivity extends AppCompatActivity {

    // 고를 수 있는 값과 화면에 보일 이름 (같은 순서)
    private static final int[] REOPEN_SECONDS = {0, 10, 30, 60, 180};
    private static final String[] REOPEN_LABELS = {"매번 묻기", "10초", "30초", "1분", "3분"};
    private static final int[] PAUSE_MINUTES = {10, 30, 60, 120};
    private static final String[] PAUSE_LABELS = {"10분", "30분", "1시간", "2시간"};

    private View rowTrackedApps, rowReopen, rowPause, rowPermissions;
    private MaterialSwitch switchShowCount;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_settings);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.settingsRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        rowTrackedApps = findViewById(R.id.rowTrackedApps);
        rowReopen = findViewById(R.id.rowReopen);
        rowPause = findViewById(R.id.rowPause);
        rowPermissions = findViewById(R.id.rowPermissions);
        switchShowCount = findViewById(R.id.switchShowCount);

        // ---- 추적 앱 ----
        bindRow(rowTrackedApps, R.string.settings_tracked_apps, 0);
        rowTrackedApps.setOnClickListener(v ->
                startActivity(new Intent(this, TrackedAppsActivity.class)));
        UsageRepository.getInstance(this).observeTrackedApps().observe(this, apps ->
                setValue(rowTrackedApps, getString(R.string.settings_tracked_apps_value, apps.size())));

        // ---- 같은 실행으로 볼 시간 ----
        bindRow(rowReopen, R.string.settings_reopen, R.string.settings_reopen_desc);
        rowReopen.setOnClickListener(v -> pickReopen());

        // ---- 일시정지 시간 ----
        bindRow(rowPause, R.string.settings_pause, R.string.settings_pause_desc);
        rowPause.setOnClickListener(v -> pickPause());

        // ---- 상주 알림에 기록 수 표시 ----
        switchShowCount.setChecked(AppPrefs.isShowCountInNotification(this));
        findViewById(R.id.rowShowCount).setOnClickListener(v -> {
            boolean show = !switchShowCount.isChecked();
            switchShowCount.setChecked(show);
            AppPrefs.setShowCountInNotification(this, show);
            WatchService.start(this);   // 서비스가 알림 문구를 다시 그리게 한다
        });

        // ---- 권한 상태 ----
        bindRow(rowPermissions, R.string.settings_permissions, 0);
        rowPermissions.setOnClickListener(v ->
                startActivity(new Intent(this, OnboardingActivity.class)
                        .putExtra(OnboardingActivity.EXTRA_PERMISSIONS_ONLY, true)));

        showValues();
    }

    @Override
    protected void onResume() {
        super.onResume();
        showValues();   // 권한 화면에서 돌아왔을 때 허용 개수를 다시 센다
    }

    /** 저장된 값을 각 줄 오른쪽에 보여 준다 */
    private void showValues() {
        setValue(rowReopen, labelOf(REOPEN_SECONDS, REOPEN_LABELS, AppPrefs.getReopenSeconds(this), "초"));
        setValue(rowPause, labelOf(PAUSE_MINUTES, PAUSE_LABELS, AppPrefs.getPauseMinutes(this), "분"));

        int granted = 0;
        if (PermissionHelper.hasUsageAccess(this)) granted++;
        if (PermissionHelper.canDrawOverlay(this)) granted++;
        if (PermissionHelper.hasNotification(this)) granted++;
        if (PermissionHelper.isBatteryUnrestricted(this)) granted++;
        setValue(rowPermissions, getString(R.string.settings_permissions_value, 4, granted));
    }

    private void pickReopen() {
        int current = indexOf(REOPEN_SECONDS, AppPrefs.getReopenSeconds(this));
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_reopen)
                .setSingleChoiceItems(REOPEN_LABELS, current, (dialog, which) -> {
                    int seconds = REOPEN_SECONDS[which];
                    AppPrefs.setReopenSeconds(this, seconds);
                    // 실제 판단은 DB 창구(UsageRepository)가 하므로 그쪽에도 바로 알려 준다
                    UsageRepository.getInstance(this).setReopenWindowMs(seconds * 1000L);
                    showValues();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void pickPause() {
        int current = indexOf(PAUSE_MINUTES, AppPrefs.getPauseMinutes(this));
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.settings_pause)
                .setSingleChoiceItems(PAUSE_LABELS, current, (dialog, which) -> {
                    AppPrefs.setPauseMinutes(this, PAUSE_MINUTES[which]);
                    showValues();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    // ---------- 도우미 ----------

    private void bindRow(View row, int titleRes, int descRes) {
        ((TextView) row.findViewById(R.id.settingTitle)).setText(titleRes);
        TextView desc = row.findViewById(R.id.settingDesc);
        if (descRes != 0) {
            desc.setText(descRes);
            desc.setVisibility(View.VISIBLE);
        }
    }

    private void setValue(View row, String value) {
        ((TextView) row.findViewById(R.id.settingValue)).setText(value);
    }

    private static int indexOf(int[] values, int value) {
        for (int i = 0; i < values.length; i++) {
            if (values[i] == value) return i;
        }
        return -1;
    }

    /** 목록에 있는 값이면 그 이름을, 없으면 숫자+단위를 돌려준다 */
    private static String labelOf(int[] values, String[] labels, int value, String unit) {
        int index = indexOf(values, value);
        return index >= 0 ? labels[index] : value + unit;
    }
}
