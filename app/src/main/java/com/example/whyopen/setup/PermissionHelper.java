package com.example.whyopen.setup;

import android.app.AppOpsManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.os.Process;
import android.provider.Settings;

import androidx.core.app.NotificationManagerCompat;

/**
 * 기록에 필요한 권한 4개의 허용 여부를 확인하고, 허용 화면을 여는 도우미.
 * - 사용 정보 접근 (필수): 어떤 앱이 켜졌는지 알기 위해
 * - 다른 앱 위에 표시 (필수): 이유 팝업을 띄우기 위해
 * - 알림 (권장): 기록 중이라는 상주 알림을 보여 주기 위해
 * - 배터리 최적화 제외 (권장): 시스템이 감지 서비스를 끄지 않게
 */
public final class PermissionHelper {

    private PermissionHelper() { }

    // ---------- 허용 여부 ----------

    public static boolean hasUsageAccess(Context context) {
        AppOpsManager ops = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        if (ops == null) return false;
        int mode;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            mode = ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), context.getPackageName());
        } else {
            mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), context.getPackageName());
        }
        return mode == AppOpsManager.MODE_ALLOWED;
    }

    public static boolean canDrawOverlay(Context context) {
        return Settings.canDrawOverlays(context);
    }

    public static boolean hasNotification(Context context) {
        return NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    public static boolean isBatteryUnrestricted(Context context) {
        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
    }

    /** 이 두 개가 없으면 감지도 팝업도 할 수 없다 */
    public static boolean hasRequired(Context context) {
        return hasUsageAccess(context) && canDrawOverlay(context);
    }

    // ---------- 허용 화면 열기 ----------

    public static void openUsageAccessSettings(Context context) {
        // 기기에 따라 우리 앱 항목으로 바로 가는 주소를 못 여는 경우가 있어 목록 화면으로 대비
        if (!tryStart(context, new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, packageUri(context)))) {
            tryStart(context, new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
        }
    }

    public static void openOverlaySettings(Context context) {
        if (!tryStart(context, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(context)))) {
            tryStart(context, new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        }
    }

    public static void openNotificationSettings(Context context) {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.getPackageName());
        if (!tryStart(context, intent)) {
            tryStart(context, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)));
        }
    }

    public static void openBatterySettings(Context context) {
        Intent ask = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context));
        if (!tryStart(context, ask)) {
            tryStart(context, new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    private static Uri packageUri(Context context) {
        return Uri.parse("package:" + context.getPackageName());
    }

    private static boolean tryStart(Context context, Intent intent) {
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException e) {
            return false;
        }
    }
}
