package com.example.whyopen.data;

/**
 * 시간대별 통계 쿼리 결과 한 줄 (테이블 아님).
 * hour: 앱을 연 시각의 '시' (0~23, 기기 시간대 기준)
 * reasonId = null 이면 '미입력/건너뜀'
 */
public class HourlyTotal {
    public int hour;
    public Long reasonId;
    public String label;
    public long totalMs;
    public int count;
}
