# 웹툰 리모트 — 개인용 Android APK MVP

## 목표
네이버 웹툰과 다음/카카오 웹툰을 읽을 때 화면 위에 작은 플로팅 리모컨을 자동으로 보여준다. 리모컨의 위/아래 버튼을 누르고 있는 동안 해당 방향으로 화면을 계속 스크롤한다. Play Store 공개 배포는 하지 않고, 사용자가 A52s에 APK를 설치해 직접 검증한다.

## 구현 요구사항

1. Kotlin 기반 네이티브 Android 앱. 불필요한 대형 의존성은 피하고, Compose가 꼭 필요하지 않으면 Android Views 사용.
2. 표시명은 `웹툰 리모트`. 개인용 패키지 ID를 정하고 README에 기록.
3. 메인 화면에 다음을 제공:
   - 접근성 서비스 권한 상태
   - 다른 앱 위에 표시 권한 상태
   - 설정 화면 이동/서비스 안내
   - 감지 대상 앱 목록과 활성화 상태
   - 사용 방법·권한·개인정보 설명
4. `AccessibilityService`로 포그라운드 packageName 변화를 감지한다. 대상 앱이 foreground일 때만 `WindowManager` 플로팅 오버레이를 표시하고, 다른 앱/홈 화면에서는 숨긴다.
5. 스크롤은 먼저 `AccessibilityNodeInfo.ACTION_SCROLL_FORWARD/BACKWARD`를 시도하고, 실패하면 `dispatchGesture()`의 짧은 swipe를 fallback으로 사용한다.
6. 버튼은 DOWN에서 반복 스크롤을 시작하고 UP/CANCEL에서 반드시 정지한다. 짧은 탭은 한 번 스크롤한다. Handler/Coroutine 반복 작업이 중복되거나 서비스 종료 후 남지 않게 한다.
7. 버튼에 접근성 contentDescription을 넣고, 오버레이는 버튼 최소 영역만 차지해 화면 전체 터치를 가로채지 않게 한다. 회전·노치·하단 제스처 영역을 고려한다.
8. 네이버/다음·카카오 웹툰 package ID를 근거 없이 고정하지 않는다. 설치된 앱 라벨을 기준으로 선택 가능한 UI 또는 사용자가 package ID를 설정할 수 있는 구조를 제공한다. 기본값을 둔다면 근거와 변경 방법을 README에 기록한다. 개인용 APK에서 `QUERY_ALL_PACKAGES`가 필요하면 이유를 문서화한다.
9. 최신 Android 정책에 맞는 알림/foreground service 처리를 사용한다. 마이크·위치 등 불필요한 권한은 선언하지 않는다. 접근성 서비스의 용도를 명확히 설명한다.
10. 권한이 없을 때 조용히 실패하지 말고 메인 화면에서 조치 방법을 안내한다. 서비스 중지/재시작도 안전하게 처리한다.

## 품질과 산출물

- 스텁이 아니라 실제 빌드 가능한 수직 슬라이스를 구현한다.
- 길게 누르기 상태 전이, 대상 앱 판정 등 순수 로직 테스트를 최소한 추가한다.
- `README.md`에 빌드 방법, 권한 부여 절차, A52s 수동 테스트 체크리스트, 알려진 제한을 작성한다.
- 가능한 범위에서 `./gradlew test`, lint, `assembleDebug`를 실행한다.
- APK를 만들면 `artifacts/webtoon-remote-debug.apk`로 복사하고 실제 크기·SHA-256·서명 상태를 기록한다.
- Android SDK/Gradle 문제가 있으면 원인과 실제 로그를 기록하고 가능한 대체 경로를 시도한다.
- ADB, 실기기 조작, 외부 공개/업로드, Git push는 하지 않는다. 로컬 개인용 APK까지만 수행한다.
- 작업 종료 시 변경 파일, 실행한 검증 명령의 실제 결과, 남은 blocker를 보고한다.
- 먼저 현재 Android 개발 환경을 점검한 뒤 구현하고 실제 APK 빌드까지 진행한다.
