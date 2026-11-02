package com.example.whyopen.data;

import androidx.room.Entity;
import androidx.room.Ignore;
import androidx.room.PrimaryKey;

/** 팝업에 보여 줄 사용 이유 선택지 (FR4: 사용자가 추가·수정 가능) */
@Entity(tableName = "reason")
public class Reason {

    @PrimaryKey(autoGenerate = true)
    public long id;

    public String label;        // 예: "심심해서"
    public int sortOrder;       // 팝업에서 보여 줄 순서
    public boolean isDefault;   // 앱이 기본으로 넣어 준 선택지인지

    public Reason() { }

    @Ignore
    public Reason(String label, int sortOrder) {
        this.label = label;
        this.sortOrder = sortOrder;
        this.isDefault = false;
    }
}
