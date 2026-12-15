# Dalbit

[Artemis Android](https://github.com/ClassicOldSong/moonlight-android)를 고친 비공식 안드로이드 스트리밍 앱입니다. PC 게임과 데스크톱을 폰·태블릿으로 스트리밍합니다.

원작에 없는 것: 네트워크별 화질 프리셋, 화면 터치 컨트롤(Control Deck), 폰·태블릿·폴더블에 맞춘 화면, 한국어 번역.

> [!NOTE]
> Artemis, Apollo, Moonlight, Moonlight V+ 프로젝트와 관계없는 비공식 수정판입니다. 문제는 원작이 아니라 이 저장소의 [Issues](https://github.com/Jipumpkin/dalbit/issues)에 남겨 주세요.

## 버그 제보

실제 기기로는 레노버 태블릿 한 대만 확인했습니다. 폰, 8인치 태블릿, 폴더블은 에뮬레이터로만 봤습니다. 다른 기기에서 이런 문제가 보이면 알려 주세요.

- 화면이 잘리거나 글자·버튼이 겹침
- 노치·펀치홀에 내용이 가려짐
- 폴더블을 접고 펴거나 화면을 돌릴 때 깨짐
- 앱이 꺼지거나 Control Deck 버튼이 안 눌림

PC 목록 오른쪽 위 ⋮ → **버그 신고**를 누르면 앱 버전과 기기 이름이 채워진 양식이 열립니다. [여기](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml)서 직접 써도 됩니다(GitHub 계정 필요). 기기 이름과 스크린샷 한 장이 있으면 됩니다.

## 기능

- **Control Deck**: 스트리밍 화면 위에 버튼, 조이스틱, 터치패드를 배치합니다. 게임마다 프로필을 두고, PC에 연결하지 않아도 편집할 수 있습니다. [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)의 Crown을 가져와 고쳤습니다.
- **자이로 조준**: 폰을 기울여 시점을 움직입니다. Moonlight V+에서 가져왔습니다.
- **전체 키보드**: 노트북 배열 화면 키보드. 오른쪽 Shift·Alt·Ctrl, F1~F12, 방향키가 있습니다.
- **네트워크별 화질 프리셋**: 집 Wi-Fi, 외부, 모바일 데이터를 구분해 각각 정해 둔 해상도·FPS·비트레이트로 연결합니다. 연결이 불안정하면 끊지 않고 비트레이트를 낮춥니다(Vibepollo 필요).
- **PC 전원 버튼**: PC 카드에서 꺼진 PC를 켜고(WOL) 켜진 PC를 절전시킵니다(절전은 Vibepollo 필요).
- **업데이트 확인**: PC 목록 ⋮ → 업데이트 확인.
- **화면 크기 대응**: 폰은 메뉴와 패널을 작게, 8인치 태블릿처럼 낮은 화면은 메뉴를 넓게 씁니다. 폴더블은 스트리밍 중 접고 펴도 맞춰 바뀝니다. 폰은 가로 화면만 지원합니다.
- **한국어**: 원작에서 번역이 빠진 문구까지 옮겼습니다.
- **별도 앱**: 패키지가 달라 공식 Artemis와 같이 설치할 수 있습니다.

## 설치

필요한 것: 안드로이드 5.0 이상. 호스트는 [Vibepollo](https://github.com/Nonary/Vibepollo)나 [Apollo](https://github.com/ClassicOldSong/Apollo)를 권장하고, [Sunshine](https://github.com/LizardByte/Sunshine)도 됩니다. 끊김 없는 비트레이트 변경과 PC 절전은 Vibepollo에서만 됩니다.

1. [Releases](https://github.com/Jipumpkin/dalbit/releases)에서 APK를 받습니다. 대부분의 폰은 `arm64-v8a`입니다.
2. 출처를 알 수 없는 앱 설치를 허용하고 설치합니다.
3. 처음 실행하면 PC와 페어링합니다. 공식 Artemis의 페어링은 이어지지 않습니다.

Artemis KR을 쓰던 분은 그대로 덮어 설치하면 됩니다. 설정과 페어링이 유지됩니다.

> [!TIP]
> 공식 Artemis와 같이 설치하면 `art://` 링크를 열 때 어느 앱으로 열지 묻습니다.

## 사용 방법

### 1. 프리셋 기능 켜기

**설정 → 네트워크별 프리셋**을 켜면 아래 항목이 생깁니다.

| 항목 | 설명 |
|---|---|
| 연결할 때 프리셋 선택 | 프리셋이 여러 개면 고르는 창을 띄움. 끄면 기본 프리셋으로 바로 연결 |
| 집 Wi-Fi 이름 | 내부망으로 볼 Wi-Fi 이름. 여러 개는 쉼표로 구분 |
| 현재 Wi-Fi를 집 Wi-Fi로 등록 | 지금 연결된 Wi-Fi를 등록 (위치 권한 필요) |
| 모바일 데이터 사용량 경고 | 경고할 사용량 (기본 1GB) |
| 자동 비트레이트 조절 | 스트리밍 중 연결 상태에 따라 비트레이트 조절 (기본 꺼짐) |

### 2. 프리셋 만들기

1. **프로필 관리**에서 +로 프로필을 만듭니다.
2. **프로필 카테고리**(내부망 / 외부망 / 모바일 데이터 / 강제 적용)를 고르고 해상도·FPS·비트레이트를 정합니다.
3. 프로필마다 다르게 쓸 설정은 **설정 추가**로 넣습니다. 넣지 않은 설정은 일반 설정 값을 따릅니다.
   - 맨 아래 **프로필에 추가되지 않은 기타 설정**에서 값을 바꿔도 프로필에 저장됩니다.
   - 줄 오른쪽 빨간 아이콘을 누르면 그 설정을 프로필에서 뺍니다.
4. **설정 → 네트워크별 프리셋 지정**에서 네트워크마다 쓸 프로필과 기본 프리셋을 고릅니다.

**강제 적용** 프로필을 사용 중으로 두면 네트워크와 관계없이 그 프로필을 씁니다.

예시:

| 프로필 | 해상도 / FPS / 비트레이트 | 카테고리 |
|---|---|---|
| 집-고화질 | 1440p / 120 / 80Mbps | 내부망 (기본) |
| 집-균형 | 1440p / 60 / 40Mbps | 내부망 |
| 밖-쾌적 | 720p / 120 / 20Mbps | 외부망 (기본) |
| 밖-불안정 | 720p / 30 / 8Mbps | 외부망 |
| 데이터-절약 | 480p / 30 / 3Mbps | 모바일 데이터 (기본) |

한 네트워크에 프리셋이 여러 개면 연결할 때 고릅니다.

### 3. 네트워크 구분 순서

1. 모바일 데이터 또는 데이터 요금제 네트워크 → 모바일 데이터
2. 등록한 집 Wi-Fi → 내부망
3. VPN 사용 중 → 외부망
4. PC가 같은 네트워크에 있거나 사설 IP → 내부망
5. 나머지 → 외부망

그 네트워크에 지정한 프리셋이 없으면 일반 설정으로 연결합니다.

### 4. PC 전원 (Vibepollo)

- 켜진 PC 카드의 노란 초승달 버튼: 세션 없이 PC를 절전시킵니다. 실행 중인 앱은 먼저 종료합니다.
- 꺼진 PC 카드의 초록 전원 버튼: WOL 신호를 보냅니다.
- 누를 때 확인을 받으려면 설정의 **PC 전원 버튼 누를 때 확인**을 켭니다.
- 스트리밍 중 빠른 메뉴의 **종료 후 PC 절전**: 앱을 끄고 PC를 절전시킵니다.
- Vibepollo 웹 UI의 Client Management에서 이 기기에 allow sleep 권한을 켜야 합니다.

### 5. Control Deck

1. 스트리밍 중 뒤로가기(또는 떠 있는 버튼)로 **빠른 메뉴**를 열고 **Control Deck**을 켭니다.
2. **Control Deck** 줄을 누르면 오른쪽에 패널이 열립니다. 프로필, 터치 입력, 진동을 여기서 바꿉니다.
3. **배치 편집**에서 버튼을 추가하고, 끌어서 옮기고, 두 손가락으로 크기를 바꿉니다. 툴바의 **완료**나 뒤로가기로 끝냅니다.
4. **설정 → Control Deck 프로필**에서는 연결 없이 프로필을 만들고 편집하고 가져오기·내보내기를 합니다.

처음에는 버튼 없는 기본 프로필입니다. 배치 편집에서 빠른 세트(게임패드·FPS·MOBA·데스크톱)를 넣거나 버튼을 추가하세요.

패널의 **뒤로가기로 패널 열기**를 켜면 뒤로가기가 빠른 메뉴 대신 이 패널을 엽니다.

## 참고

- 실행 중인 앱에 다시 접속하면, 같은 네트워크에서는 직전 프리셋을 씁니다. 해상도가 다른 프리셋으로 접속하면 PC의 가상 디스플레이가 제대로 바뀌지 않을 수 있습니다.
- 스트리밍 중에는 프리셋을 바꿀 수 없습니다. 해상도를 바꿔 곧바로 재접속하면 가상 디스플레이 정리와 겹쳐 물리 모니터가 복원되지 않는 문제가 있어서입니다. 세션을 끝낸 뒤 다시 연결할 때 고르세요.
- 끊김 없는 비트레이트 변경은 호스트가 지원해야 합니다. Vibepollo는 Client Management에서 이 기기에 View stream 권한이 필요합니다. Apollo 등에서는 비트레이트 낮추기 제안이 나오지 않습니다.
- 응답 시간은 접속 전에 짧게 잰 값이라 실제와 다를 수 있습니다.
- 데이터 사용량은 안드로이드 통계 기준이라 통신사 집계와 조금 다를 수 있습니다.

## 빌드

JDK 17, Android SDK, NDK 27.0.12077973이 필요합니다.

```
git clone --recursive https://github.com/Jipumpkin/dalbit.git
cd dalbit
gradlew assembleNonRoot_gameKr
```

APK는 `app/build/outputs/apk/nonRoot_game/kr/`에 나옵니다.

직접 서명하려면 프로젝트 루트에 `keystore.properties`를 만듭니다(git에서 제외됨).

```
storeFile=서명 키 파일 경로
storePassword=키 저장소 비밀번호
keyAlias=키 별칭
keyPassword=키 비밀번호
```

> [!WARNING]
> 서명 키 파일(`.jks`)과 비밀번호는 저장소에 올리지 마세요.

## 라이선스

원작과 같은 GNU General Public License v3.0입니다. [LICENSE](LICENSE) 참고.

- 원작: [Artemis Android](https://github.com/ClassicOldSong/moonlight-android) © ClassicOldSong 및 기여자
- 기반: [Moonlight Android](https://github.com/moonlight-stream/moonlight-android) © Moonlight 프로젝트 및 기여자
- Control Deck·자이로 조준: [Moonlight V+](https://github.com/qiin2333/moonlight-vplus) © qiin2333, WACrown, cjcxj, Xmqor 및 기여자
- 2026-12-07부터 수정. 바꾼 내용은 [NOTICE](NOTICE)에, V+에서 가져온 파일은 각 파일 첫머리에 적었습니다.

다시 배포할 때도 GPL-3.0 조건을 따라야 합니다.

원작자 [ClassicOldSong](https://github.com/ClassicOldSong), Moonlight 기여자, Crown을 만든 Moonlight V+ 기여자들께 감사드립니다.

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
