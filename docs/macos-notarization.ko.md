# macOS 데스크톱 앱 서명과 공증

English: [scripts/README-macos-release.md](../scripts/README-macos-release.md)

Dari 데스크톱 앱(`dari-desktop-app`)의 macOS DMG를 Developer ID로 서명하고 Apple 공증(notarization)을 받는 과정을 정리한 문서입니다.
Windows(`.exe`, `.msi`)와 Linux(`.deb`, `.tar.gz`)는 서명하지 않습니다.

## 한눈에 보기

- 공증은 로컬에서 하지 않고 GitHub Actions `desktop-release.yml`에서 자동으로 합니다.
- arm64는 `macos-15`, x64는 `macos-15-intel` runner에서 따로 빌드합니다.
- 인증 방식은 Apple ID + 앱 전용 암호입니다. App Store Connect API 키 방식은 아직 지원하지 않습니다.
- 서명 인증서는 CI가 만드는 일회용 keychain에만 들어가고, 작업이 끝나면 실패해도 지웁니다.
- 앱(`Dari.app`)과 DMG를 각각 공증하고 staple합니다. 둘 다 통과해야 릴리스 파일이 나옵니다.

| 파일 | 역할 |
| --- | --- |
| [.github/workflows/desktop-release.yml](../.github/workflows/desktop-release.yml) | 4개 OS runner에서 패키징하고 GitHub Release에 첨부 |
| [scripts/setup-macos-signing.sh](../scripts/setup-macos-signing.sh) | 일회용 keychain 생성, 인증서 가져오기, 공증 프로필 저장 |
| [scripts/package-desktop-app.sh](../scripts/package-desktop-app.sh) | 빌드 → 서명 검증 → 공증 → staple → DMG |
| [scripts/verify-macos-signature.sh](../scripts/verify-macos-signature.sh) | 인증서 체인, 팀, hardened runtime, JVM 권한 확인 |
| [dari-desktop-app/packaging/macos-entitlements.plist](../dari-desktop-app/packaging/macos-entitlements.plist) | JVM 실행에 필요한 entitlements |
| [scripts/test-macos-packaging.py](../scripts/test-macos-packaging.py) | 가짜 도구로 파이프라인 순서와 실패 처리를 검증하는 테스트 |

## 처음 한 번만 하는 준비

이 단계는 사람이 직접 해야 합니다. 인증서, 비밀번호, Base64 값은 이슈나 릴리스 노트에 절대 붙이지 않습니다.

### 1. Developer ID Application 인증서

- developer.apple.com → Certificates에서 **Developer ID Application** 인증서를 만듭니다.
  Apple Distribution이나 Developer ID Installer로는 대신할 수 없습니다.
- 새로 만들기 전에 Keychain Access → login → My Certificates에서 기존 Developer ID Application 항목을 펼쳐 개인 키가 함께 있는지 먼저 확인합니다.
- `.cer` 파일에는 개인 키가 없습니다. Keychain Access에서 인증서와 개인 키를 함께 선택해 비밀번호를 걸고 `.p12`로 내보냅니다.

```bash
base64 -i DeveloperID.p12 | pbcopy
```

### 2. 앱 전용 암호와 Team ID

- account.apple.com → 로그인 및 보안 → 앱 전용 암호에서 새 암호를 발급합니다.
- Team ID는 developer.apple.com/account → Membership details에 있는 10자리 값입니다.
- 인증서의 팀과 공증하는 팀이 같아야 합니다.

### 3. GitHub repository secrets

Settings → Secrets and variables → Actions → New repository secret에 아래 다섯 개를 넣습니다.

| 이름 | 값 |
| --- | --- |
| `MACOS_CERTIFICATE_P12_BASE64` | 위에서 만든 `.p12`의 Base64 |
| `MACOS_CERTIFICATE_PASSWORD` | `.p12`를 내보낼 때 정한 비밀번호 |
| `APPLE_ID` | Developer 팀에 접근할 수 있는 Apple 계정 이메일 |
| `APPLE_APP_SPECIFIC_PASSWORD` | 앱 전용 암호 |
| `APPLE_TEAM_ID` | 10자리 Team ID |

