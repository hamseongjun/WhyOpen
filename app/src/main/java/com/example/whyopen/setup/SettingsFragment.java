package com.example.whyopen.setup;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.popup.WatchService;
import com.example.whyopen.report.WeeklyReport;
import com.example.whyopen.stats.AppLabels;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.timepicker.MaterialTimePicker;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 설정 탭.
 *  - 기록 켜기: 끄면 다시 켤 때까지 감지·팝업·기록을 모두 멈춘다
 *  - 기록 대상: 추적 앱 · 이유 선택지 화면으로 가는 입구
 *  - 팝업 동작: 같은 실행으로 볼 시간, 일시정지 시간
 *  - 알림: 상단바 위젯(기록 중 알림)에 오늘 기록 횟수를 보일지, 주간 리포트 알림의 요일·시각
 *  - 데이터: 기록을 CSV 파일로 내보내기, 기록 모두 지우기
 *  - 기타: 권한 상태 다시 확인
 * 값은 모두 AppPrefs에 저장하고, 팝업·감지 서비스는 거기서 읽는다.
 */
public class SettingsFragment extends Fragment {

    // 고를 수 있는 값과 화면에 보일 이름 (같은 순서)
    private static final int[] REOPEN_SECONDS = {0, 10, 30, 60, 180};
    private static final String[] REOPEN_LABELS = {"매번 묻기", "10초", "30초", "1분", "3분"};
    private static final int[] PAUSE_MINUTES = {10, 30, 60, 120};
    private static final String[] PAUSE_LABELS = {"10분", "30분", "1시간", "2시간"};

    private static final String[] DAY_NAMES = {"월요일", "화요일", "수요일", "목요일", "금요일", "토요일", "일요일"};

    private View rowTrackedApps, rowReasons, rowReopen, rowPause, rowWeekly, rowExport, rowDeleteAll, rowPermissions;
    private AppLabels appLabels;

