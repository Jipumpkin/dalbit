<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Dalbit 앱 아이콘">
  <h1>Dalbit</h1>
  <p>PC 게임과 데스크톱을 안드로이드로 스트리밍하는 비공식 클라이언트입니다.</p>
  <p>한국어 · <a href="README.en.md">English</a></p>
  <p>
    <a href="https://github.com/Jipumpkin/dalbit/releases/latest"><img src="https://img.shields.io/github/v/release/Jipumpkin/dalbit?label=Release" alt="최신 릴리스"></a>
    <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84" alt="Android 7.0 이상">
    <a href="LICENSE.txt"><img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="GPL-3.0 라이선스"></a>
  </p>
  <img src="docs/images/ko-dock.webp" alt="게임 스트리밍 화면 위에 Control Deck 버튼과 아래쪽 리퀴드글래스 빠른 메뉴 독이 열린 모습">
  <p><sub>스크린샷의 게임 그림과 PC 이름은 예시입니다.</sub></p>
</div>

Dalbit은 [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)를 포크해 개인이 만들고 관리하는 클라이언트입니다. 화면 조작, 디스플레이 프리셋, 단계별 설정을 더하고 앱 화면을 다시 구성했습니다. 독립 패키지로 빌드되므로 공식 Artemis와 함께 설치할 수 있으며, Artemis, Apollo, Moonlight, Moonlight V+와는 관계없습니다.

## 요구 사항과 설치

