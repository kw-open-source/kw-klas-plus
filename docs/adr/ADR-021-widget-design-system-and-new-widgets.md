# ADR-021: 위젯 디자인 시스템 확립 및 D-Day · 남은 할 일 · iOS 잠금화면 위젯

- 상태: 구현 완료; 실기기 시각·런처·잠금화면 검증 대기
- 날짜: 2026-12-30
- 기준: [ADR-002](ADR-002-ios-library-qr-widget.md), [ADR-004](ADR-004-android-academic-widgets.md), [ADR-005](ADR-005-ios-academic-widgets.md), [ADR-006](ADR-006-ios-widget-interactive-refresh.md)

## 배경

새 캘린더 페이지 디자인(연한 틴트 필 + 좌측 라운드 강조 바, 일/토 색상 구분, 주간 수평 헤어라인, 이달의 일정 스타일 목록)에 맞춰 양 플랫폼의 캘린더·시간표 위젯 디자인을 프로덕션 수준으로 통일하고, 향후 위젯 추가 시 재사용할 디자인 시스템을 확립할 필요가 있었다. 아울러 학생 사용성이 높은 D-Day 위젯, 남은 할 일 위젯(축소형 1건 히어로 + 확장형 리스트), iOS 잠금화면 위젯을 추가한다.

## 결정

1. **공통 위젯 디자인 시스템 단일 출처**: `shared/commonMain`의 `WidgetDesignSystem`과 iOS `WidgetDesignTokens`가 브랜드 버건디(`#8F4953`/`#FFB2BA`), 캘린더 3요소 이벤트 톤(`accent`/`tint`/`text`), 마감 긴급도 4단계(`CRITICAL`/`URGENT`/`SOON`/`RELAXED`), D-Day 6종 프리셋을 1:1로 공유한다. 모든 색상 조합은 WCAG AA(≥ 4.5:1) 대비 테스트로 검증한다.
2. **기존 스냅샷·브리지 하위 호환 유지**: `AcademicWidgetDisplay`는 `schemaVersion = 1`을 유지하며 `AcademicWidgetEvent.kind`와 `deadlines`·`deadlinesFetchedAt`·`deadlinesStatus`를 기본값이 있는 선택 필드로 추가한다. `DeadlinesWebCodec` 및 WebView 브리지 계약은 변경하지 않는다.
3. **남은 할 일 위젯 (`DeadlineWidget` / `DeadlineExpandedWidget` / `AcademicDeadlineWidget`)**:
   - `DeadlineRepository.fetch` 결과에서 미완료 온라인 강의·과제·팀플의 과목명·제목·종류·마감 시각을 `AcademicWidgetDeadline`으로 투영해 홈 조회 시 양 플랫폼 위젯 스냅샷에 기록한다.
   - 축소형(Android 2×2 / iOS `systemSmall`)은 마감이 가장 임박한 1건을 긴급도 그라데이션 히어로 카드로 표시하며(배경 일러스트 제외), 24시간 미만 시 Android `Chronometer(countDown=true)` / iOS `Text(date, style: .timer)`로 배터리 예산 소모 없이 실시간 카운트다운을 제공한다.
   - 확장형(Android 4×4 / iOS `systemMedium`·`systemLarge`·`systemExtraLarge`)은 마감 임박 순 리스트를 표시한다.
   - 딥링크는 `klasplus://widget/deadlines` · `kwklasplus://widget/deadlines`로 고정하며 앱 잠금 확인 후 홈 피드(`feed`) 탭을 연다.
4. **D-Day 위젯 (`DdayWidget` / `AcademicDdayWidget`)**:
   - KLAS `MySchdulMonthTableList.do`가 요청 1회당 단일 월만 반환하므로 `CalendarSyncUseCase.syncMonths`로 당월 인증·조회 성공 후 나머지 5개월을 병렬 조회·병합해 **6개월** 일정을 제공한다(월간 캘린더 위젯은 당월만 필터링 유지, 미래 월 일부 실패 시 성공한 월만 반영). 다가오는 일정을 가까운 순으로 상단에, 지난 일정을 하단에 분리 표시한다.
   - Android는 `DdayWidgetConfigActivity`(Compose, `widgetFeatures="reconfigurable"`)로 위젯 ID별 바인딩을 `noBackupFilesDir/dday_widget_config_v1.json`에 저장하며, 강조 색상 선택을 일정과 분리해 캘린더 연동·직접 추가 모두에서 자유롭게 고를 수 있다. 위젯 본체와 편집 버튼 모두 탭 시 설정 화면을 연다(앱 잠금 활성 시 잠금 해제 후 진입).
   - iOS는 인앱 별도 설정 시트를 두지 않고 iOS 17+ 시스템 위젯 편집(`AppIntentConfiguration` · `SelectDdayWidgetIntent`)으로 일원화한다. iOS 18+에서는 `.promptsForUserConfiguration()`으로 위젯 추가 직후 시스템 편집창을 자동 표시한다. 위젯 편집에서 6개월 캘린더 일정 선택(`IntentItemCollection` 다가오는/지난 섹션·검색)과 **직접 추가**(제목, 연·월·일 네이티브 선택 피커, 강조 색상)를 위젯 인스턴스별로 설정할 수 있다(iOS WidgetKit 제약상 일반 탭으로는 시스템 편집창을 열 수 없으므로 캘린더 연동 디데이 탭 시 캘린더 탭으로 이동). iOS 16은 `StaticConfiguration`으로 가장 가까운 다가오는 일정을 표시한다.
   - 계정 변경·로그아웃 시 캘린더 연동(`CALENDAR_EVENT`) 바인딩은 즉시 정리하고 개인정보 누출을 차단한다.
5. **시간표 위젯 일관성 & iOS 잠금화면 위젯**:
   - iOS 시간표 축소형(`systemSmall`)은 Android와 동일하게 현재 진행 중(`지금` + 진행률 바) · 바로 다음(`다음 수업`) · `종료` 단일 포커스 레이아웃으로 통일하고, 중간형(`systemMedium`)은 수업 수와 무관하게 카드별 고정 높이를 유지한다.
   - `AcademicCalendarWidget`, `AcademicTimetableWidget`, `AcademicDeadlineWidget`, `AcademicDdayWidget`에 `.accessoryCircular`, `.accessoryRectangular`, `.accessoryInline`을, `LibraryQRWidget`에 `.accessoryCircular`(Zero PII 유지)을 추가한다.

## 보안 및 롤백

- 인증 비밀(`SESSION_TOKEN`, `kwPWD`, PIN, 도서관 키)은 위젯 표시 JSON 및 D-Day 설정 파일에 저장하지 않는다.
- 기존 `TimetableWidget`, `TimetableExpandedWidget`, `CalendarWidget`, `CalendarExpandedWidget`, `LibraryQRWidget`의 컴포넌트명과 iOS `kind` ID를 유지해 설치된 위젯이 유실되지 않는다.
- 롤백 시 신규 위젯 provider(`DdayWidget`, `DeadlineWidget`, `DeadlineExpandedWidget`, `AcademicDdayWidget`, `AcademicDeadlineWidget`)와 추가 선택 필드를 제거하면 기존 v1 스냅샷과 호환되며 데이터 이전이 불필요하다.
