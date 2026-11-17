package com.example.whyopen;

import android.app.Application;

import androidx.appcompat.app.AppCompatDelegate;

/**
 * 앱이 시작될 때 가장 먼저 한 번 실행되는 곳.
 * 지금 화면들은 모두 밝은 바탕으로 설계돼 있어서, 기기가 다크 모드여도 밝은 모드로 고정한다.
 * (설정의 '테마'를 만들 때 이 줄을 설정값으로 바꾸면 된다)
 */
public class WhyOpenApp extends Application {

    @Override
    public void onCreate() {
        super.onCreate();
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
    }
}
