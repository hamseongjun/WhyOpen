package com.example.whyopen;

import android.content.Intent;
import android.os.Bundle;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.whyopen.data.UsageRepository;
import com.example.whyopen.popup.WatchService;
import com.example.whyopen.setup.OnboardingActivity;
import com.example.whyopen.setup.PermissionHelper;
import com.example.whyopen.setup.TrackedAppsActivity;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // [설정·팝업 담당] 첫 실행이거나 필수 권한이 꺼져 있으면 온보딩부터 보여 준다
        if (!AppPrefs.isOnboardingDone(this) || !PermissionHelper.hasRequired(this)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        // [설정·팝업 담당] 실행 감지 서비스를 켠다 (이미 켜져 있으면 아무 일도 없다)
        WatchService.start(this);

        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // [설정·팝업 담당] 임시 버튼: 홈 화면이 만들어지면 설정 화면으로 옮긴다
        findViewById(R.id.btnTrackedApps).setOnClickListener(v ->
                startActivity(new Intent(this, TrackedAppsActivity.class)));

    }
}