- **안드로이드**: Android 7.0 이상
- **호스트**: [Vibepollo](https://github.com/Nonary/Vibepollo), [Apollo](https://github.com/ClassicOldSong/Apollo), [Sunshine](https://github.com/LizardByte/Sunshine)

자동 비트레이트 조절과 PC 절전 기능은 Vibepollo 호스트에서만 동작합니다.

[Releases](https://github.com/Jipumpkin/dalbit/releases)에서 기기에 맞는 APK를 받아 설치한 뒤 호스트 PC와 페어링합니다. 기존 Artemis KR 사용자는 덮어 설치해도 설정과 페어링한 PC가 유지됩니다.

| APK | 대상 기기 |
|---|---|
| `arm64-v8a` | 대부분의 최신 안드로이드 기기 |
| `armeabi-v7a` | 구형 32비트 기기 |
| `x86_64` / `x86` | 에뮬레이터 및 일부 크롬북 |

## 주요 기능

### Control Deck, 자이로 조준, 전체 키보드

[Moonlight V+](https://github.com/qiin2333/moonlight-vplus)의 Crown을 바탕으로 만든 Control Deck으로 게임패드, 키보드, 마우스 버튼과 조이스틱, 터치패드를 화면 위에 배치합니다. 배치는 게임별 프로필로 저장하며, 스트리밍 중이나 설정 화면에서 편집하고 가져오거나 내보낼 수 있습니다. Moonlight V+ 기반의 자이로 조준도 포함해, 기기를 기울여 마우스나 오른쪽 스틱으로 조준할 수 있습니다.

빠른 메뉴에서 여는 전체 키보드는 기능키(F1~F12), 방향키, 오른쪽 수정키를 지원합니다.

![스트리밍 화면 아래쪽에 기능키, 방향키, 오른쪽 수정키를 갖춘 전체 키보드가 펼쳐진 모습](docs/images/ko-keyboard.webp)

### 디스플레이 프리셋과 PC·앱별 설정

스트리밍과 조작 설정은 전역 → PC → 앱 순으로 덮어쓰며, 각 단계는 바꾼 값만 저장합니다. 설정 검색과 다른 앱 설정 가져오기도 지원합니다.

디스플레이 프리셋을 켜면 내부망, 외부망, 모바일 데이터에 맞춰 정해 둔 해상도, FPS, 비트레이트를 적용합니다. 프리셋은 PC마다 따로 둘 수 있습니다. Vibepollo 호스트라면 **자동 비트레이트 조절**을 켤 수 있습니다. 연결이 불안정할 때 비트레이트를 낮추고, 안정되면 다시 올립니다.

![전역과 PC 범위 전환, 설정 검색, 공유 프리셋, 항목별 변경 표시가 보이는 스트리밍 설정 화면](docs/images/ko-settings.webp)

### PC·앱 관리와 상태 창

PC 목록에서 Wake-on-LAN으로 PC를 켜거나 Vibepollo 호스트를 절전 모드로 전환할 수 있습니다. 접속 주소는 시도 순서대로 관리하며, Tailscale 주소는 VPN 예비 주소로 따로 저장합니다. 휴대폰, 태블릿, 폴더블에 맞춰 레이아웃이 달라지며, 현재 다크 테마와 누락된 문구를 채운 한국어 번역을 제공합니다.

| ![온라인 상태의 PC 카드와 앱 열기, 절전, PC별 설정 버튼이 배치된 PC 목록 화면](docs/images/ko-pcs.webp) | ![디스플레이 프리셋 버튼과 앱별 사용자 설정 배지가 보이는 앱 목록 화면](docs/images/ko-apps.webp) |
|---|---|

스트리밍 화면이 아닌 곳의 맨 위 상태 표시줄에서 오른쪽 네트워크·배터리 표시를 누르면 **상태** 창이 열립니다. PC까지의 지연 그래프, 실행 중인 세션 제어, 컨트롤러 배터리, Wi-Fi 신호, 화면 주사율, 기기 온도를 확인하고 네트워크 테스트를 시작할 수 있습니다.

![PC 목록 오른쪽 위에 네트워크, 네트워크 테스트, 실행 중인 세션, 컨트롤러 배터리, Wi-Fi 신호, 화면 주사율, 기기 온도, PC까지 지연 그래프를 보여 주는 상태 창이 열린 모습](docs/images/ko-status.webp)

## 설정 안내

<details>
<summary>디스플레이 프리셋</summary>

**설정 → 네트워크 및 데이터 → 디스플레이 프리셋**에서 켭니다. 다음 중 한 곳에서 프리셋을 만들 수 있습니다.

- PC 목록 오른쪽 위의 **더보기 → 디스플레이 프리셋**
- 앱 목록 위쪽의 디스플레이 프리셋 버튼 → **디스플레이 프리셋 편집**
- **설정 → 비디오** 또는 **네트워크 및 데이터** 맨 위의 **공유 프리셋** (설정 범위가 **PC**나 **앱**이면 **프리셋 관리**)

자기 프리셋이 없는 PC는 **공유 프리셋**을 씁니다. 지원하는 네트워크 카테고리는 **내부망**, **외부망**, **모바일 데이터** 세 가지입니다.

네트워크마다 프리셋을 여러 개 두고 기본값(★)을 정할 수 있습니다. 항목을 끌어 순서를 바꿀 수 있으며, **연결할 때 프리셋 고르기**를 켜면 연결 전에 선택 창이 뜹니다(5초 안에 고르지 않으면 기본값으로 연결됩니다). 기본 프리셋은 **설정 → 네트워크 및 데이터 → 디스플레이 프리셋 지정**에서도 확인할 수 있습니다.

</details>

<details>
<summary>PC·앱별 설정</summary>

설정은 **전역 → PC → 앱** 순으로 덮어쓰며, 각 단계는 바꾼 항목만 저장합니다.

- PC별 설정: **PC 카드 ⋮ → 이 PC의 스트리밍 설정** (또는 설정 화면에서 **PC** 범위 선택)
- 앱별 설정: 앱 목록에서 앱의 **⋮ → 이 앱의 스트리밍 설정**

앱별 설정 화면의 **다른 앱 설정 가져오기**로 다른 앱에서 바꾼 항목을 복사할 수 있습니다(디스플레이 프리셋이 정하는 항목은 제외됩니다). 디스플레이 프리셋이 켜져 있으면 프리셋이 정하는 항목이 앱별 설정보다 우선합니다. 설정은 연결을 시작할 때 적용되며 스트리밍 중에는 바꿀 수 없습니다.

</details>

<details>
<summary>빠른 메뉴와 스트리밍 중 UI</summary>

스트리밍 중 화면 아래쪽 가운데 절반에서 위로 밀어 **빠른 메뉴**를 엽니다. 이 동작은 **설정 → 화면 표시 → 위로 밀어 빠른 메뉴 열기**에서 끌 수 있습니다(기본값 켜짐). 뒤로 버튼이나 **플로팅 버튼**으로도 열 수 있으며, 세 방법 모두 **설정 → 화면 표시 → 뒤로 메뉴**가 켜져 있어야 합니다(기본값 켜짐).

**전체 키보드**는 빠른 메뉴에, **안드로이드 키보드**는 **고급 메뉴**에 있습니다. 키보드는 한 번에 하나만 열립니다.

Android 12 이상에서는 **설정 → 화면 표시 → 스트리밍 중 메뉴 UI**에서 빠른 메뉴, 고급 메뉴, 알림의 바탕을 **리퀴드글래스**(기본값)와 **틴트**(배터리 절약) 중 하나로 고를 수 있습니다(다음 스트리밍부터 적용됩니다). 메뉴와 창, 앱 버튼의 유리 투명도는 **설정 → 화면 표시 → 유리 투명도**에서 조절합니다.

</details>

<details>
<summary>Control Deck</summary>

**설정 → Control Deck → Control Deck 사용**에서 켭니다. 스트리밍 중에는 빠른 메뉴의 **Control Deck** 타일을 짧게 눌러 켜고 끄며, 길게 눌러 **Control Deck 패널**을 엽니다.

프로필은 스트리밍 중 편집하거나 **설정 → Control Deck → Control Deck 프로필**에서 따로 관리할 수 있습니다. **배치 편집**, 빠른 세트, 가져오기 및 내보내기를 지원합니다.

Android 12 이상에서는 **설정 → Control Deck → 버튼 유리**에서 **맑은 유리**(기본값)와 **흐린 유리**를 고를 수 있습니다(다음 스트리밍부터 적용됩니다). 버튼 색은 배치 편집의 **유리 색**에서 정합니다.

</details>

<details>
<summary>자이로 조준</summary>

스트리밍 전에는 **설정 → 컨트롤러 → 자이로 조준**에서 정하고, 스트리밍 중에는 빠른 메뉴에서 바꿉니다. 자이로 센서가 없는 기기에서는 이 항목이 보이지 않습니다.

- **자이로 모드**: 끄기 / 자이로 → 오른쪽 스틱 / 자이로 → 마우스
- **작동 조건**: LT (L2) / RT (R2) / 항상
- **누를 때마다 전환**: 트리거를 한 번 누르면 켜지고 다시 누르면 꺼집니다. 끄면 누르는 동안에만 조준합니다.
- **감도**, **좌우 반전**, **상하 반전**
- **고성능 모드 (실험적)**: 센서가 허용하는 최대 속도로 자이로를 읽습니다(끄면 200Hz). 배터리 소모가 늘어납니다.

</details>

<details>
<summary>PC 전원 제어와 접속 주소</summary>

PC 목록에서 Wake-on-LAN과 **PC 절전**을 사용할 수 있습니다. 절전 기능은 Vibepollo와 해당 클라이언트의 절전 권한 설정이 필요합니다.

**PC 카드 ⋮ → PC 세부정보**에서 접속 주소를 시도 순서대로 확인하고 수정하거나 지울 수 있습니다. **PC 추가**에 Tailscale 주소(`100.64~127.x.x`, `*.ts.net`)를 넣으면 **VPN 예비 (Tailscale)** 칸에 따로 저장됩니다. DDNS 같은 직접 입력 주소를 덮어쓰지 않고, 다른 주소가 모두 응답하지 않을 때만 사용합니다.

</details>

## 제한 사항

- 실제 기기 테스트는 레노버 안드로이드 태블릿 한 대에서 진행했습니다. 그 외 폼팩터는 주로 에뮬레이터로 확인했습니다.
- 휴대폰은 가로 모드만 지원합니다.
- 자동 비트레이트 조절과 PC 절전 기능은 Vibepollo가 필요합니다.
- 유리의 흐림 효과, 흐린 유리 버튼, 스트리밍 중 리퀴드글래스 메뉴는 Android 12 이상에서 동작합니다. 유리 가장자리의 휨 효과는 Android 13 이상에서 보입니다. Android 11 이하에서는 불투명하거나 반투명한 틴트로 표시됩니다.
- 현재 테마는 다크만 고를 수 있습니다.
- 스트리밍 중에는 디스플레이 프리셋과 PC·앱별 설정을 바꿀 수 없습니다.
- 이미 실행 중인 앱에 다른 해상도로 다시 연결하면 가상 디스플레이에 문제가 발생할 수 있습니다.

## 버그 제보

[GitHub Issues](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml)나 앱의 **PC 목록 → 더보기 → 버그 신고**에서 제보할 수 있습니다. 가능하면 기기 모델, 앱 버전, 스크린샷을 함께 첨부해 주세요.

## 빌드

요구 사항: JDK 17, Android SDK, Android NDK `27.0.12077973`

```bash
git clone --recursive https://github.com/Jipumpkin/dalbit.git
cd dalbit
gradlew assembleNonRoot_gameKr
```

빌드된 APK는 `app/build/outputs/apk/nonRoot_game/kr/`에 생성됩니다.

<details>
<summary>별도 서명 설정 (keystore.properties)</summary>

프로젝트 루트에 `keystore.properties` 파일을 만듭니다.

```properties
storeFile=서명 키 파일 경로
storePassword=키 저장소 비밀번호
keyAlias=키 별칭
keyPassword=키 비밀번호
```

> [!WARNING]
> 서명 키와 비밀번호는 저장소에 올리면 안 됩니다.

</details>

## 라이선스

[GNU General Public License v3.0](LICENSE.txt)으로 배포합니다.

기반 프로젝트:

- [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android)
- [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)

수정 사항과 함께 사용한 오픈소스 내역은 [NOTICE](NOTICE)에 기록했습니다. Moonlight V+에서 가져온 파일에는 별도 출처를 표기했습니다.
