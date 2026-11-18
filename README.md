## 저장소(Room DB) 구현 — 채지원

### 완료된 것
- `com.example.whyopen.data` 패키지: Entity 3개, DAO, Database, Repository
- 테이블: `tracked_app`(추적 앱), `reason`(이유 선택지), `usage_session`(사용 기록)
- DB 최초 생성 시 기본 이유 5개 자동 입력: 연락 / 공부·정보 / 휴식 / 심심해서 / 습관적으로
- Room 2.8.5 + `annotationProcessor` (Java 프로젝트라 KSP·Room 3 사용 안 함)

### 사용법 — DB는 반드시 `UsageRepository`로만 접근
```java
UsageRepository repo = UsageRepository.getInstance(context);
```

**팝업 서비스**
| 상황 | 호출 |
| --- | --- |
| 서비스 시작 시 1회 | `repo.closeStaleSessions(now)` |
| 팝업 대상 앱 목록 | `repo.getPopupPackages(set -> ...)` |
| 지정 앱이 앞으로 나왔을 때 (1회만) | `repo.onAppOpened(pkg, now, id -> { if (id != UsageRepository.NO_POPUP) showPopup(id); })` |
| 팝업 선택지 | `repo.getReasons(list -> ...)` |
| 이유 선택 / 메모만 / 건너뛰기 | `saveReason(id, reasonId, memo)` / `saveMemoOnly(id, memo)` / `skipReason(id)` |
| 앱이 백그라운드로 갔을 때 | `repo.onAppClosed(pkg, now)` |

**화면 (Activity에서 observe)**
- 대시보드·리포트: `observeTotalsByReason(from, to)`, `observeTotalsByAppAndReason(from, to)`, `observeSessions(from, to)`
- 설정: `observeTrackedApps()`, `setTrackedApp(...)`, `observeReasons()`, `addReason(...)`

### 규칙
- **세션은 앱이 켜질 때 먼저 저장되고**, 팝업은 이유만 채운다 → 팝업을 무시해도 시간은 기록됨
- **30초 규칙**은 `onAppOpened` 안에서 처리됨 → 같은 앱을 30초 내 재실행하면 이전 세션을 이어 쓰고 `NO_POPUP` 반환
  - 단, 그 세션에 이유가 아직 없으면(건너뛰기·직접 쓰기 제외) `NO_POPUP` 대신 이전 세션 id를 반환 → 팝업을 다시 띄움
- `onAppOpened`는 **앱이 앞으로 나올 때 한 번만** 호출 (감지 루프에서 매번 부르지 않기)
- 이유 미입력·건너뛰기 모두 `reasonId == null` → 통계에서 `label == null`이면 "미입력"으로 표시
- 시간은 모두 `System.currentTimeMillis()` 기준 ms
- 일회성 조회 결과(Callback)는 메인 스레드로 전달됨 → 바로 UI 갱신 가능

### 주의
- 테이블 구조를 바꾸면 `AppDatabase`의 `version`을 1 올릴 것 (개발 중엔 기존 DB가 지워지고 새로 생성됨)
- 테스트 데이터: `repo.seedFakeSessions(System.currentTimeMillis())` (최근 7일치 30건) → 확인 후 호출 코드 삭제
- DB 내용 확인: View → Tool Windows → App Inspection → Database Inspector

## 변경 이력 — DB 버전 2 (이유 선택지 편집)

- `reason` 테이블에 `hidden`(숨김), `color`(고정 색) 칸 추가 → `AppDatabase` 버전 2
- 버전 1 → 2는 **마이그레이션**으로 처리해서 기존 기록이 지워지지 않음 (`AppDatabase.MIGRATION_1_2`)
- `repo.getReasons(...)`는 **숨기지 않은 이유만** 돌려줌 (팝업용). 통계·내보내기는 `observeReasons()` / `getSessionsWithReasons(...)`로 숨긴 이유까지 받음
- 이유를 지우는 대신 숨김: 숨긴 이유는 팝업에서만 빠지고 지난 통계에는 이름과 색이 그대로 남음
- 추가된 함수: `updateReasons`, `unhideReason`, `getSessionsWithReasons`, `deleteAllSessions`
- 직접 쓴 기록은 `reasonId == null`이고 `memo`가 있음 → 홈·통계에서 '직접 입력'으로 따로 셈 (`HomeModel.keyOf`)
- 팝업에 답하지 않고 앱을 나가면(홈 버튼, 팝업의 뒤로 가기, 일시정지) 그 실행은 기록하지 않음 → `repo.discardSession(...)`
  (방금 만든 세션이면 지우고, 30초 규칙으로 이어 붙인 세션이면 지우지 않고 닫음)
