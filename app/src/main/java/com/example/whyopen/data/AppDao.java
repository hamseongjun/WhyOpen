package com.example.whyopen.data;

import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

/**
 * DB 접근 메서드 모음.
 * LiveData를 반환하는 메서드: 화면에서 observe (Room이 백그라운드에서 조회)
 * 그 외: 메인 스레드에서 호출하면 에러 → Repository의 Executor에서만 호출
 */
@Dao
public interface AppDao {

    // ---------- 추적 앱 ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void upsertTrackedApp(TrackedApp app);

    @Delete
    void deleteTrackedApp(TrackedApp app);

    @Query("SELECT * FROM tracked_app ORDER BY label")
    LiveData<List<TrackedApp>> observeTrackedApps();

    // ---------- 이유 선택지 ----------
    @Insert
    long insertReason(Reason reason);

    @Update
    void updateReason(Reason reason);

    @Query("SELECT * FROM reason ORDER BY sortOrder")
    LiveData<List<Reason>> observeReasons();

    /** 팝업에 보여 줄 이유: 숨기지 않은 것만 */
    @Query("SELECT * FROM reason WHERE hidden = 0 ORDER BY sortOrder")
    List<Reason> getReasons();

    /** 숨긴 것까지 전부 (통계의 이름·색, 내보내기용) */
    @Query("SELECT * FROM reason ORDER BY sortOrder")
    List<Reason> getAllReasons();

    /** 여러 이유를 한 번에 고친다 (순서 바꾸기) */
    @Update
    void updateReasons(List<Reason> reasons);

    @Query("SELECT COALESCE(MAX(sortOrder), -1) + 1 FROM reason")
    int nextReasonOrder();

    // ---------- 사용 세션 ----------
    @Insert
    long insertSession(UsageSession session);

    @Query("SELECT * FROM usage_session WHERE packageName = :pkg ORDER BY startTime DESC LIMIT 1")
    UsageSession getLastSession(String pkg);

    @Query("UPDATE usage_session SET reasonId = :reasonId, memo = :memo, skipped = 0 WHERE id = :id")
    void setReason(long id, Long reasonId, String memo);

    @Query("UPDATE usage_session SET reasonId = NULL, skipped = 1 WHERE id = :id")
    void markSkipped(long id);

    /** 30초 규칙: 끝난 세션을 다시 '사용 중'으로 */
    @Query("UPDATE usage_session SET endTime = NULL WHERE id = :id")
    void reopenSession(long id);

    /** 해당 앱의 사용 중 세션을 종료 */
    @Query("UPDATE usage_session SET endTime = :end, durationMs = :end - startTime " +
           "WHERE packageName = :pkg AND endTime IS NULL")
    void closeOpenSessions(String pkg, long end);

    /** 서비스 재시작 시 정리: 비정상 종료로 남은 사용 중 세션 모두 종료 */
    @Query("UPDATE usage_session SET endTime = :end, durationMs = :end - startTime WHERE endTime IS NULL")
    void closeAllOpenSessions(long end);

    @Query("SELECT * FROM usage_session WHERE startTime BETWEEN :from AND :to ORDER BY startTime DESC")
    LiveData<List<UsageSession>> observeSessions(long from, long to);

    /** 기간 안의 기록을 한 번만 읽는다 (내보내기, 주간 리포트 알림용) */
    @Query("SELECT * FROM usage_session WHERE startTime BETWEEN :from AND :to ORDER BY startTime DESC")
    List<UsageSession> getSessions(long from, long to);

    /** 설정의 '기록 모두 지우기' */
    @Query("DELETE FROM usage_session")
    void deleteAllSessions();

    /** 방금 만들어진 세션(시작 시각이 같은 것)만 지운다. 지운 줄 수를 돌려준다 */
    @Query("DELETE FROM usage_session WHERE id = :id AND startTime = :startTime")
    int deleteSessionStartedAt(long id, long startTime);

}
