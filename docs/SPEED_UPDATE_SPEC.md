# 웹툰 리모트 0.1.5 — 홀드 속도 하한 조정

사용자 요청: 앱 내 `홀드 속도`의 현재 최저 120ms를 더 낮춰 더 빠르게 조절할 수 있게 한다.

## 구현 요구
- 현재 0.1.4 기능(반투명도, compact UI, 대상 앱/거리/위치, 시작 크래시 수정)을 모두 유지한다.
- `RemoteSettings.intervalMs` 정규화 하한을 **60ms**로 낮춘다. 상한 1000ms와 기본값 380ms는 유지한다.
- MainActivity의 `홀드 속도` SeekBar 최소값도 60으로 맞춘다.
- 짧은 interval에서 GestureDescription의 지속시간이 interval을 초과하지 않도록 조정한다. 최소 interval 60ms일 때 지속시간은 40ms, 일반 값은 interval-20ms, 상한은 180ms로 한다. 즉 `gestureDurationMs()`는 normalized interval 기준으로 `(interval - 20).coerceIn(40, 180)`이어야 한다.
- 반복 콜백의 다음 실행 간격은 기존처럼 설정된 interval을 사용하되, gesture duration < interval 불변식을 테스트한다. 중첩 dispatch를 만들지 않는다.
- 설정 저장/기존 설치 마이그레이션은 additive하게 유지한다. 기존 0.1.4 설정은 그대로 읽고, 이전에 저장된 120ms 미만 값이 있다면 정규화한다.

## 테스트
- 하한이 60ms로 clamp되는지 테스트.
- 60..1000의 모든 허용 interval에서 duration이 40..180이고 duration <= interval-20인지 테스트.
- 0/음수 입력도 duration 40ms로 안전하게 정규화되는지 테스트.
- 기존 거리/위치/투명도/홀드 상태 테스트 유지.

## 릴리즈
- versionName 0.1.5, versionCode 6.
- 기존 `signing/webtoon-remote-release.p12`, `signing/release-password.txt` 재사용.
- 현재 0.1.4 APK를 `artifacts/webtoon-remote-release-0.1.4.apk`로 먼저 보존하고 SHA-256 검증.
- 최종 APK는 `artifacts/webtoon-remote-release.apk`.
- 0.1.5 release build, 0.1.4 동일 인증서, v2/v3, zipalign 16, manifest/version/debuggable/launcher, ZIP 무결성, credential scan, tests/lint를 검증한다.
- `artifacts/BUILD-EVIDENCE-0.1.5.md`에 실제 결과와 실기기 미검증 한계를 기록한다.

## 금지
- ADB/실기기 조작/설치, publish, push 금지.
- 새 signing identity 생성 금지.
- APK만 바꾸고 source/build evidence를 갱신하지 않는 방식 금지.
