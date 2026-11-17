package com.example.whyopen.home;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;

import com.example.whyopen.AppPrefs;
import com.example.whyopen.R;
import com.example.whyopen.data.Reason;
import com.example.whyopen.data.TrackedApp;
import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.data.UsageSession;
import com.example.whyopen.stats.AppLabels;
import com.example.whyopen.stats.TimeFormat;
import com.example.whyopen.stats.TimeRanges;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 빈 기록 채우기. 이유 없이 남은 기록을 하나씩 보여 주고, 팝업과 같은 선택지로 이유를 채운다.
 *  - 선택지를 누르면 저장하고 바로 다음 기록으로 넘어간다
 *  - 직접 쓰기: 짧은 글을 적어 저장한다
 *  - 이 기록은 넘기기: 저장하지 않고 다음 기록으로 넘어간다
 *
 * 홈의 '채우기' 버튼으로 열면 오늘의 빈 기록 전체를,
 * 최근 기록의 '이유 없음 · 채우기'로 열면 그 기록 하나만 다룬다.
 */
public class FillEmptyActivity extends AppCompatActivity {

    /** 이 값이 있으면 그 기록 하나만 채운다 */
    public static final String EXTRA_SESSION_ID = "session_id";

    private UsageRepository repo;
    private AppLabels appLabels;

    private List<Reason> reasons;
    private final List<UsageSession> queue = new ArrayList<>();   // 채울 기록 (화면을 여는 순간에 정해 둔다)
    private int index;

    private TextView progressText, appName, when;
    private ProgressBar progress;
    private ImageView appIcon;
    private LinearLayout reasonRows;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_fill_empty);
        // 바탕이 밝으므로 상단바 아이콘을 어둡게
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView()).setAppearanceLightNavigationBars(true);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.fillRoot), (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });

        progressText = findViewById(R.id.fillProgressText);
        progress = findViewById(R.id.fillProgress);
        appIcon = findViewById(R.id.fillAppIcon);
        appName = findViewById(R.id.fillAppName);
        when = findViewById(R.id.fillWhen);
        reasonRows = findViewById(R.id.fillReasonRows);

        findViewById(R.id.fillBack).setOnClickListener(v -> finish());
        findViewById(R.id.fillSkip).setOnClickListener(v -> next());

        repo = UsageRepository.getInstance(this);
        appLabels = new AppLabels(this);
        load();
    }

    /** 이유 선택지 → 추적 앱 → 기록 순으로 한 번씩 읽어 채울 목록을 만든다 */
    private void load() {
        repo.getReasons(list -> {
            reasons = list;
            observeOnce(repo.observeTrackedApps(), apps -> {
                Map<String, TrackedApp> tracked = new HashMap<>();
                for (TrackedApp app : apps) tracked.put(app.packageName, app);
                appLabels.setTrackedApps(apps);

                observeOnce(repo.observeSessions(TimeRanges.startOfDay(6), TimeRanges.endOfToday()), sessions -> {
                    long only = getIntent().getLongExtra(EXTRA_SESSION_ID, -1L);
                    long todayStart = TimeRanges.startOfDay(0);
                    for (UsageSession s : sessions) {
                        if (!HomeModel.isFillable(s, tracked)) continue;
                        if (only >= 0 ? s.id == only : s.startTime >= todayStart) queue.add(s);
                    }
                    if (queue.isEmpty()) {
                        Toast.makeText(this, R.string.fill_nothing, Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    progress.setMax(queue.size());
                    show();
                });
            });
        });
    }

    /** LiveData의 첫 값만 받고 관찰을 끊는다 (채우는 도중 목록이 바뀌어 순서가 흔들리지 않게) */
    private <T> void observeOnce(LiveData<T> source, Observer<T> onValue) {
        source.observe(this, new Observer<T>() {
            @Override
            public void onChanged(T value) {
                source.removeObserver(this);
                onValue.onChanged(value);
            }
        });
    }

    private void show() {
        UsageSession s = queue.get(index);
        progressText.setText(getString(R.string.fill_progress, queue.size(), index + 1));
        progress.setProgress(index + 1);

        Drawable icon = appLabels.icon(s.packageName);
        appIcon.setImageDrawable(icon);
        appName.setText(appLabels.label(s.packageName));
        when.setText(getString(R.string.fill_when, whenLabel(s.startTime), TimeFormat.duration(s.durationMs)));

        buildReasonGrid(s);
    }

    /** 팝업과 같은 모양: 한 줄에 두 개씩, 마지막 칸은 '+ 직접 쓰기' */
    private void buildReasonGrid(UsageSession session) {
        LayoutInflater inflater = getLayoutInflater();
        reasonRows.removeAllViews();
        int gap = dp(8);
        int cellCount = reasons.size() + 1;
        LinearLayout row = null;
        for (int i = 0; i < cellCount; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rowParams.topMargin = gap;
                reasonRows.addView(row, rowParams);
            }
            TextView chip = (TextView) inflater.inflate(R.layout.item_reason_chip, row, false);
            if (i % 2 == 1) ((LinearLayout.LayoutParams) chip.getLayoutParams()).leftMargin = gap;

            if (i < reasons.size()) {
                final Reason reason = reasons.get(i);
                chip.setText(reason.label);
                chip.setOnClickListener(v -> {
                    repo.saveReason(session.id, reason.id, null);
                    next();
                });
            } else {
                chip.setText(R.string.popup_write);
                chip.setBackgroundResource(R.drawable.bg_reason_chip_outline);
                chip.setOnClickListener(v -> askMemo(session));
            }
            row.addView(chip);
        }
        if (cellCount % 2 == 1 && row != null) {
            View filler = new View(this);
            LinearLayout.LayoutParams fillerParams = new LinearLayout.LayoutParams(0, 1, 1f);
            fillerParams.leftMargin = gap;
            row.addView(filler, fillerParams);
        }
    }

    /** 직접 쓰기: 짧은 글을 받아 메모로 저장한다 */
    private void askMemo(UsageSession session) {
        final EditText input = new EditText(this);
        input.setHint(R.string.popup_write_hint);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setMaxLines(1);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(AppPrefs.MAX_MEMO_LENGTH)});

        FrameLayout box = new FrameLayout(this);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.leftMargin = dp(24);
        params.rightMargin = dp(24);
        params.topMargin = dp(8);
        box.addView(input, params);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.fill_write_title)
                .setView(box)
                .setPositiveButton(R.string.popup_save, (dialog, which) -> {
                    String text = input.getText().toString().trim();
                    if (text.isEmpty()) return;   // 빈 글이면 저장하지 않고 그대로 둔다
                    repo.saveMemoOnly(session.id, text);
                    next();
                })
                .setNegativeButton(R.string.settings_cancel, null)
                .show();
    }

    private void next() {
        index++;
        if (index >= queue.size()) {
            Toast.makeText(this, R.string.fill_done, Toast.LENGTH_SHORT).show();
            finish();
        } else {
            show();
        }
    }

    /** "오늘 오후 2:31", "어제 오후 2:31", "11/16 오후 2:31" */
    private String whenLabel(long millis) {
        String time = new SimpleDateFormat("a h:mm", Locale.KOREAN).format(new Date(millis));
        if (millis >= TimeRanges.startOfDay(0)) return getString(R.string.home_title) + " " + time;
        if (millis >= TimeRanges.startOfDay(1)) return getString(R.string.home_yesterday) + " " + time;
        return new SimpleDateFormat("M/d", Locale.KOREAN).format(new Date(millis)) + " " + time;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
