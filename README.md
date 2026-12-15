# Dalbit

[Artemis Android](https://github.com/ClassicOldSong/moonlight-android)를 바탕으로 만든 **비공식 수정판**입니다. PC 게임과 데스크톱을 안드로이드 폰·태블릿으로 스트리밍합니다.

원작에 더해 **네트워크별 화질 프리셋**, **Control Deck**(터치 버튼 배치 편집), **폰·태블릿·폴더블에 맞춘 새 디자인**과 **한국어 번역**을 넣었습니다.

> [!NOTE]
> 이 저장소는 원작 Artemis, Apollo, Moonlight, Moonlight V+ 프로젝트와 관계가 없는 **비공식 수정판**입니다.
> 사용 중 문제가 생기면 원작 저장소가 아니라 이 저장소의 [Issues](https://github.com/Jipumpkin/dalbit/issues)에 남겨 주세요.

## 버그 제보를 부탁드립니다

Dalbit은 개인이 만드는 앱이라 **직접 확인할 수 있는 기기가 많지 않습니다.** 실제 기기 테스트는 레노버 태블릿 한 대로 했고, 폰·8인치 태블릿·폴더블은 에뮬레이터로만 확인했습니다.

그래서 아래와 같은 문제를 알려 주시면 정말 큰 도움이 됩니다.

- 화면이 잘리거나, 글자·버튼이 겹치거나, 너무 크거나 작게 보일 때
- 노치나 펀치홀 카메라에 내용이 가려질 때
- 폴더블을 접거나 펼 때, 화면을 돌릴 때 이상해질 때
- 앱이 갑자기 꺼지거나, Control Deck 버튼이 제대로 눌리지 않을 때

앱의 PC 목록 오른쪽 위 **⋮ → 버그 신고**를 누르면 앱 버전과 기기 이름이 채워진 신고 양식이 열립니다. 브라우저에서 [버그 신고하기](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml)로 바로 가도 됩니다. **기기 이름과 문제 화면의 스크린샷**만 있어도 대부분 원인을 찾을 수 있습니다. GitHub 계정이 필요합니다.

## 추가된 기능

- **Control Deck**: 스트리밍 화면 위에 버튼, 조이스틱, 터치패드를 자유롭게 배치하는 터치 컨트롤입니다. 게임마다 프로필을 따로 만들고 PC에 연결하지 않고도 편집할 수 있습니다. [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)의 Crown 기능을 가져와 다듬었습니다.
- **자이로 조준**: 폰을 기울여 시점을 움직입니다(Moonlight V+에서 가져옴).
- **전체 키보드**: 노트북 배열의 화면 키보드입니다. 오른쪽 Shift·Alt·Ctrl, F1~F12, 방향키를 모두 갖췄습니다.
- **업데이트 확인**: PC 목록의 ⋮ → 업데이트 확인에서 새 버전이 있는지 바로 알 수 있습니다.
- **네트워크별 화질 프리셋**: 집 / 밖 / 모바일 데이터를 알아서 구분해 네트워크마다 정해 둔 해상도·FPS·비트레이트로 연결합니다. 연결이 불안정하면 끊김 없이 비트레이트를 낮춥니다(Vibepollo).
- **PC 전원 버튼**: PC 카드에서 바로 꺼진 PC를 켜고(WOL), 켜진 PC를 절전시킵니다(Vibepollo).
- **새 디자인**: 어두운 화면에 한 가지 밝은 색만 쓰는 차분한 디자인입니다. PC·앱 목록, 빠른 메뉴, 설정, 연결 중 화면을 새로 만들었습니다.
- **폰·태블릿·폴더블 대응**: 폰에서는 메뉴와 패널을 작고 촘촘하게, 8인치 태블릿처럼 낮은 화면에서는 메뉴를 넓게 펼칩니다. 폴더블은 스트리밍 중에 접거나 펴도 화면 크기에 맞춰 바뀝니다. 폰은 가로 화면으로만 씁니다.
- **한국어 번역**: 원작에서 빠져 있던 문구까지 한국어로 옮겼습니다.
- **공식 앱과 함께 설치**: `Dalbit`이라는 별도 앱이라 공식 Artemis와 같이 쓸 수 있습니다.

자세한 사용법은 아래 [사용 방법](#사용-방법)을 참고해 주세요.

## 설치

**요구 사항**: 안드로이드 5.0 이상, 호스트는 [Vibepollo](https://github.com/Nonary/Vibepollo) 또는 [Apollo](https://github.com/ClassicOldSong/Apollo) 권장 ([Sunshine](https://github.com/LizardByte/Sunshine)도 사용 가능). 재연결 없는 비트레이트 변경과 PC 절전은 Vibepollo에서만 됩니다.

1. [Releases](https://github.com/Jipumpkin/dalbit/releases)에서 APK를 받습니다. 대부분의 스마트폰은 `arm64-v8a` 버전을 받으면 됩니다.
2. "출처를 알 수 없는 앱 설치"를 허용하고 설치합니다.
3. 공식 Artemis와 별개의 앱이라, 처음 실행할 때 PC와 한 번 다시 페어링해야 합니다.

이전 이름인 Artemis KR을 쓰고 있었다면 그대로 업데이트하면 됩니다. 같은 앱이라 설정과 페어링이 유지됩니다.

> [!TIP]
> 공식 Artemis와 함께 설치하면 `art://` 링크를 열 때 어느 앱으로 열지 묻는 창이 뜰 수 있습니다.

## 사용 방법

### 1. 기능 켜기

**설정 → 네트워크별 프리셋**을 켜면 아래 항목을 쓸 수 있습니다.

| 항목 | 설명 |
|---|---|
| 연결할 때 프리셋 선택 | 프리셋이 여러 개일 때 선택창 표시. 끄면 기본 프리셋으로 바로 연결 |
| 집 Wi-Fi 이름 | 내부망으로 인식할 Wi-Fi 이름. 여러 개는 쉼표로 구분 |
| 현재 Wi-Fi를 집 Wi-Fi로 등록 | 지금 연결된 Wi-Fi를 바로 등록 (위치 권한 필요) |
| 모바일 데이터 사용량 경고 | 경고할 사용량 선택 (기본 1GB) |
| 자동 비트레이트 조절 | 연결 상태에 따라 스트리밍 중 비트레이트 자동 조절 (기본 꺼짐) |

### 2. 프리셋 만들기

1. **프로필 관리**에서 +를 눌러 프로필을 만듭니다.
2. 편집 화면에서 **프로필 카테고리**(내부망 / 외부망 / 모바일 데이터 / 강제 적용)를 고르고, 해상도·FPS·비트레이트를 정합니다.
3. 그 밖에 프로필마다 다르게 쓸 설정은 **설정 추가**로 골라 넣습니다. 넣지 않은 설정은 전역 설정(일반 설정 화면의 값)을 따릅니다.
   - 맨 아래 **프로필에 추가되지 않은 기타 설정**을 펼쳐 바로 값을 바꿔도 프로필에 저장됩니다.
   - 줄 오른쪽의 빨간 아이콘을 누르면 그 설정을 프로필에서 빼고 전역 설정을 따르게 합니다.
4. 저장한 뒤 **설정 → 네트워크별 프리셋 지정**에서 네트워크마다 쓸 프로필과 기본 프리셋을 고릅니다.

**강제 적용** 카테고리의 프로필을 사용 중으로 고르면 네트워크와 관계없이 항상 그 프로필이 쓰입니다.

예를 들면 이렇게 구성할 수 있습니다.

| 프로필 | 해상도 / FPS / 비트레이트 | 카테고리 |
|---|---|---|
| 집-고화질 | 1440p / 120 / 80Mbps | 내부망 (기본) |
| 집-균형 | 1440p / 60 / 40Mbps | 내부망 |
| 밖-쾌적 | 720p / 120 / 20Mbps | 외부망 (기본) |
| 밖-불안정 | 720p / 30 / 8Mbps | 외부망 |
| 데이터-절약 | 480p / 30 / 3Mbps | 모바일 데이터 (기본) |

"(기본)"으로 표시한 프로필이 해당 네트워크의 기본 프리셋입니다. 한 네트워크에 프리셋이 여러 개면 연결할 때 고를 수 있습니다.

### 3. 네트워크는 이렇게 구분합니다

1. 모바일 데이터(또는 데이터 요금제 네트워크) → **모바일 데이터**
2. 등록한 집 Wi-Fi → **내부망**
3. VPN 사용 중 → **외부망**
4. PC가 같은 네트워크에 있거나 사설 IP → **내부망**
5. 그 밖의 경우 → **외부망**

해당 네트워크에 지정된 프리셋이 없으면 원래 설정 그대로 연결합니다.

### 4. PC 절전 (Vibepollo)

- **PC 목록에서 절전**: 켜져 있는 PC 카드의 노란 초승달 버튼을 누르면 세션을 열지 않고 PC를 절전 모드로 보냅니다. 실행 중인 앱이 있으면 먼저 종료합니다.
- **PC 켜기**: 꺼진 PC 카드의 초록 전원 버튼을 누르면 WOL 신호를 보냅니다.
- 버튼을 누를 때 한 번 더 물어보게 하려면 설정의 **PC 전원 버튼 누를 때 확인**을 켭니다.
- **세션 종료 후 절전**: 스트리밍 중 게임 메뉴의 **세션 종료 후 PC 절전**으로 앱을 종료한 뒤 절전합니다.
- Vibepollo 웹 UI의 Client Management에서 해당 기기에 절전 권한(allow sleep)을 켜야 합니다.

### 5. Control Deck

1. 스트리밍 중 뒤로가기(또는 화면의 떠 있는 버튼)로 **빠른 메뉴**를 열고, 아래쪽 **Control Deck**을 켭니다.
2. **Control Deck** 줄을 누르면 오른쪽에 패널이 열립니다. 여기서 프로필을 고르고 터치 입력, 진동을 켜고 끕니다.
3. **배치 편집**을 누르면 버튼을 추가하고, 끌어서 옮기고, 두 손가락으로 크기를 바꿀 수 있습니다. 위쪽 툴바의 **완료**나 뒤로가기로 끝냅니다.
4. **설정 → Control Deck 프로필**에서는 PC에 연결하지 않고도 프로필을 만들고 편집하고, 가져오기·내보내기를 할 수 있습니다.

패널의 **뒤로가기로 패널 열기**를 켜면 뒤로가기가 빠른 메뉴 대신 Control Deck 패널을 엽니다.

## 알아 두면 좋은 점

- **실행 중인 앱에 다시 접속할 때**는 같은 네트워크라면 직전에 쓴 프리셋을 그대로 씁니다. 해상도가 다른 프리셋으로 바꿔 접속하면 PC의 가상 디스플레이가 제대로 바뀌지 않을 수 있습니다.
- **스트리밍 중에는 프리셋을 바꿀 수 없습니다.** 해상도가 다른 프리셋으로 곧바로 다시 접속하면 PC의 가상 디스플레이 정리와 겹쳐 물리 모니터가 복원되지 않는 문제가 있어 뺐습니다. 다른 프리셋은 세션을 종료한 뒤 다시 연결할 때 고르세요.
- **재연결 없는 비트레이트 변경**은 호스트가 지원해야 합니다. Vibepollo에서는 웹 UI의 Client Management에서 해당 기기에 "View stream" 권한이 있어야 하고, 지원하지 않는 호스트(Apollo 등)에서는 비트레이트 낮추기 제안이 나오지 않습니다.
- **응답 시간**은 접속 전에 간단히 재는 값이라 실제 속도와는 차이가 있을 수 있습니다.
- **데이터 사용량**은 안드로이드 통계 기준이라 통신사 집계와 조금 다를 수 있습니다.

## 직접 빌드하기

JDK 17, Android SDK, NDK 27.0.12077973이 필요합니다.

```
git clone --recursive https://github.com/Jipumpkin/dalbit.git
cd dalbit
gradlew assembleNonRoot_gameKr
```

결과물은 `app/build/outputs/apk/nonRoot_game/kr/`에 생성됩니다.

직접 서명하려면 프로젝트 루트에 `keystore.properties`를 만들어 주세요. 이 파일은 git에서 제외되어 있습니다.

```
storeFile=서명 키 파일 경로
storePassword=키 저장소 비밀번호
keyAlias=키 별칭
keyPassword=키 비밀번호
```

> [!WARNING]
> 서명 키 파일(`.jks`)과 비밀번호는 저장소에 올리지 마세요.

## 라이선스

원작과 같이 **GNU General Public License v3.0**을 따릅니다. 자세한 내용은 [LICENSE](LICENSE)를 참고해 주세요.

- 원작: [Artemis Android](https://github.com/ClassicOldSong/moonlight-android) © ClassicOldSong 및 기여자
- 기반: [Moonlight Android](https://github.com/moonlight-stream/moonlight-android) © Moonlight 프로젝트 및 기여자
- Control Deck·자이로 조준: [Moonlight V+](https://github.com/qiin2333/moonlight-vplus) © qiin2333, WACrown, cjcxj, Xmqor 및 기여자
- 수정: 2026-12-07부터. 무엇을 언제 바꿨는지는 [NOTICE](NOTICE)에, V+에서 가져온 파일은 파일 첫머리에 적어 두었습니다.

원작의 저작권은 원작자와 기여자에게 있습니다. 이 수정판을 다시 배포할 때도 GPL-3.0 조건을 따라야 합니다.

## 감사의 말

훌륭한 원작을 만들어 준 [ClassicOldSong](https://github.com/ClassicOldSong)과 Moonlight 프로젝트 기여자들, Control Deck의 바탕이 된 Crown을 만든 Moonlight V+ 기여자들께 감사드립니다.

---

<details>
<summary>원작 README (영문)</summary>



# Artemis Android

Previously named Moonlight Noir

An open source client for [Apollo](https://github.com/ClassicOldSong/Apollo)/[Sunshine](https://github.com/LizardByte/Sunshine).

Artemis Android will allow you to stream your collection of games from your Windows PC to your Android device,
whether in your own home or over the internet.

Artemis is currently the best fork of Moonlight with loads of optimizations for office usage.

A more seamless experience with virtual display will be Artemis paired with [Apollo](https://github.com/ClassicOldSong/Apollo).

# Features

If you switch back to the main stream version, you'll be missing the following awesome features which are very unlikely to be added there:

1. Custom virtual buttons with import and export support.
2. [Custom resolutions](https://github.com/moonlight-stream/moonlight-android/pull/1349).
3. Custom bitrates.
4. [Multiple mouse mode switching](https://github.com/moonlight-stream/moonlight-android/pull/1304) (normal mouse, [multi-touch](https://github.com/moonlight-stream/moonlight-android/pull/1364), touchpad, disabled, local cursor mode).
5. Optimized virtual gamepad skins and free joystick.
6. External monitor mode.
7. Joycon D-pad support.
8. Simplified performance information display.
9. [Game back menu](https://github.com/moonlight-stream/moonlight-android/pull/1171).
10. Custom shortcut commands.
11. Easy soft keyboard switching.
12. Portrait mode.
13. Display on top mode, useful for foldable phones.
14. [Virtual touchpad space and sensitivity adjustment](https://github.com/moonlight-stream/moonlight-android/issues/1348#issuecomment-2236344729) for playing right-click view games, such as Warcraft.
15. Force use device's own vibration motor (in case your gamepad's vibration is not effective).
16. Gamepad debugging page to view gamepad vibration and gyroscope information, as well as Android kernel version information.
17. Trackpad tap/scrolling support
18. Natural track pad mode with touch screen
19. Non-QWERTY keyboard layout support
20. Quick Meta key with physical BACK button
21. Frame rate lock fix for some devices
22. Video scale mode: Fit/Fill/Stretch
23. View pan/zoom support
24. Rotate screen in-game
25. Add option to quit app directly
26. Samsung DeX scrolling support
27. Proper click/scroll/right-click for trackpad on generic Android tablet when using local cursor
28. Virtual Display integration with [Apollo](https://github.com/ClassicOldSong/Apollo)
29. Server Command integration with [Apollo](https://github.com/ClassicOldSong/Apollo)
30. Clipboard sync (requires Apollo)
31. SBS 3D for external Displays (Using AI MiDaS v2 Lite)

# Disclaimer

This is the `go away` version of Moonlight Android.

I got kicked from Moonlight and Sunshine's Discord server literally for helping people out.

This is what I got for finding a bug, opened an issue, getting no response, troubleshoot myself, fixed the issue myself, shared it by PR to the main repo hoping my efforts can help someone else during the maintainance gap.

Yes, I'm going away. Fixes and improvements on this fork are not necessarily be merged to the main repo either. I have also started [a fork of Sunshine called Apollo](https://github.com/ClassicOldSong/Apollo) and will add useful features that will never get merged by the main repo shortly. [Apollo](https://github.com/ClassicOldSong/Apollo) and [Moonlight Noir](https://github.com/ClassicOldSong/moonlight-android) will no longer be compatible with OG Sunshine and OG Moonlight eventually, but they'll work even better with much more carefully designed features.

The main repo had stayed silent for 5 months, with nobody actually responding to issues, and people are getting totally no help besides the limited FAQ in their Discord server. I tried to answer issues and questions, solve problems within my ablilty but I got kicked out just for helping others.

**PRs for feature improvements are welcomed here unlike the main repo, your ideas are more likely to be appreciated and your efforts are actually being respected. We welcome people who can and willing to share their efforts, helping yourselves and other people in need.**

**Update**: They have contacted me and apologized for this incident, but the fact it **happened** still motivated me to start my own fork.

## Downloads
* [Download APK directly](https://github.com/ClassicOldSong/moonlight-android/releases)
* [Use Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.limelight.noir%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FClassicOldSong%2Fmoonlight-android%22%2C%22author%22%3A%22ClassicOldSong%22%2C%22name%22%3A%22Artemis%22%2C%22additionalSettings%22%3A%22%7B%5C%22apkFilterRegEx%5C%22%3A%5C%22nonRoot%5C%22%2C%5C%22matchGroutToUse%5C%22%3A%5C%22%241%5C%22%2C%5C%22versionExtractionRegEx%5C%22%3A%5C%22v(.%2B)%5C%22%7D%22%7D) (recommended)

## Building
* Install Android Studio and the Android NDK
* Run ‘git submodule update --init --recursive’ from within moonlight-android/
* In moonlight-android/, create a file called ‘local.properties’. Add an ‘ndk.dir=’ property to the local.properties file and set it equal to your NDK directory.
* Build the APK using Android Studio or gradle

## Authors

* [Cameron Gutman](https://github.com/cgutman)  
* [Diego Waxemberg](https://github.com/dwaxemberg)  
* [Aaron Neyer](https://github.com/Aaronneyer)  
* [Andrew Hennessy](https://github.com/yetanothername)

Moonlight is the work of students at [Case Western](http://case.edu) and was
started as a project at [MHacks](http://mhacks.org).

</details>