`GITHUB_TOKEN`은 Actions가 자동으로 넣어 주므로 따로 만들 필요가 없습니다.
크래시 리포트용 `DARI_SENTRY_DSN`은 공증과 무관하며, 없으면 크래시 리포트만 꺼집니다.

## 릴리스할 때

1. `gradle/libs.versions.toml`의 `dariDesktop` 버전을 올리고 태그를 만듭니다. 보통은 `/release` 또는 `/release desktop <version>` 스킬로 진행합니다.
2. Actions → **Desktop App Release** → Run workflow에서 `tag`를 입력합니다.
   - `ref`는 비워 두면 태그를 빌드합니다. 빌드 스크립트만 고쳐서 같은 버전을 다시 패키징할 때 커밋이나 브랜치를 넣습니다.
   - 태그와 `dariDesktop` 버전이 다르면 첫 단계에서 실패합니다.
3. 4개 runner가 모두 끝나면 `publish` job이 결과물을 해당 태그의 GitHub Release에 올립니다. 릴리스가 없으면 draft로 만듭니다.

## 파이프라인 단계

macOS runner에서 일어나는 순서입니다.

### 1. 인증 정보 준비 (`setup-macos-signing.sh`)

1. secrets가 모두 있는지, Team ID 형식이 맞는지 확인합니다.
2. `$RUNNER_TEMP/dari-signing.keychain-db`에 무작위 비밀번호로 일회용 keychain을 만들고, Base64를 디코딩한 `.p12`를 가져옵니다. login keychain은 건드리지 않습니다.
3. `codesign --keychain`도 사용자 검색 목록에서 identity를 찾기 때문에, 이 keychain을 검색 목록 맨 앞에 추가합니다.
4. 이 keychain에서 `APPLE_TEAM_ID`로 끝나는 Developer ID Application identity가 **정확히 하나**인지 확인하고 `MACOS_SIGNING_IDENTITY`로 내보냅니다.
5. `xcrun notarytool store-credentials dari-release`로 Apple ID와 앱 전용 암호를 공증 프로필로 저장합니다. 실패하면 Apple ID와 암호를 가린 로그를 출력합니다.

### 2. 빌드와 서명 (`package-desktop-app.sh`)

1. `DARI_MACOS_SIGN=true`로 `:dari-desktop-app:createReleaseDistributable`을 실행합니다. `build.gradle.kts`의 `macOS { signing { ... } }`가 이 값과 위에서 내보낸 identity·keychain을 읽습니다.
   - Compose가 JAR 안의 네이티브 라이브러리를 서명하고, JDK 17 jpackage가 나머지를 서명한 뒤, Compose가 runtime을 다시 서명합니다.
   - hardened runtime과 secure timestamp를 씁니다.
2. `Info.plist`의 버전과 bundle ID(`io.github.easyhooon.dari.desktop`)가 맞는지 확인합니다.
3. `verify-macos-signature.sh`로 다음을 확인합니다.
   - Developer ID 인증서 체인과 Team ID
   - 앱, `Contents/runtime`, `libjvm.dylib` 각각의 hardened runtime 플래그, timestamp, TeamIdentifier
   - 앱 실행 파일에 `macos-entitlements.plist`의 JVM 권한이 모두 있는지
4. 서명된 앱을 다시 빌드하지 않고 실제로 실행해 봅니다(`smoke-test-desktop-app.sh --skip-build`).

### 3. 앱 공증과 staple

1. `ditto`로 `Dari.app`을 zip으로 묶어 `notarytool submit --wait --timeout 30m`으로 제출합니다.
2. 결과 JSON의 `status`가 `Accepted`가 아니면 바로 실패합니다. 로그에 submission ID가 찍히므로 원인은 `xcrun notarytool log <ID>`로 봅니다.
3. 앱에 티켓을 붙이고(`stapler staple`) 확인합니다(`stapler validate`). DMG에 넣기 전에 앱 자체에 붙여 두는 이유는, 앱 내 업데이트가 오프라인에서도 Gatekeeper를 통과하게 하기 위해서입니다.
4. `spctl --assess --type execute`로 Gatekeeper 검사를 합니다.

### 4. DMG 서명, 공증, staple

