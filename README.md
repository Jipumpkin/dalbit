# Dalbit

한국어 | [English](README.en.md)

[Artemis Android](https://github.com/ClassicOldSong/moonlight-android) 기반의 비공식 안드로이드 스트리밍 클라이언트입니다.

PC 게임과 데스크톱을 안드로이드 기기로 스트리밍합니다.

원작과 별개로 기능을 추가하고 UI를 수정한 독립 포크입니다. Artemis, Apollo, Moonlight, Moonlight V+와 관계없습니다.

## 주요 기능

- **Control Deck** — 화면 위에 버튼, 조이스틱, 터치패드를 배치하고 게임별 프로필로 관리합니다. [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)의 Crown 기반.
- **자이로 조준** — 기기를 기울여 마우스나 오른쪽 스틱으로 조준합니다. Moonlight V+ 기반.
- **디스플레이 프리셋** — 내부망, 외부망, 모바일 데이터별 스트리밍 설정. PC마다 따로 관리할 수 있습니다.
- **PC·앱별 설정** — 전역 → PC → 앱 단계로 스트리밍·조작 설정을 덮어씁니다.
- **자동 비트레이트 조절** — 네트워크 상태에 따른 비트레이트 조절. Vibepollo 필요.
- **PC 전원 제어** — WOL 및 절전 기능. 절전은 Vibepollo 필요.
- **확장 키보드** — 기능키, 방향키, 오른쪽 수정키 등을 지원하는 화면 키보드.
- **화면 대응** — 폰, 태블릿, 폴더블에 맞춘 레이아웃. 다크 테마(현재 다크만 지원).
- **한국어 번역** — 누락된 문구를 포함한 한국어 번역.
- **독립 패키지** — 공식 Artemis와 동시 설치 가능.

## 요구 사항

- Android 7.0 이상
- 호스트: [Vibepollo](https://github.com/Nonary/Vibepollo), [Apollo](https://github.com/ClassicOldSong/Apollo), [Sunshine](https://github.com/LizardByte/Sunshine)

일부 기능은 Vibepollo에서만 동작합니다.

## 설치

[Releases](https://github.com/Jipumpkin/dalbit/releases)에서 APK를 다운로드합니다.

대부분의 최신 안드로이드 기기는 `arm64-v8a` 빌드를 사용합니다.

APK를 설치한 뒤 호스트와 페어링하면 됩니다. 기존 Artemis KR 사용자는 덮어 설치할 수 있습니다.

## 설정

### 디스플레이 프리셋

**설정 → 네트워크 및 데이터 → 디스플레이 프리셋**을 켭니다.

PC 목록의 **⋮ → 디스플레이 프리셋**, 앱 목록 상단의 디스플레이 프리셋 버튼(**디스플레이 프리셋 편집**), 또는 설정 화면의 **디스플레이 프리셋 → 프리셋 관리**에서 프리셋을 만듭니다. 자기 프리셋이 없는 PC는 **공유 프리셋**을 씁니다.

지원 카테고리:

- 내부망
- 외부망
- 모바일 데이터

네트워크마다 프리셋을 여러 개 두고 기본값(★)을 지정할 수 있습니다. 끌어서 순서를 바꿀 수 있으며, **연결할 때 프리셋 고르기**를 켜면 연결 전에 선택 창이 뜹니다(5초 안에 고르지 않으면 기본값으로 연결).

기본 프리셋은 **설정 → 네트워크 및 데이터 → 디스플레이 프리셋 지정**에서도 확인할 수 있습니다.

### PC·앱별 설정

설정은 **전역 → PC → 앱** 순으로 덮어쓰며, 각 단계는 바꾼 값만 저장합니다.

- PC별 설정: **PC 카드 ⋮ → 이 PC의 스트리밍 설정** (또는 설정 화면에서 **PC** 범위 선택)
- 앱별 설정: 앱 목록에서 앱의 **⋮ → 이 앱의 스트리밍 설정**

앱별 설정 화면의 **다른 앱 설정 가져오기**로 다른 앱에서 바꾼 항목을 복사할 수 있습니다(디스플레이 프리셋이 정하는 항목 제외). 디스플레이 프리셋이 켜져 있으면 프리셋이 정하는 항목은 앱별 설정보다 우선합니다.

설정은 연결을 시작할 때 적용되며, 스트리밍 중에는 바꿀 수 없습니다.

### 빠른 메뉴

스트리밍 중 화면 아래쪽 가운데 절반에서 위로 밀어 엽니다. **설정 → 화면 표시 → 위로 밀어 빠른 메뉴 열기**로 끌 수 있으며(기본값 켜짐), **플로팅 버튼**이나 뒤로 버튼(**뒤로 메뉴**가 켜져 있을 때)으로도 열 수 있습니다.

**전체 키보드**는 빠른 메뉴에, **안드로이드 키보드**는 고급 메뉴에 있습니다. 키보드는 한 번에 하나만 뜹니다.

Android 12 이상에서는 **설정 → 화면 표시 → 스트리밍 중 메뉴 UI**에서 빠른 메뉴, 고급 메뉴, 알림의 바탕을 **리퀴드글래스**(기본값)와 **틴트**(배터리 절약) 중 하나로 고를 수 있습니다. 다음 스트리밍부터 적용됩니다.

### Control Deck

**설정 → Control Deck → Control Deck 사용**에서 켭니다.

스트리밍 중에는 빠른 메뉴의 **Control Deck** 타일을 짧게 눌러 켜고 끄고, 길게 눌러 **Control Deck 패널**을 엽니다.

프로필은 스트리밍 중 편집하거나 **설정 → Control Deck → Control Deck 프로필**에서 따로 관리할 수 있습니다. 배치 편집, 빠른 세트, 가져오기 및 내보내기를 지원합니다.

Android 12 이상에서는 **설정 → Control Deck → 버튼 유리**에서 **맑은 유리**(기본값)와 **흐린 유리**를 고를 수 있습니다(다음 스트리밍부터 적용). 버튼의 색은 배치 편집의 **유리 색**에서 정합니다.

### 자이로 조준

**설정 → 컨트롤러 → 자이로 조준**에서 스트리밍 전에 정할 수 있습니다. 스트리밍 중에는 빠른 메뉴에서 바꿉니다.

- 자이로 모드: 끄기 / 자이로 → 오른쪽 스틱 / 자이로 → 마우스
- 작동 조건: LT (L2) / RT (R2) / 항상
- 누를 때마다 전환
- 감도, 좌우·상하 반전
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
- 유리의 흐림 효과, 흐린 유리 버튼, 스트리밍 중 리퀴드글래스 메뉴는 Android 12 이상에서 동작합니다. 유리 가장자리의 휨 효과는 Android 13 이상에서 보입니다.
- 현재 테마는 다크만 고를 수 있습니다.
- 스트리밍 중에는 디스플레이 프리셋과 PC·앱별 설정을 변경할 수 없습니다.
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

[GNU General Public License v3.0](LICENSE.txt)

기반 프로젝트:

- [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android)
- [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)

수정 사항은 [NOTICE](NOTICE)에 기록되어 있습니다. Moonlight V+에서 가져온 파일에는 별도 출처를 표기했습니다.
