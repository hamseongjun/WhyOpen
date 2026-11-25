# WhyOpen

앱을 켜는 순간 "왜 켰나요?"를 묻고, 그 이유와 사용 시간을 함께 기록하는 스마트폰 사용 기록 앱입니다.
사용 시간만 보여 주는 기존 도구와 달리 "무엇을, 얼마나"에 더해 "왜"를 남겨서, 습관적으로 여는 앱과 목적이 있어 여는 앱을 구분해 볼 수 있습니다.

- 대상: Android 8.0 (API 26) 이상
- 언어·도구: Java, Android Studio, Room
- 기록은 모두 기기 안에만 저장합니다 (서버 없음)

## 주요 기능

**이유 기록**
- 추적 앱이 켜지면 1초 안에 이유 팝업을 띄웁니다. 선택지를 한 번 누르면 바로 저장됩니다.
- 맞는 선택지가 없으면 직접 쓸 수 있고, 쓴 글을 다음부터 선택지로 올릴 수 있습니다.
- 건너뛰기, 일시정지(정한 시간 동안 팝업과 기록을 멈춤)를 지원합니다.
- 팝업에 답하지 않고 앱을 나가면(홈 버튼, 뒤로 가기) 그 실행은 기록하지 않습니다.
- 앱을 나갔다가 정한 시간(기본 30초) 안에 돌아오면 같은 실행으로 보고 다시 묻지 않습니다.

**이유 확인**
- 홈: 오늘 가장 오래 쓴 이유, 총 사용 시간과 실행 횟수, 이유 비율 막대, 빈 기록 채우기, 최근 기록
- 통계: 일별 · 주간별 · 월별, 이전·다음 기간 이동
  - 이유별 보기(누르면 그 이유로 연 앱), 앱별 보기(누르면 이유 비율), 시간대별 보기
  - 주간별: 그 전 7일과 비교 / 월별: 날짜마다 사용 시간과 가장 오래 쓴 이유를 보여 주는 캘린더

**설정과 준비**
- 온보딩: 필요한 권한 4개를 이유와 함께 요청하고, 추적할 앱을 고릅니다.
- 추적 앱: 앱별로 "켤 때 이유 묻기"를 켜고 끌 수 있습니다 (끄면 시간만 기록).
- 이유 선택지: 이름·색 변경, 끌어서 순서 변경, 숨기기 (숨긴 이유는 지난 통계에 남음)
- 기록 켜기/끄기, 같은 실행으로 볼 시간, 일시정지 시간, 주간 리포트 알림, CSV 내보내기, 기록 모두 지우기

## 실행 방법

1. Android Studio에서 이 저장소를 열고 `main` 브랜치를 받습니다.
2. **File → Sync Project with Gradle Files**가 끝나면 기기를 고르고 ▶를 누릅니다.
3. 첫 화면에서 권한을 허용합니다. **사용 정보 접근**과 **다른 앱 위에 표시**는 꼭 필요합니다.

## 프로젝트 구조

`app/src/main/java/com/example/whyopen/`

| 폴더 | 내용 |
| --- | --- |
| (맨 위) | `MainActivity`(하단 탭 틀), `AppPrefs`(설정값 모음), `WhyOpenApp` |
| `data/` | Room DB: 테이블 3개(`tracked_app`, `reason`, `usage_session`), `AppDao`, `UsageRepository` |
| `popup/` | `WatchService`(추적 앱 실행 감지 · 기록 중 알림), `ReasonPopup`(이유 팝업), `BootReceiver` |
| `home/` | 홈 탭, 빈 기록 채우기, 홈 계산(`HomeModel`) |
| `stats/` | 통계 탭, 통계 계산(`StatsModel`), 그림(`StackedBarView`, `HourGridView`), 색 배정 |
| `setup/` | 온보딩, 설정 탭, 추적 앱, 앱 추가, 이유 선택지 편집, CSV 만들기 |
| `report/` | 주간 리포트 알림 예약과 발송 |

