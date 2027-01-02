# ADR-022 Siri와 단축어에서 학사정보 조회

상태 **설계 확정 · 구현 완료 (실기기 검증 대기)**. Native `3b473f7` (`origin/main` `891f7c4` + PR #146 위젯 개편), WebView `cb0829e` 기준. ADR-005/006/021의 위젯 표시 경계와 ADR-009, 014, 016, 019, 020을 유지한다.

## 제품 결정

### 1. App Shortcuts (iOS 16+)
iOS 16 이상 메인 앱에서 `AppShortcutsProvider` 6개 인텐트와 정적 SwiftUI 스니펫, `ReturnsValue<String>` 요약 반환을 제공한다. 다음 수업, 오늘·내일 시간표, 오늘·이번 주 학사일정, 남은 할 일을 한국어로 읽고 최대 세 행을 표시한다. 다음 수업은 한국 시간 기준 오늘 시작 전인 첫 시간표 항목이다. 휴강과 실제 출석 여부는 보증하지 않는다. 중복·동시 수업과 마지막 수업을 구분한다.

명확한 한국어 title, description과 앱 이름을 포함한 여러 호출 문구를 등록하고, `INAlternativeAppNames`로 `KLAS+`의 한국어 발음 변형(`클라스 플러스`, `클라스`, `클래스 플러스`)을 함께 등록한다. [유연한 문구 매칭](https://developer.apple.com/videos/play/wwdc2023/10102/)은 OS·기기·언어의 영향을 받으며 [등록 문구 규칙](https://developer.apple.com/videos/play/wwdc2025/244/)을 따른다.

### 2. Apple Intelligence 캘린더 스키마 색인 (iOS 27.0+ 정식 API)
Apple Intelligence를 사용할 수 있고 iOS 27.0 이상이면 Apple 공식 `.calendar` Assistant Schema(`@AppEntity(schema: .calendar.calendar)`, `@AppEntity(schema: .calendar.event)`, `@AppIntent(schema: .system.open)`)와 `IndexedEntity`를 구현해 시간표 수업과 학교 학사일정을 기기 내 CoreSpotlight에 색인한다.

- **EventKit(Apple 기본 캘린더 앱)에 기록하지 않으며 캘린더 권한을 요청하지 않는다.** KLAS+ 전용 보호 인덱스(`CSSearchableIndex(name: "com.icecream.kwklasplus.academic", protectionClass: .complete)`)에만 저장한다.
- **`hideInSpotlight = true`를 적용해 Spotlight 검색창에 수업·학사일정이 직접 노출되지 않도록 숨기고**, Siri와 Apple Intelligence 개인 맥락 조회(예: `"내일 첫 수업 15분 전에 알람 맞춰줘"`, `"기말고사 언제야?"`) 용도로만 제공한다.
- 기존 `AppShortcutsProvider`와 충돌 없이 공존하며, iOS 27.3 개발자 프리뷰 전용 `ToolIntent`와 달리 iOS 27.0~27.3 App Store 정식 배포 빌드에서 즉시 동작한다.
- 외부 AI 전송, 쓰기·제출, 새 인증은 범위 밖이다.

### 3. 설정·잠금·안내 정책
설치별 기본 켜짐. WebView 설정과 iOS 로그인 후 기능 제안이 하나의 네이티브 설정(`siri_academic_enabled_v1`)을 공유한다. 앱 PIN과 독립적으로 허용하되 [기기 잠금 해제](https://developer.apple.com/documentation/appintents/intentauthenticationpolicy/requireslocaldeviceauthentication)와 `.complete` 파일/인덱스 보호를 요구한다. 앱 잠금 중에도 내용이 화면·음성·연결 기기 및 자동화에 노출될 수 있음을 두 곳에 표시한다.

설정이 켜져 있으면 WebView 설명의 ‘더 알아보기’에서 SETTINGS 전용 `openSiriGuide()`로 같은 시트를 사용 안내 제목으로 다시 연다. 설정 저장과 색인 갱신은 하지 않는다. Apple Intelligence와 캘린더 스키마를 모두 사용할 수 있으면 앱 이름을 생략한 예시와 인식 실패 시 대안을 함께 제시하고 그 외에는 앱 이름을 포함한 등록 문구를 쓴다.

명시적 OFF→ON에서만 검정 배경과 다색 빛 효과가 있는 네이티브 완료 시트를 띄운다. iOS 26 이상에서 `SystemLanguageModel.default.availability`가 `.available`이면 `"Apple Intelligence와 Siri로..."`, 미지원·비활성·모델 준비 중 등 나머지 상태에서는 `"Siri와 단축어로..."`로 안내한다. 이는 KLAS+의 접근 허용을 뜻하며 시스템의 Apple Intelligence 활성화나 지원을 보증하지 않는다. 끄면 기존 단축어에서도 즉시 접근을 거부하고 CoreSpotlight 색인과 할 일 캐시를 즉시 삭제한다. 이미 시스템으로 전달한 응답은 회수할 수 없으며 위젯은 독립적으로 유지한다.

## 데이터와 계약

- `commonMain`(`AcademicQueryPolicy`)이 시간·범위·정렬·만료 및 캘린더 색인 프로젝션(`AcademicIndexedEvent`)을 계산한다.
- `iosMain`(`IosAcademicQueries`)은 앱의 계정과 학기, 위젯 owner 표식과 schema를 확인하고 읽기 전용으로 조회한다. `iosApp`은 App Intents, `.calendar` 스키마 엔티티, `AcademicSpotlightIndexer`, 기기 보호 상태, 안내·카드를 담당한다. 앱 종료 상태에서도 로그인, 세션, HTTP, WKWebView, 위젯 새로고침을 호출하지 않는다.
- **시간표·학사일정**: 기존 위젯 캐시(PR #146의 6개월 동기화 포함)를 재사용한다. `kind == "학사일정"`인 학교 일정만 답·색인하며 개인일정·과제는 제외한다. 교수명(`info`의 `/` 뒤)은 노출·색인하지 않고 강의실만 사용한다. 24시간 이내이며 누락·만료·유형 미확인(`kind == ""`) 이전 형식은 없음으로 단정하지 않는다. Spotlight 색인은 6개월치 유효 학사일정 전체와 주간 반복 수업(16주 범위, KST 기준)을 포함한다.
- **남은 할 일**: 홈의 전체 성공 결과 중 검증된 reminders에서 과목·종류·마감만 앱 전용 보호 캐시(`academic_work_v1.json`, `NSDataWritingFileProtectionComplete`)에 최대 30분간 사용한다. 할 일 조회는 자체 캐시의 계정·학기·티켓을 검증하며 위젯 표시 캐시 존재에 의존하지 않는다. 알림 동의와 무관하며 부분 실패·계정 변경·늦은 응답·철회·로그아웃을 구분한다. 할 일은 Spotlight에 색인하지 않는다.
- **Spotlight 색인 식별자·만료·삭제 보장 경계**:
  - 색인 엔티티 식별자는 계정(`owner`)과 학기·항목 시드를 SHA-256으로 해시한 불투명 ID(`cls_*`, `acd_*`)를 사용하며 과목명·학번 원문을 포함하지 않는다. 다른 계정이 같은 학기에 같은 강의를 수강해도 식별자가 충돌하지 않는다.
  - 각 색인 항목은 `CSSearchableItem(appEntity:)`에 원본 조회 시각 + 24시간을 `expirationDate`로 설정해 시스템 수준 만료를 적용하고, 마지막 색인 만료 시각(`siri_spotlight_indexed_expires_at_v1`)을 영속 추적해 앱 시작·포그라운드 복귀(`scenePhase == .active`)·기기 잠금 해제(`protectedDataDidBecomeAvailableNotification`) 시 만료된 색인을 정리한다. 앱이 실행되지 않는 동안의 정확한 24시간 시점 삭제는 OS CoreSpotlight 만료 스케줄링에 따르므로 실기기 검증 항목으로 둔다.
  - `AcademicSpotlightIndexer`는 직렬 큐에서 재색인과 삭제를 실행하며, 삭제 시작 전에 `siri_spotlight_pending_purge_v1`을 영속화한다. `deleteAppEntities(AcademicCalendarEventEntity)`, `deleteAppEntities(AcademicCalendarEntity)`, `deleteAllSearchableItems()` 3단계는 각각 독립적으로 예외를 처리해 첫 실패가 후속 삭제를 막지 않도록 하며, 3단계가 모두 성공한 경우에만 `pendingPurge`를 해제한다. 삭제가 완료되기 전에는 신규 색인을 차단하고 앱 시작·포그라운드 복귀·기기 잠금 해제·다음 색인 요청에서 자동 재시도한다.
  - 모든 색인 작업은 `AcademicIndexContext(owner, term, generation, enabled, isDemo)` 스냅샷으로 보호한다. 로그아웃, 계정·학기 변경, 데모 진입, Siri OFF 시 `siri_index_generation_v1`을 즉시 단조 증가시키고, 기존 색인 삭제 직후(신규 색인 직전)와 신규 색인 완료 직후 두 번 컨텍스트를 재검증한다. 도중에 신원·세대·설정이 바뀌었다면 신규 색인을 중단하거나 방금 생성한 색인을 즉시 삭제해 이전 계정 데이터가 새 계정에 남지 않게 한다.
- 데모, 보호 데이터 불가, 신원 불일치, 잘못된 파일은 개인정보 없이 종료한다. 반환·색인 직전에 설정과 신원을 재확인한다. SESSION, 자격증명, 원본 응답, owner, 표시 문자열을 분석·로그에 남기지 않는다.
- Bridge v1 SETTINGS 전용 `getSiriEnabled()`와 `setSiriEnabled(Boolean)`은 `Boolean`을 반환한다. 허용 origin·최상위 프레임·타입 검증을 유지하며 학사정보를 전달하지 않는다. 구 앱·Android·데모에서 지원이 확인되지 않으면 숨긴다. 웹 선배포와 앱 선배포 모두 허용한다.
- 출시 전 [처리방침](https://klasplus.yuntae.in/privacy)과 [약관](https://klasplus.yuntae.in/tos)의 시스템 제공·노출·삭제 고지를 검토한다.

## 인계 및 향후 확장 메모

### 1. iOS 27.3 `ToolIntent` 보류 배경과 추후 도입 기준
- 초기 실험에서 6개 인텐트에 `@available(iOS 27.3, *) ToolIntent`를 적용해 `xcrun sirimetadataanalyzer` 0 findings까지 확인했으나, 아래 두 이유로 이번 배포에서는 제거(보류)하고 iOS 27.0+ `.calendar` 스키마 색인으로 전환했다.
  1. Apple의 27.3 Siri AI Developer Preview 기간에는 커스텀 `ToolIntent`가 개발 서명·내부 TestFlight에서만 활성화되고 **App Store 정식 배포에서는 무시**된다.
  2. `ToolIntent`를 하나라도 채택하면 Siri 내부에서 기존 `AppShortcutsProvider` 직접 호출이 `ToolIntent`로 대체되므로, 미검증 상태로 남겨두면 Apple 정식 개방 시점에 예기치 않은 회귀가 발생할 수 있다.
- **향후 작업**: Apple이 `ToolIntent`를 App Store에 정식 개방하고 iOS 27.3+ 실기기로 검증할 수 있을 때, `.calendar.event` 색인 구조는 그대로 유지한 채 **할 일 조회(`UpcomingWorkIntent`) 등 비일정 커스텀 액션**에 `ToolIntent` 적용을 검토한다. 도입 시 `ProvidesDialog` + `ReturnsValue<String>` 조합에서 음성 중복 발화 여부와 기존 `AppShortcuts` 대체 동작을 실기기에서 반드시 검증한다.

### 2. 병합·출시 전 남은 정리 항목
- 현재 작업은 메인 워크트리 `main` 브랜치에서 `origin/main` + PR #146(`3b473f7`, 로컬 유지) 위에 올라가 있다. PR #146 머지 후 기준 커밋과 WebView 호환 커밋을 PR 본문에 최종 기록한다.
- iOS 27.0~27.3 실기기(개발 서명 또는 TestFlight 내부·외부 테스터)에서 아래를 수동 검증한다.
  - `"내일 첫 수업 15분 전에 알람 맞춰줘"`, `"기말고사/수강포기 언제야?"` 등 앱 이름 생략 자연어 질의
  - Spotlight 검색창에서 수업명·학사일정 미노출(`hideInSpotlight = true`) 확인
  - Siri 결과 탭 시 `OpenAcademicEventIntent`가 기존 앱 잠금(PIN/생체인식)을 우회하지 않고 시간표/캘린더 탭으로 이동하는지 확인
  - 앱 완전 종료(Cold Launch) 시 네트워크·세션 부작용 없음, 잠금 화면+앱 잠금 조합, 재부팅 직후 보호 데이터 차단, Siri OFF·로그아웃·데모 전환 직후 Spotlight 색인 즉시 소멸, Watch·자동화, 큰 글자·동작 줄이기 확인

## 검증과 롤백

- 공통·iOS 단위 테스트: `AcademicQueryPolicyTest`(시간표·학사일정·할 일 경계 및 `indexEvents` 6개월·동의어·교수명 제외·만료 필터), `AcademicQueryStoreTest`(데모·계정 불일치·철회·할 일 독립 조회·`indexEvents` 권한 경계), 브리지 계약 테스트.
- iOS 앱 테스트: 시뮬레이터 1대에서 `-parallel-testing-enabled NO`로 `AcademicIntentTests`(기기 잠금 정책, 스니펫·요약 정제, `hideInSpotlight = true`, `OpenAcademicEventIntent` 잠금 정책, 시트 렌더링) 실행.
- 메타데이터 검증: `xcrun sirimetadataanalyzer`로 `Metadata.appintents`의 `.calendar` 스키마·`AppShortcuts`·한국어 NLU 추출을 확인한다.
- **롤백**: `AcademicSpotlightIndexer.shared.clear()` 호출 및 재색인 훅 중단 → `AcademicCalendarEntities.swift` 제거 → 필요 시 `AcademicShortcuts`·설정 노출 중단과 `academic_work_v1.json` 폐기. 기존 위젯과 로그인은 유지한다.
