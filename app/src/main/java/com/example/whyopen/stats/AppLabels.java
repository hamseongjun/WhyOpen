package com.example.whyopen.stats;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;

import com.example.whyopen.data.TrackedApp;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 패키지명 → 앱 이름·아이콘.
 * 1순위: 추적 앱 설정에서 저장한 이름(tracked_app.label)
 * 2순위: PackageManager (Android 11+는 Manifest의 <queries>가 있어야 다른 앱 정보가 보임)
 * 3순위: 패키지명 그대로
 */
public class AppLabels {

    private final PackageManager pm;
    private final Map<String, String> tracked = new HashMap<>();
    private final Map<String, String> cache = new HashMap<>();

    public AppLabels(Context context) {
        pm = context.getPackageManager();
    }

    public void setTrackedApps(List<TrackedApp> apps) {
        tracked.clear();
        for (TrackedApp a : apps) {
            if (a.label != null && !a.label.isEmpty()) tracked.put(a.packageName, a.label);
        }
    }

    public String label(String pkg) {
        String l = tracked.get(pkg);
        if (l != null) return l;
        l = cache.get(pkg);
        if (l != null) return l;
        try {
            ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
            l = pm.getApplicationLabel(info).toString();
        } catch (PackageManager.NameNotFoundException e) {
            l = pkg;   // 삭제된 앱이거나 <queries> 설정이 없어 안 보이는 경우
        }
        cache.put(pkg, l);
        return l;
    }

    /** 찾지 못하면 null */
    public Drawable icon(String pkg) {
        try {
            return pm.getApplicationIcon(pkg);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }
}
