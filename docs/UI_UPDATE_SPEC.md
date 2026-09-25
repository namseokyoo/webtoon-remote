# 웹툰 리모트 0.1.3 — 반투명 리모컨 + release UI

현재 설치된 release 0.1.2(versionCode 3)의 업데이트를 만든다. 기존 `signing/webtoon-remote-release.p12`와 `signing/release-password.txt`를 반드시 재사용해 같은 인증서로 versionCode 4 / versionName 0.1.3을 만든다. 현재 0.1.2 APK는 `artifacts/webtoon-remote-release-0.1.2.apk`로 먼저 보존한다.

## 기능

1. 리모컨 설정에 `투명도`를 추가한다.
   - 0~70% 범위, 기본 12%.
   - 0%는 불투명, 값이 높을수록 더 투명.
   - 실제 overlay panel alpha는 `(100 - transparencyPercent) / 100f`로 적용한다.
   - 설정 변경 시 표시 중인 패널에 재시작 없이 즉시 반영한다.
   - 기존 설치의 새 키는 기본값으로 안전하게 마이그레이션한다.
   - 투명해도 버튼의 터치 영역과 접근성 contentDescription은 유지한다.
2. 기존 이동량·홀드 속도·위치 설정은 유지하고 기능을 깨지 않는다.
3. 순수 로직 테스트에 투명도 clamp/default/alpha 매핑을 추가한다.

## Release-grade UI 방향

기존 긴 설명 나열형 화면을 utility-first, compact한 단일 설정 화면으로 재구성한다. Android Views와 기존 의존성만 사용하며 Compose/네트워크/대형 UI 라이브러리는 추가하지 않는다.

- 화면 상단: 간결한 브랜드 헤더 `웹툰 리모트`와 짧은 한 줄 설명만 표시.
- 첫 카드: `리모컨 사용` Switch, 현재 상태(준비됨/권한 필요/대상 앱 없음)를 한눈에 표시. 접근성·오버레이 권한은 compact 상태 row와 설정 버튼으로 제공한다.
- 두 번째 카드: `리모컨 설정`.
  - 이동량, 홀드 속도, 투명도, 가로 위치, 세로 위치를 label + 현재값 + 48dp 이상 터치 가능한 SeekBar로 구성.
  - 설명은 각 항목에 한 줄 이내로 줄인다. 초기화 버튼은 secondary 스타일.
- 세 번째 카드: `대상 앱`.
  - 선택된 앱 수/이름을 요약해서 보여주고, 앱 체크박스 목록은 접기/펼치기 가능한 영역으로 만든다.
  - 대상 앱이 없을 때만 목록을 기본 펼쳐 설정을 유도한다.
- 네 번째 영역: `권한 및 도움말`은 기본 접힘.
  - 접근성 용도, 오버레이 권한, 제한된 설정, 개인정보, gesture-only 제한 등 기존의 긴 설명은 이 영역 안에 보존하되 짧은 bullet/문단으로 정리한다.
  - 메인 화면에 raw package ID, 구현 세부사항, 장황한 정책 문구를 노출하지 않는다. 앱 목록 행 안의 package ID는 필요하면 보조 텍스트로 유지한다.
- 시각 토큰: 밝은 중립 배경, 흰색 rounded card, 한 가지 primary accent, 명확한 primary/secondary button 대비, 일관된 8dp spacing, 48dp touch target, 충분한 색 대비. 기존 Theme.Material Views 안에서 `GradientDrawable`/색상/텍스트 크기로 구현한다.
- 상태바/네비게이션 바 색상과 edge inset을 정리하고, 큰 글꼴·회전·접근성 서비스 상태에서도 overflow/잘림이 없게 한다.
- TalkBack heading/contentDescription/SeekBar 현재값을 유지한다.
- 설명을 단순 삭제해 권한 의미를 숨기지 말고, 필요한 고지와 복구 방법은 접힌 도움말에서 접근 가능하게 한다.

## 검증/산출물

- `RemoteSettingsTest`와 기존 테스트 전부 통과.
- 가능한 범위에서 독립 lint와 offline release build 실행. Gradle socket 제한은 사실대로 기록.
- v2/v3 signing, same certificate continuity vs 0.1.2, zipalign -P16, aapt2 package/version/debuggable=false, ZIP integrity, credential scan 검증.
- `artifacts/webtoon-remote-release.apk`는 0.1.3으로 갱신하고 `BUILD-EVIDENCE-0.1.3.md`에 크기·SHA-256·명령 결과를 기록한다. 이전 0.1.2 APK와 debug APK는 보존한다.
- 실제 A52s 설치/화면 QA는 사용자가 수행한다. ADB, 업로드, Git push는 하지 않는다.
- 작업 종료 시 변경 파일과 실제 검증 결과, 알려진 gesture hold 제한을 보고한다.
