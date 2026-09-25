# 웹툰 리모트 기능 수정 — 설정 가능한 스크롤과 위치

현재 설치된 release APK(0.1.1 / versionCode 2)의 후속 업데이트를 만든다. 기존 release keystore `signing/webtoon-remote-release.p12`와 `signing/release-password.txt`를 반드시 재사용해 같은 앱으로 업데이트 설치할 수 있게 한다. 새 APK는 versionCode 3 / versionName 0.1.2로 만든다. debug APK나 새 인증서를 사용하지 않는다.

## 사용자 요구사항

1. 위/아래 버튼을 짧게 눌렀을 때의 스크롤 이동량을 앱 내에서 조절한다.
2. 버튼을 오래 누르면 화면이 한 번에 크게 튀지 않고 조금씩 자연스럽게 반복 스크롤된다. 반복 속도/간격도 앱 내에서 조절한다.
3. 플로팅 위·아래 버튼 패널의 화면 위치를 앱 내에서 조절하고 저장한다.

## 구현 방향

- `TargetPreferences`에 버전 호환 가능한 설정을 추가한다. 기본값은 기존 동작과 최대한 동일하게 한다.
- 메인 Activity에 `리모컨 설정` 섹션을 추가한다.
  - `한 번 이동량`: SeekBar, 화면 높이 대비 5~40% 범위, 기본 18%. 현재 값(%)을 표시한다.
  - `홀드 속도`: SeekBar, 반복 간격 120~1000ms 범위, 기본 380ms. 빠를수록 간격이 짧다는 설명과 현재 ms를 표시한다.
  - `가로 위치`: 0~100% SeekBar, 기본 오른쪽 여백을 유지하는 값. `세로 위치`: 0~100% SeekBar, 기본 화면 중앙. 현재 위치를 표시한다.
  - 설정 초기화 버튼.
- 이동량은 실제 gesture fallback swipe 거리와 짧은 탭 동작에 적용한다. 접근성 노드의 `ACTION_SCROLL_*`는 앱이 이동량을 결정하므로, 이 경로를 그대로 쓸 경우 그 한계를 UI/README에 명시한다. 가능한 경우 설정값을 반영하는 미세 gesture를 우선하고, gesture가 거부되거나 대상 화면이 gesture 대상이 아니면 기존 node-action fallback을 사용한다.
- 홀드 반복은 DOWN에서 즉시 한 번 실행하고 설정된 간격으로 반복, UP/CANCEL/버튼 영역 이탈/앱 전환/서비스 종료에서 중지한다. 기존 stale callback/generation 보호를 유지하고 반복 Runnable이 중복 등록되지 않게 한다. Android의 dispatchGesture가 사용자 터치를 CANCEL할 수 있는 경로는 안전하게 처리하고 README에 실제 제한을 정직하게 기록한다.
- 위치는 `WindowManager.LayoutParams`의 safe bounds 안에서 계산한다. 화면 회전·노치·시스템 바·분할 화면에서 패널이 화면 밖으로 나가지 않게 clamp한다. 설정 변경 시 접근성 서비스 재시작 없이 표시 중인 패널에 즉시 반영한다.
- 패널 위치 설정은 두 버튼을 함께 이동시키며, 다른 앱 터치를 가로채는 전체 화면 창은 만들지 않는다.
- 접근성 contentDescription과 기존 권한/개인정보 설명을 유지한다.

## 검증/산출물

- 순수 로직 테스트를 추가/수정한다: 설정 기본값·clamp/매핑, 반복 간격, 위치 safe-bound 계산, 기존 HoldState/TargetPolicy 회귀.
- 가능한 범위에서 현재 오프라인 빌드 경로의 테스트와 lint를 실행한다.
- 기존 release signing files를 재사용해 `artifacts/webtoon-remote-release.apk`를 version 0.1.2 / versionCode 3으로 갱신한다. 이전 0.1.1 APK는 별도 보존하고, 새 artifact의 SHA-256/evidence를 기록한다.
- v2/v3 서명, zipalign `-P 16`, aapt2 package/version/debuggable=false/manifest, ZIP 무결성, credential scan을 검증한다.
- Gradle sandbox socket 제한, gesture-only 화면의 실제 한계, 실기기 미검증 여부를 숨기지 않는다.
- ADB, 실기기 조작, 업로드, Git push는 하지 않는다. 사용자가 새 APK를 A52s에 설치해 직접 테스트한다.
- 작업 종료 시 변경 파일, 실제 테스트 결과, 새 APK 크기·SHA-256과 설치 시 주의사항을 보고한다.
