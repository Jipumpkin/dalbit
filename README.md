# Dalbit

한국어 | [English](README.en.md)

[Artemis Android](https://github.com/ClassicOldSong/moonlight-android) 기반의 비공식 안드로이드 스트리밍 클라이언트입니다.

PC 게임과 데스크톱을 안드로이드 기기로 스트리밍합니다.

원작과 별개로 기능을 추가하고 UI를 수정한 독립 포크입니다. Artemis, Apollo, Moonlight, Moonlight V+와 관계없습니다.

## 주요 기능

- **Control Deck** — 화면 위에 버튼, 조이스틱, 터치패드를 배치하고 게임별 프로필로 관리합니다. [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)의 Crown 기반.
- **자이로 조준** — 기기를 기울여 마우스나 오른쪽 스틱으로 조준합니다. Moonlight V+ 기반.
- **네트워크별 프리셋** — 내부망, 외부망, 모바일 데이터별 스트리밍 설정.
- **설정 프리셋** — 게임, 원격 모니터, 가상 데스크톱처럼 쓰임새별 화면·조작 설정. 앱마다 연결할 수 있습니다.
- **자동 비트레이트 조절** — 네트워크 상태에 따른 비트레이트 조절. Vibepollo 필요.
- **PC 전원 제어** — WOL 및 절전 기능. 절전은 Vibepollo 필요.
- **확장 키보드** — 기능키, 방향키, 오른쪽 수정키 등을 지원하는 화면 키보드.
- **화면 대응** — 폰, 태블릿, 폴더블에 맞춘 레이아웃. 다크·라이트 테마.
- **한국어 번역** — 누락된 문구를 포함한 한국어 번역.
- **독립 패키지** — 공식 Artemis와 동시 설치 가능.

## 요구 사항

- Android 5.0 이상
- 호스트: [Vibepollo](https://github.com/Nonary/Vibepollo), [Apollo](https://github.com/ClassicOldSong/Apollo), [Sunshine](https://github.com/LizardByte/Sunshine)

일부 기능은 Vibepollo에서만 동작합니다.

## 설치

[Releases](https://github.com/Jipumpkin/dalbit/releases)에서 APK를 다운로드합니다.

대부분의 최신 안드로이드 기기는 `arm64-v8a` 빌드를 사용합니다.

APK를 설치한 뒤 호스트와 페어링하면 됩니다. 기존 Artemis KR 사용자는 덮어 설치할 수 있습니다.

## 설정

### 네트워크별 프리셋

**설정 → 네트워크별 프리셋**을 활성화합니다.

PC·앱 목록 상단의 **네트워크** 버튼에서 프로필을 생성하고 네트워크 카테고리와 해상도, FPS, 비트레이트 등을 지정합니다.

지원 카테고리:

- 내부망
- 외부망
- 모바일 데이터
- 강제 적용

프로필은 **설정 → 네트워크별 프리셋 지정**에서 네트워크별로 할당합니다.

### 설정 프리셋

플로팅 버튼, 터치 모드, 가상 디스플레이, Control Deck 같은 화면·조작 설정을 묶어 저장합니다.

**설정 → 설정 프리셋 관리**에서 만듭니다.

앱 목록에서 앱의 **⋮ → 설정 프리셋**으로 앱마다 프리셋을 연결합니다. 모든 PC의 같은 이름 앱에 한꺼번에 연결할 수도 있습니다. 프리셋을 연결하지 않은 앱은 전역 설정(설정 화면의 값)을 따릅니다.

프리셋은 연결을 시작할 때 정해지며, 스트리밍 중에는 바꿀 수 없습니다.

### Control Deck

스트리밍 빠른 메뉴에서 활성화할 수 있습니다.

스트리밍 중 편집하거나 **설정 → Control Deck 프로필**에서 별도로 관리할 수 있습니다.

버튼 배치, 프리셋, 가져오기 및 내보내기를 지원합니다.

### 자이로 조준

**설정 → 자이로 조준**에서 스트리밍 전에 정할 수 있습니다. 스트리밍 중에는 빠른 메뉴에서 바꿉니다.

- 자이로 모드: 끄기 / 마우스 / 오른쪽 스틱
- 작동 조건: LT(L2) 또는 RT(R2)를 누르는 동안, 또는 항상
- 감도, 가로·세로 반전
- 고성능 모드 (실험적): 센서가 허용하는 최대 속도로 자이로를 읽습니다. 끄면 200Hz입니다. 배터리 소모가 늘어납니다.

자이로 센서가 없는 기기에서는 이 설정이 보이지 않습니다.

### PC 전원 제어

PC 목록에서 WOL 및 절전 기능을 사용할 수 있습니다.

절전 기능은 Vibepollo와 해당 클라이언트 권한 설정이 필요합니다.

### 접속 주소

**PC 카드 ⋮ → PC 세부정보**에서 접속 주소를 시도 순서대로 보고 수정하거나 지울 수 있습니다.

PC 추가에 Tailscale 주소(100.x.x.x, *.ts.net)를 넣으면 VPN 예비 주소로 따로 저장됩니다. DDNS 같은 직접 입력 주소를 덮어쓰지 않고, 다른 주소가 모두 응답하지 않을 때만 사용합니다.

## 제한 사항

- 실제 기기 테스트는 레노버 안드로이드 태블릿 한 대에서 진행했습니다. 그 외 폼팩터는 주로 에뮬레이터로 확인했습니다.
- 폰은 가로 모드만 지원합니다.
- 자동 비트레이트 조절 및 PC 절전 기능은 Vibepollo가 필요합니다.
- 스트리밍 중에는 네트워크별 프리셋과 설정 프리셋을 변경할 수 없습니다.
- 기존 실행 중인 앱에 다른 해상도로 재접속할 경우 가상 디스플레이에 문제가 발생할 수 있습니다.

## 버그 제보

[GitHub Issues](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml)에 등록해 주세요.

가능하면 기기 모델, 앱 버전, 스크린샷을 첨부해 주세요.

앱의 **PC 목록 → ⋮ → 버그 신고**에서도 등록할 수 있습니다.

## 빌드

요구 사항:

- JDK 17
- Android SDK
- Android NDK 27.0.12077973

```
git clone --recursive https://github.com/Jipumpkin/dalbit.git
cd dalbit
gradlew assembleNonRoot_gameKr
```

APK 출력 경로:

```
app/build/outputs/apk/nonRoot_game/kr/
```

별도 서명이 필요한 경우 프로젝트 루트에 `keystore.properties`를 생성합니다.

```
storeFile=서명 키 파일 경로
storePassword=키 저장소 비밀번호
keyAlias=키 별칭
keyPassword=키 비밀번호
```

> [!WARNING]
> 서명 키와 비밀번호는 저장소에 올리지 마세요.

## 라이선스

[GNU General Public License v3.0](LICENSE)

기반 프로젝트:

- [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android)
- [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)

수정 사항은 [NOTICE](NOTICE)에 기록되어 있습니다. Moonlight V+에서 가져온 파일에는 별도 출처를 표기했습니다.
