package com.example.whyopen.popup;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 휴대폰을 다시 켰을 때(또는 앱이 업데이트됐을 때) 실행 감지 서비스를 다시 켠다.
 * 이게 없으면 재부팅 뒤에 앱을 직접 열기 전까지 기록이 멈춘다.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            WatchService.start(context);
        }
    }
}
