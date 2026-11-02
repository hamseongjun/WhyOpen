package com.example.whyopen.data;

/**
 * 통계 쿼리 결과 한 줄 (테이블이 아니라 조회 결과를 담는 그릇).
 * - 이유별 합계: packageName = null
 * - 앱×이유 합계: packageName 채워짐
 * - reasonId = null 이면 '미입력/건너뜀'
 */
public class UsageTotal {
    public String packageName;
    public Long reasonId;
    public String label;      // 이유 이름 (미입력이면 null)
    public long totalMs;      // 합계 사용 시간
    public int count;         // 실행 횟수
}
