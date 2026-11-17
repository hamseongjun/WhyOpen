package com.example.whyopen.setup;

import android.Manifest;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.MainActivity;
import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.popup.WatchService;

/**
 * 첫 실행 때 보여 주는 화면.
 * 1단계: 권한 4개를 이유와 함께 요청하고 허용 여부를 보여 준다
 * 2단계: 추적할 앱 고르기 (TrackedAppsActivity를 띄움)
 * 3단계: 기본 이유 선택지를 확인하고 기록 시작
 */
public class OnboardingActivity extends AppCompatActivity {

    /** 설정 화면에서 열었을 때 true → 권한 상태만 보여 주고 '완료'를 누르면 닫힌다 */
    public static final String EXTRA_PERMISSIONS_ONLY = "permissions_only";

    private static final String STATE_STEP = "step";
    private static final int STEP_PERMISSIONS = 1;
    private static final int STEP_REASONS = 3;

    private int step = STEP_PERMISSIONS;
    private boolean permissionsOnly;

    private View panelPermissions;
    private View panelReasons;
    private View rowUsage, rowOverlay, rowNotification, rowBattery;
    private Button btnNext;
    private TextView tvReasonList;

    /** 알림 권한 요청 창 (Android 13 이상) */
    private final ActivityResultLauncher<String> askNotification =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(),
                    granted -> refreshPermissions());

    /** 2단계(추적 앱 고르기)를 마치고 돌아오면 3단계로 */
    private final ActivityResultLauncher<Intent> pickApps =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) showStep(STEP_REASONS);
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_onboarding);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.onboardingRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        panelPermissions = findViewById(R.id.panelPermissions);
        panelReasons = findViewById(R.id.panelReasons);
        rowUsage = findViewById(R.id.permUsage);
        rowOverlay = findViewById(R.id.permOverlay);
        rowNotification = findViewById(R.id.permNotification);
        rowBattery = findViewById(R.id.permBattery);
        btnNext = findViewById(R.id.btnNext);
        tvReasonList = findViewById(R.id.tvReasonList);

        setupRow(rowUsage, R.string.perm_usage_title, R.string.perm_usage_desc,
                v -> PermissionHelper.openUsageAccessSettings(this));
        setupRow(rowOverlay, R.string.perm_overlay_title, R.string.perm_overlay_desc,
                v -> PermissionHelper.openOverlaySettings(this));
        setupRow(rowNotification, R.string.perm_notification_title, R.string.perm_notification_desc,
                v -> requestNotification());
        setupRow(rowBattery, R.string.perm_battery_title, R.string.perm_battery_desc,
                v -> PermissionHelper.openBatterySettings(this));

        permissionsOnly = getIntent().getBooleanExtra(EXTRA_PERMISSIONS_ONLY, false);
        if (permissionsOnly) {
            btnNext.setText(R.string.tracked_done);
            btnNext.setOnClickListener(v -> finish());
        } else {
            btnNext.setOnClickListener(v -> openAppPicker());
        }

        findViewById(R.id.btnStart).setOnClickListener(v -> finishOnboarding());
        findViewById(R.id.btnBackToApps).setOnClickListener(v -> openAppPicker());

        if (savedInstanceState != null) step = savedInstanceState.getInt(STATE_STEP, STEP_PERMISSIONS);
        showStep(step);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // 설정 화면에서 허용하고 돌아왔을 때 상태를 다시 읽는다
        refreshPermissions();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_STEP, step);
    }

    // ---------- 1단계: 권한 ----------

    private void setupRow(View row, int titleRes, int descRes, View.OnClickListener onAllow) {
        ((TextView) row.findViewById(R.id.permTitle)).setText(titleRes);
        ((TextView) row.findViewById(R.id.permDesc)).setText(descRes);
        row.findViewById(R.id.permButton).setOnClickListener(onAllow);
    }

    private void refreshPermissions() {
        boolean usage = PermissionHelper.hasUsageAccess(this);
        boolean overlay = PermissionHelper.canDrawOverlay(this);
        bindStatus(rowUsage, usage);
        bindStatus(rowOverlay, overlay);
        bindStatus(rowNotification, PermissionHelper.hasNotification(this));
        bindStatus(rowBattery, PermissionHelper.isBatteryUnrestricted(this));
        // 필수 두 개(사용 정보 접근, 다른 앱 위에 표시)가 있어야 다음으로 갈 수 있다
        btnNext.setEnabled(permissionsOnly || (usage && overlay));
    }

    private void bindStatus(View row, boolean granted) {
        TextView status = row.findViewById(R.id.permStatus);
        Button button = row.findViewById(R.id.permButton);
        status.setText(granted ? R.string.perm_status_granted : R.string.perm_status_needed);
        status.setAlpha(granted ? 1f : 0.6f);
        button.setVisibility(granted ? View.GONE : View.VISIBLE);
    }

    private void requestNotification() {
        // Android 13 이상에서 처음 한 번은 시스템 창으로 묻고, 그 뒤로는 설정 화면으로 보낸다
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !AppPrefs.hasAskedNotification(this)) {
            AppPrefs.setAskedNotification(this);
            askNotification.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            PermissionHelper.openNotificationSettings(this);
        }
    }

    // ---------- 2단계: 추적 앱 고르기 ----------

    private void openAppPicker() {
        pickApps.launch(new Intent(this, TrackedAppsActivity.class)
                .putExtra(TrackedAppsActivity.EXTRA_ONBOARDING, true));
    }

    // ---------- 3단계: 기본 이유 확인 ----------

    private void showStep(int newStep) {
        step = newStep;
        panelPermissions.setVisibility(step == STEP_PERMISSIONS ? View.VISIBLE : View.GONE);
        panelReasons.setVisibility(step == STEP_REASONS ? View.VISIBLE : View.GONE);
        if (step == STEP_REASONS) loadReasons();
    }

    private void loadReasons() {
        UsageRepository.getInstance(this).getReasons(reasons -> {
            StringBuilder sb = new StringBuilder();
            for (Reason r : reasons) {
                if (sb.length() > 0) sb.append('\n');
                sb.append("•  ").append(r.label);
            }
            tvReasonList.setText(sb);
        });
    }

    private void finishOnboarding() {
        AppPrefs.setOnboardingDone(this, true);
        WatchService.start(this);
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