1. `dmgbuild`와 `packaging/dmg/dmg-settings.py`로 DMG 창 배치(배경 화살표, 아이콘 위치)를 만듭니다. Finder 스크립트를 쓰지 않습니다.
2. DMG를 `codesign --timestamp`로 서명하고 `--verify --strict`로 확인합니다.
3. 앱과 같은 방식으로 DMG를 공증하고 staple합니다.
4. `spctl --assess --type open`을 통과하면 `build/release/Dari-<version>-<arm64|x64>.dmg`로 복사하고 `.sha256`을 만듭니다. staple하면 DMG 바이트가 바뀌므로 해시는 반드시 마지막에 만듭니다.

### 5. 정리

`Remove temporary macOS credentials` 단계가 `if: always()`로 일회용 keychain, `.p12`, 공증 인증 로그를 지웁니다. 빌드가 실패해도 실행됩니다.

## 설계상 결정

- **ad-hoc 서명으로 넘어가지 않습니다.** 릴리스 패키징에서 인증 정보가 하나라도 없으면 실패합니다. 로컬 smoke test는 인증 정보 없이도 돌아갑니다.
- **staple을 재시도합니다.** Apple 티켓 서비스가 가끔 연결을 끊습니다(`NSURLErrorDomain -1005`, "Error 68"). `staple`과 `validate`를 각각 최대 5번, 15초·30초·45초·60초 간격으로 다시 시도합니다. 둘을 따로 재시도하므로, 이미 성공한 staple을 다시 하거나 validate 실패 때문에 횟수를 다 써 버리지 않습니다.
- **JVM 권한을 유지합니다.** JVM은 런처 프로세스 안에서 돌기 때문에 앱 실행 파일에 JIT 관련 entitlements(`allow-jit`, `allow-unsigned-executable-memory`, `disable-library-validation` 등)가 있어야 합니다. 같은 파일을 앱과 runtime 양쪽에 씁니다.
- **업데이터는 Team ID를 고정하지 않습니다.** 앱 내 업데이터는 서명이 유효한지만 확인합니다. Team ID를 고정하는 건 서명 도입과 별개로 다룰 변경입니다.

## 문제 해결

| 증상 | 확인할 것 |
| --- | --- |
| `Could not import the certificate and private key` | `.p12`에 개인 키가 들어 있는지, `MACOS_CERTIFICATE_PASSWORD`가 맞는지 |
| `Expected one valid Developer ID Application identity` | 인증서 종류가 Developer ID Application인지, 팀이 `APPLE_TEAM_ID`와 같은지, 만료되지 않았는지 |
| `Could not validate the Apple notarization credentials` | 앱 전용 암호가 폐기되지 않았는지, Apple 계정이 해당 팀에 속하는지. 로그는 값이 가려진 채 출력됩니다 |
| `Apple did not accept the submission` | 로그의 submission ID로 `xcrun notarytool log <ID>`를 실행해 서명되지 않은 바이너리나 빠진 hardened runtime을 찾습니다 |
| `stapler ... failed after 5 attempts` | Apple 서비스 장애일 가능성이 큽니다. 잠시 뒤 workflow를 다시 실행합니다 |
| Compose 서명 단계에서 실패 | 실패 시 `Show Compose signing logs` 단계가 `createReleaseDistributable` 로그 끝부분을 보여 줍니다 |

## 확인 방법

파이프라인 테스트는 인증 정보, 서명, Apple 업로드 없이 가짜 도구로 돌아갑니다.

```bash
python3 scripts/test-macos-packaging.py
```

받은 DMG를 실제 Mac에서 확인할 때 쓰는 명령입니다.

```bash
shasum -a 256 -c Dari-<version>-arm64.dmg.sha256
```

```bash
xcrun stapler validate Dari-<version>-arm64.dmg
```

```bash
spctl --assess --type open --context context:primary-signature --verbose=2 Dari-<version>-arm64.dmg
```

```bash
codesign --verify --deep --strict --verbose=2 /Applications/Dari.app
```

```bash
spctl --assess --type execute --verbose=2 /Applications/Dari.app
```

새 버전을 공개하기 전에는 arm64와 Intel Mac 양쪽에서 브라우저로 DMG를 받아 온라인·오프라인 첫 실행을 확인하고, 이전 공개 버전에서 앱 내 업데이터로 올라오는지도 확인합니다.
자세한 체크리스트는 [scripts/README-macos-release.md](../scripts/README-macos-release.md)의 "Before publishing" 절에 있습니다.
