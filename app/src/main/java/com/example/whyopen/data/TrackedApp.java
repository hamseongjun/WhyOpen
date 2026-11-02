package com.example.whyopen.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

/** 추적·팝업 대상으로 지정한 앱 (FR2) */
@Entity(tableName = "tracked_app")
public class TrackedApp {

    @PrimaryKey
    @NonNull
    public String packageName = "";   // 예: com.instagram.android

    public String label;              // 화면에 보여 줄 앱 이름
    public boolean popupEnabled;      // 이 앱이 켜질 때 이유 팝업을 띄울지

    public TrackedApp() { }

    @Ignore
    public TrackedApp(@NonNull String packageName, String label, boolean popupEnabled) {
        this.packageName = packageName;
        this.label = label;
        this.popupEnabled = popupEnabled;
    }
}
