package com.example.whyopen;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.example.whyopen.popup.WatchService;
import com.example.whyopen.setup.OnboardingActivity;
import com.example.whyopen.setup.PermissionHelper;
import com.example.whyopen.stats.DashboardActivity;

/**
 * 앱 아이콘을 누르면 가장 먼저 실행되는 길잡이. 자기 화면은 없고, 상태를 보고 알맞은 화면으로 보낸다.
 *  - 첫 실행이거나 필수 권한이 꺼져 있으면 → 온보딩
 *  - 그 외 → 실행 감지 서비스를 켜고 대시보드(첫 화면)
 */
public class MainActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (!AppPrefs.isOnboardingDone(this) || !PermissionHelper.hasRequired(this)) {
            startActivity(new Intent(this, OnboardingActivity.class));
        } else {
            WatchService.start(this);   // 이미 켜져 있으면 아무 일도 없다
            // 대시보드가 이미 떠 있으면 새로 만들지 않고 그 화면으로 돌아간다
            startActivity(new Intent(this, DashboardActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        }
        finish();
    }
}
