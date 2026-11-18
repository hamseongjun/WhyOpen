package com.example.whyopen;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;

import com.example.whyopen.home.HomeFragment;
import com.example.whyopen.popup.WatchService;
import com.example.whyopen.report.WeeklyReport;
import com.example.whyopen.setup.OnboardingActivity;
import com.example.whyopen.setup.PermissionHelper;
import com.example.whyopen.setup.SettingsFragment;
import com.example.whyopen.stats.StatsFragment;

/**
 * 앱의 틀. 아래쪽 탭(홈 · 통계 · 설정)을 누르면 위쪽 화면만 바뀐다.
 * 첫 실행이거나 필수 권한이 꺼져 있으면 온보딩으로 보낸다.
 */
public class MainActivity extends AppCompatActivity {

    /** 주간 리포트 알림을 눌러 열었을 때: 통계 탭을 바로 보여 준다 */
    public static final String EXTRA_OPEN_STATS = "open_stats";

    private static final String STATE_TAB = "tab";
    private static final int TAB_HOME = 0;
    private static final int TAB_STATS = 1;
    private static final int TAB_SETTINGS = 2;

    private int currentTab = TAB_HOME;
    private View[] tabViews;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!AppPrefs.isOnboardingDone(this) || !PermissionHelper.hasRequired(this)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        WatchService.start(this);   // 이미 켜져 있으면 아무 일도 없다
        WeeklyReport.schedule(this);   // 주간 리포트 알림 예약 (이미 걸려 있으면 같은 것으로 덮어쓴다)

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        // 바탕이 밝으므로 상단바·내비게이션 바의 아이콘을 어둡게
        WindowInsetsControllerCompat bars =
                WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        bars.setAppearanceLightStatusBars(true);
        bars.setAppearanceLightNavigationBars(true);

        // 상태바만큼 위 화면을 내리고, 내비게이션 바만큼 하단 탭을 올린다
        final View content = findViewById(R.id.tabContent);
        final View tabBar = findViewById(R.id.tabBar);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.mainRoot), (v, insets) -> {
            Insets system = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            content.setPadding(system.left, system.top, system.right, 0);
            tabBar.setPadding(system.left, 0, system.right, system.bottom);
            return insets;
        });

        tabViews = new View[]{
                findViewById(R.id.tabHome), findViewById(R.id.tabStats), findViewById(R.id.tabSettings)};
        for (int i = 0; i < tabViews.length; i++) {
            final int tab = i;
            tabViews[i].setOnClickListener(v -> selectTab(tab));
        }

        if (savedInstanceState == null) {
            showTab(getIntent().getBooleanExtra(EXTRA_OPEN_STATS, false) ? TAB_STATS : TAB_HOME);
        } else {
            // 화면 회전 등으로 다시 만들어진 경우: 화면은 시스템이 되살리므로 탭 표시만 맞춘다
            currentTab = savedInstanceState.getInt(STATE_TAB, TAB_HOME);
            markSelected();
        }
    }

    /** 앱이 이미 떠 있을 때 주간 리포트 알림을 누른 경우 */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (tabViews != null && intent.getBooleanExtra(EXTRA_OPEN_STATS, false)) selectTab(TAB_STATS);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_TAB, currentTab);
    }

    private void selectTab(int tab) {
        if (tab != currentTab) showTab(tab);
    }

    private void showTab(int tab) {
        currentTab = tab;
        Fragment fragment;
        if (tab == TAB_STATS) fragment = new StatsFragment();
        else if (tab == TAB_SETTINGS) fragment = new SettingsFragment();
        else fragment = new HomeFragment();
        getSupportFragmentManager().beginTransaction()
                .replace(R.id.tabContent, fragment)
                .commit();
        markSelected();
    }

    private void markSelected() {
        for (int i = 0; i < tabViews.length; i++) tabViews[i].setSelected(i == currentTab);
    }
}