    /** 내보낼 파일을 어디에 저장할지 고르는 시스템 화면 */
    private final ActivityResultLauncher<String> pickExportFile =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("text/csv"), this::exportTo);
    private MaterialSwitch switchShowCount, switchRecording;

    public SettingsFragment() {
        super(R.layout.fragment_settings);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        rowTrackedApps = view.findViewById(R.id.rowTrackedApps);
        rowReopen = view.findViewById(R.id.rowReopen);
        rowPause = view.findViewById(R.id.rowPause);
        rowPermissions = view.findViewById(R.id.rowPermissions);
        rowReasons = view.findViewById(R.id.rowReasons);
        rowWeekly = view.findViewById(R.id.rowWeekly);
        rowExport = view.findViewById(R.id.rowExport);
        rowDeleteAll = view.findViewById(R.id.rowDeleteAll);
        appLabels = new AppLabels(requireContext());
        switchShowCount = view.findViewById(R.id.switchShowCount);
        switchRecording = view.findViewById(R.id.switchRecording);

        // ---- 기록 켜기 ----
        switchRecording.setChecked(AppPrefs.isRecordingEnabled(requireContext()));
        view.findViewById(R.id.rowRecording).setOnClickListener(v -> {
            boolean on = !switchRecording.isChecked();
            switchRecording.setChecked(on);
            AppPrefs.setRecordingEnabled(requireContext(), on);
            if (on) WatchService.start(requireContext());   // 감지 서비스를 다시 켠다
            else WatchService.stop(requireContext());       // 감지 서비스를 끈다 (알림도 사라진다)
        });

        // ---- 추적 앱 ----
        bindRow(rowTrackedApps, R.string.settings_tracked_apps, 0);
        rowTrackedApps.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), TrackedAppsActivity.class)));
        UsageRepository.getInstance(requireContext()).observeTrackedApps().observe(getViewLifecycleOwner(), apps -> {
            appLabels.setTrackedApps(apps);
            setValue(rowTrackedApps, getString(R.string.settings_tracked_apps_value, apps.size()));
        });

        // ---- 이유 선택지 ----
        bindRow(rowReasons, R.string.settings_reasons, 0);
        rowReasons.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ReasonsActivity.class)));
        UsageRepository.getInstance(requireContext()).observeReasons().observe(getViewLifecycleOwner(), reasons -> {
            int shown = 0;
            for (Reason r : reasons) if (!r.hidden) shown++;
            setValue(rowReasons, getString(R.string.settings_reasons_value, shown));
        });

        // ---- 주간 리포트 알림 ----
        bindRow(rowWeekly, R.string.settings_weekly, 0);
        rowWeekly.setOnClickListener(v -> pickWeeklyDay());

        // ---- 데이터 ----
        bindRow(rowExport, R.string.settings_export, 0);
        setValue(rowExport, getString(R.string.settings_export_value));
        rowExport.setOnClickListener(v -> pickExportFile.launch(
                "whyopen-" + LocalDate.now() + ".csv"));
        bindRow(rowDeleteAll, R.string.settings_delete_all, 0);
        ((TextView) rowDeleteAll.findViewById(R.id.settingTitle))
                .setTextColor(requireContext().getColor(R.color.app_danger));
        rowDeleteAll.setOnClickListener(v -> confirmDeleteAll());

        // ---- 같은 실행으로 볼 시간 ----
        bindRow(rowReopen, R.string.settings_reopen, R.string.settings_reopen_desc);
        rowReopen.setOnClickListener(v -> pickReopen());

        // ---- 일시정지 시간 ----
        bindRow(rowPause, R.string.settings_pause, R.string.settings_pause_desc);
        rowPause.setOnClickListener(v -> pickPause());

        // ---- 상단바 위젯에 기록 횟수 표시 ----
        switchShowCount.setChecked(AppPrefs.isShowCountInNotification(requireContext()));
        view.findViewById(R.id.rowShowCount).setOnClickListener(v -> {
            boolean show = !switchShowCount.isChecked();
            switchShowCount.setChecked(show);
            AppPrefs.setShowCountInNotification(requireContext(), show);
            WatchService.start(requireContext());   // 서비스가 알림 문구를 다시 그리게 한다
        });

        // ---- 권한 상태 ----
        bindRow(rowPermissions, R.string.settings_permissions, 0);
        rowPermissions.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), OnboardingActivity.class)
                        .putExtra(OnboardingActivity.EXTRA_PERMISSIONS_ONLY, true)));

        showValues();
    }

    @Override
    public void onResume() {
        super.onResume();
        showValues();   // 권한 화면에서 돌아왔을 때 허용 개수를 다시 센다
    }

    /** 저장된 값을 각 줄 오른쪽에 보여 준다 */
    private void showValues() {
        switchRecording.setChecked(AppPrefs.isRecordingEnabled(requireContext()));   // 홈에서 켰을 수 있으므로
        setValue(rowReopen, labelOf(REOPEN_SECONDS, REOPEN_LABELS, AppPrefs.getReopenSeconds(requireContext()), "초"));
        setValue(rowPause, labelOf(PAUSE_MINUTES, PAUSE_LABELS, AppPrefs.getPauseMinutes(requireContext()), "분"));

        int granted = 0;
        if (PermissionHelper.hasUsageAccess(requireContext())) granted++;
        if (PermissionHelper.canDrawOverlay(requireContext())) granted++;
        if (PermissionHelper.hasNotification(requireContext())) granted++;
        if (PermissionHelper.isBatteryUnrestricted(requireContext())) granted++;
        setValue(rowPermissions, getString(R.string.settings_permissions_value, 4, granted));

        if (AppPrefs.isWeeklyReportEnabled(requireContext())) {
            int minutes = AppPrefs.getWeeklyReportMinutes(requireContext());
            int hour = minutes / 60;
            String time = (hour < 12 ? "오전 " : "오후 ") + (hour % 12 == 0 ? 12 : hour % 12)
                    + (minutes % 60 == 0 ? "시" : "시 " + minutes % 60 + "분");
            setValue(rowWeekly, DAY_NAMES[AppPrefs.getWeeklyReportDay(requireContext()) - 1] + " " + time);
        } else {
            setValue(rowWeekly, getString(R.string.settings_weekly_off));
        }
    }

    // ---------- 주간 리포트 알림 ----------

    /** 요일을 고른다. 맨 위 '끄기'를 고르면 알림을 끈다 */
    private void pickWeeklyDay() {
        String[] items = new String[DAY_NAMES.length + 1];
        items[0] = getString(R.string.settings_weekly_turn_off);
        System.arraycopy(DAY_NAMES, 0, items, 1, DAY_NAMES.length);
        int current = AppPrefs.isWeeklyReportEnabled(requireContext())
                ? AppPrefs.getWeeklyReportDay(requireContext()) : 0;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_weekly)
                .setSingleChoiceItems(items, current, (dialog, which) -> {
                    dialog.dismiss();
                    if (which == 0) {
                        AppPrefs.setWeeklyReportEnabled(requireContext(), false);
                        WeeklyReport.schedule(requireContext());   // 걸어 둔 예약을 지운다
                        showValues();
                    } else {
                        pickWeeklyTime(which);
                    }
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    /** 시각을 고른 뒤 저장하고 다음 알림을 예약한다 */
    private void pickWeeklyTime(int dayOfWeek) {
        int minutes = AppPrefs.getWeeklyReportMinutes(requireContext());
        final MaterialTimePicker picker = new MaterialTimePicker.Builder()
                .setTimeFormat(com.google.android.material.timepicker.TimeFormat.CLOCK_12H)
                .setHour(minutes / 60)
                .setMinute(minutes % 60)
                .setTitleText(DAY_NAMES[dayOfWeek - 1])
                .build();
        picker.addOnPositiveButtonClickListener(v -> {
            if (!isAdded()) return;
            AppPrefs.setWeeklyReportEnabled(requireContext(), true);
            AppPrefs.setWeeklyReportTime(requireContext(), dayOfWeek, picker.getHour() * 60 + picker.getMinute());
            WeeklyReport.schedule(requireContext());
            showValues();
        });
        picker.show(getParentFragmentManager(), "weekly_time");
    }

    // ---------- 데이터 ----------

    /** 고른 위치에 기록 전체를 CSV 파일로 쓴다 */
    private void exportTo(Uri uri) {
        if (uri == null || !isAdded()) return;   // 저장 위치를 고르지 않고 닫음
        final Context app = requireContext().getApplicationContext();
        UsageRepository.getInstance(app).getSessionsWithReasons(0L, Long.MAX_VALUE, (sessions, reasons) -> {
            if (sessions.isEmpty()) {
                Toast.makeText(app, R.string.settings_export_empty, Toast.LENGTH_SHORT).show();
                return;
            }
            final String csv = CsvExport.build(sessions, reasons, appLabels::label, ZoneId.systemDefault());
            // 파일 쓰기는 오래 걸릴 수 있어 화면을 멈추지 않게 따로 돌린다
            new Thread(() -> {
                boolean ok;
                try (OutputStream out = app.getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IOException("파일을 열 수 없음");
                    out.write(csv.getBytes(StandardCharsets.UTF_8));
                    ok = true;
                } catch (IOException | RuntimeException e) {
                    ok = false;
                }
                final boolean success = ok;
                new Handler(Looper.getMainLooper()).post(() -> Toast.makeText(app,
                        success ? app.getString(R.string.settings_export_done, sessions.size())
                                : app.getString(R.string.settings_export_failed),
                        Toast.LENGTH_SHORT).show());
            }).start();
        });
    }

    private void confirmDeleteAll() {
        final Context app = requireContext().getApplicationContext();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_delete_all)
                .setMessage(R.string.settings_delete_all_message)
                .setPositiveButton(R.string.settings_delete_all_confirm, (dialog, which) ->
                        UsageRepository.getInstance(app).deleteAllSessions(() ->
                                Toast.makeText(app, R.string.settings_delete_all_done, Toast.LENGTH_SHORT).show()))
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void pickReopen() {
        int current = indexOf(REOPEN_SECONDS, AppPrefs.getReopenSeconds(requireContext()));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_reopen)
                .setSingleChoiceItems(REOPEN_LABELS, current, (dialog, which) -> {
                    int seconds = REOPEN_SECONDS[which];
                    AppPrefs.setReopenSeconds(requireContext(), seconds);
                    // 실제 판단은 DB 창구(UsageRepository)가 하므로 그쪽에도 바로 알려 준다
                    UsageRepository.getInstance(requireContext()).setReopenWindowMs(seconds * 1000L);
                    showValues();
                    dialog.dismiss();
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void pickPause() {
        int current = indexOf(PAUSE_MINUTES, AppPrefs.getPauseMinutes(requireContext()));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_pause)
                .setSingleChoiceItems(PAUSE_LABELS, current, (dialog, which) -> {
                    AppPrefs.setPauseMinutes(requireContext(), PAUSE_MINUTES[which]);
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
