# 웹툰 리모트 0.1.4 — 0.1.3 시작 직후 종료 버그 수정

사용자 보고: 0.1.3 APK를 설치한 뒤 앱 아이콘을 누르면 화면이 열리는 듯하다가 즉시 닫힌다. 실기기 로그/ADB는 사용할 수 없으므로 원인을 추측해 단정하지 말고, 현재 0.1.3 소스와 APK에서 launcher Activity 및 접근성 서비스 초기화 경로를 정밀 점검한다.

## 목표
- 0.1.3에 추가한 반투명도 설정과 release급 compact UI는 유지한다.
- 기존 0.1.2 기능(대상 앱 선택, 권한 상태, 거리/홀드 속도/위치 설정, 플로팅 버튼, 홀드 스크롤)을 유지한다.
- Android API 26 이상, 특히 Samsung A52s의 일반적인 최신 Android 환경에서 launcher Activity가 즉시 종료되지 않도록 한다.
- Activity가 첫 프레임을 만들기 전에 발생할 수 있는 platform/API/null/state 문제를 코드 리뷰한다. 필요하면 안전한 fallback UI와 방어적 초기화를 추가하되, 예외를 무음으로 삼키거나 기능을 숨기지 않는다.
- AccessibilityService가 이미 켜진 상태에서 앱을 여는 경우와 SharedPreferences에 0.1.2의 기존 데이터만 있는 경우를 포함해 검토한다.
- 런치 경로에서 접근성 권한/오버레이 권한이 없거나 서비스가 연결되지 않아도 앱 설정 화면은 정상적으로 열려야 한다.
- Android 26부터 안전한 API 가드와 Kotlin platform-null 처리, WindowInsets/system bar 처리, installed-app query를 검토한다.

## 금지
- ADB, 실기기 조작, 설치/실행, publish, push를 하지 않는다.
- 원인을 확인하지 않고 단순히 설명만 바꾸거나, crash를 숨기기 위해 빈 화면만 표시하지 않는다.
- 기존 release keystore나 password를 새로 만들지 않는다.

## 테스트/산출물
- versionName 0.1.4, versionCode 5.
- 기존 `signing/webtoon-remote-release.p12`와 `signing/release-password.txt` 재사용.
- 기존 0.1.3 APK를 `artifacts/webtoon-remote-release-0.1.3.apk`로 보존한 뒤 새 APK를 `artifacts/webtoon-remote-release.apk`에 생성한다.
- 단위 테스트와 새로 발견한 런치 초기화/정규화 테스트를 추가한다.
- release 빌드, lint, APK v2/v3 서명, 기존 0.1.3과 인증서 연속성, zipalign 16, manifest(package/version/debuggable/launcher), ZIP 무결성, credential scan을 검증한다.
- `artifacts/BUILD-EVIDENCE-0.1.4.md`에 실제 결과와 한계를 기록한다. 실기기에서 재현/검증하지 않았다는 사실을 명시한다.
- 완료 보고에는 0.1.3에서 확인된 구체적 위험 지점과 실제 수정 내용, 테스트 결과를 사실과 미확인 사항으로 구분해 적는다.
