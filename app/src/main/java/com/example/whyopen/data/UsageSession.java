package com.example.whyopen.data;

import androidx.annotation.NonNull;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * 앱을 한 번 켜서 끌 때까지의 사용 기록 1건 (앱 · 시간 · 이유).
 * - 앱이 켜지면 이유 없이 먼저 저장되고, 팝업에서 이유를 고르면 reasonId가 채워진다.
 * - 직접 쓰기: reasonId = null, memo에 쓴 글 (통계에서 '직접 입력')
 * - 건너뛰기: reasonId = null, skipped = true (통계에서 '이유 없음', 홈의 빈 기록 채우기 대상)
 * - 팝업에 답하지 않고 앱을 나가면 그 기록은 지운다 (UsageRepository.discardSession)
 * - 사용 중: endTime = null
 */
@Entity(
        tableName = "usage_session",
        foreignKeys = @ForeignKey(
                entity = Reason.class,
                parentColumns = "id",
                childColumns = "reasonId",
                onDelete = ForeignKey.SET_NULL),   // 이유를 지워도 기록은 남김
        indices = {
                @Index("startTime"),
                @Index("packageName"),
                @Index("reasonId")
        })
public class UsageSession {

    @PrimaryKey(autoGenerate = true)
    public long id;

    @NonNull
    public String packageName = "";

    public long startTime;     // epoch millis
    public Long endTime;       // null이면 아직 사용 중
    public long durationMs;    // endTime - startTime (종료 시 계산)

    public Long reasonId;      // null 허용
    public String memo;        // 직접 쓴 짧은 메모 (선택)
    public boolean skipped;    // 건너뛰기를 눌렀는지

    public UsageSession() { }

    @Ignore
    public UsageSession(@NonNull String packageName, long startTime) {
        this.packageName = packageName;
        this.startTime = startTime;
    }
}