화면에 그리는 코드와 계산하는 코드를 나눴습니다. 계산(`HomeModel`, `StatsModel`, `CsvExport`, `WeeklyReport.nextTrigger`)은 Android 없이 돌아가서 `app/src/test`의 단위 테스트로 확인합니다.

## 저장소(Room DB) — 초기 구현 채지원

DB는 반드시 `UsageRepository`로만 접근합니다.

```java
UsageRepository repo = UsageRepository.getInstance(context);
```

| 상황 | 호출 |
| --- | --- |
| 서비스 시작 시 1회 | `repo.closeStaleSessions(lastAlive)` |
| 추적 앱이 앞으로 나왔을 때 (1회만) | `repo.onAppOpened(pkg, now, id -> { if (id != UsageRepository.NO_POPUP) showPopup(id); })` |
| 팝업에 보여 줄 이유 (숨긴 것 제외) | `repo.getReasons(list -> ...)` |
| 이유 선택 / 직접 쓰기 / 건너뛰기 | `saveReason(id, reasonId, null)` / `saveMemoOnly(id, text)` / `skipReason(id)` |
| 앱에서 나갔을 때 | `repo.onAppClosed(pkg, now)` |
| 팝업에 답하지 않고 나갔을 때, 일시정지 | `repo.discardSession(id, pkg, openedAt, now)` |
| 화면에서 관찰 | `observeSessions(from, to)`, `observeReasons()`, `observeTrackedApps()` |
| 한 번만 읽기 (내보내기, 주간 알림) | `getSessionsWithReasons(from, to, (sessions, reasons) -> ...)` |

**기록 규칙**
- 기록(세션)은 앱이 켜질 때 먼저 만들고, 팝업은 이유만 채웁니다.
- 같은 앱을 정한 시간(기본 30초, `setReopenWindowMs`) 안에 다시 열면 이전 기록을 이어 쓰고 `NO_POPUP`을 돌려줍니다.
  단, 그 기록에 이유가 아직 없으면 이전 기록의 id를 돌려줘서 다시 묻습니다.
- 직접 쓴 기록은 `reasonId == null`이고 `memo`에 글이 있습니다. 홈과 통계에서 "직접 입력"으로 따로 셉니다 (`HomeModel.keyOf`).
- 건너뛴 기록은 `reasonId == null`, `skipped == true`입니다. "이유 없음"으로 세고, 홈의 빈 기록 채우기에서 채울 수 있습니다.
- 이유는 지우지 않고 숨깁니다 (`Reason.hidden`). 숨긴 이유는 팝업에서만 빠지고 지난 통계에는 이름과 색이 남습니다.
- 시간은 모두 `System.currentTimeMillis()` 기준 ms이고, 한 번만 읽는 결과(Callback)는 메인 스레드로 전달됩니다.

**구조를 바꿀 때**
- 테이블 구조를 바꾸면 `AppDatabase`의 `version`을 올리고 마이그레이션을 추가합니다. 지금은 버전 2이고, 1 → 2(`MIGRATION_1_2`: 이유에 `hidden`, `color` 추가)는 기존 기록을 지우지 않습니다.
- DB 내용 확인: Android Studio의 **View → Tool Windows → App Inspection → Database Inspector**

## 테스트

Android Studio에서 `app/src/test/java` 폴더를 마우스 오른쪽 버튼으로 누르고 **Run 'Tests in…'**을 누르면 단위 테스트 17개가 실행됩니다.

## 제안서와 달라진 점

- 선택 기능이던 AI 주간 인사이트와 홈 화면 위젯은 구현하지 않았습니다.
- 지원 버전은 Android 10 이상에서 Android 8 이상으로 넓혔습니다.
- "대시보드 + 리포트 탭" 구조를 하단 탭(홈 · 통계 · 설정)으로 바꿨습니다. 주간 리포트는 통계의 주간별 비교와 주간 리포트 알림으로 들어갔습니다.
