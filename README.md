# Dalbit

한국어 | [English](README.en.md)

[Artemis Android](https://github.com/ClassicOldSong/moonlight-android) 기반의 비공식 안드로이드 스트리밍 클라이언트입니다.

PC 게임과 데스크톱을 안드로이드 기기로 스트리밍합니다.

원작과 별개로 기능을 추가하고 UI를 수정한 독립 포크입니다. Artemis, Apollo, Moonlight, Moonlight V+와 관계없습니다.

## 주요 기능

- **Control Deck** — 화면 위에 버튼, 조이스틱, 터치패드를 배치하고 게임별 프로필로 관리합니다. [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)의 Crown 기반.
- **자이로 조준** — 기기의 자이로 센서를 이용한 시점 조작. Moonlight V+ 기반.
- **네트워크별 프리셋** — 내부망, 외부망, 모바일 데이터별 스트리밍 설정.
- **자동 비트레이트 조절** — 네트워크 상태에 따른 비트레이트 조절. Vibepollo 필요.
- **PC 전원 제어** — WOL 및 절전 기능. 절전은 Vibepollo 필요.
- **확장 키보드** — 기능키, 방향키, 오른쪽 수정키 등을 지원하는 화면 키보드.
- **화면 대응** — 폰, 태블릿, 폴더블에 맞춘 레이아웃.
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

**프로필 관리**에서 프로필을 생성하고 네트워크 카테고리와 해상도, FPS, 비트레이트 등을 지정합니다.

지원 카테고리:

- 내부망
- 외부망
- 모바일 데이터
- 강제 적용

프로필은 **설정 → 네트워크별 프리셋 지정**에서 네트워크별로 할당합니다.

### Control Deck

스트리밍 빠른 메뉴에서 활성화할 수 있습니다.

스트리밍 중 편집하거나 **설정 → Control Deck 프로필**에서 별도로 관리할 수 있습니다.

버튼 배치, 프리셋, 가져오기 및 내보내기를 지원합니다.

### PC 전원 제어

PC 목록에서 WOL 및 절전 기능을 사용할 수 있습니다.

절전 기능은 Vibepollo와 해당 클라이언트 권한 설정이 필요합니다.

## 제한 사항

- 실제 기기 테스트는 레노버 안드로이드 태블릿 한 대에서 진행했습니다. 그 외 폼팩터는 주로 에뮬레이터로 확인했습니다.
- 폰은 가로 모드만 지원합니다.
- 자동 비트레이트 조절 및 PC 절전 기능은 Vibepollo가 필요합니다.
- 스트리밍 중에는 프리셋을 변경할 수 없습니다.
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
