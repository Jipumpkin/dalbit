<div align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="96" alt="Dalbit app icon">
  <h1>Dalbit</h1>
  <p>Unofficial Android client for streaming PC games and desktops.</p>
  <p><a href="README.md">한국어</a> · English</p>
  <p>
    <a href="https://github.com/Jipumpkin/dalbit/releases/latest"><img src="https://img.shields.io/github/v/release/Jipumpkin/dalbit?label=Release" alt="Latest release"></a>
    <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84" alt="Android 7.0 and up">
    <a href="LICENSE.txt"><img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="GPL-3.0 license"></a>
  </p>
  <img src="docs/images/quick-menu.webp" alt="Active game stream with Control Deck buttons and the Liquid Glass quick menu dock open">
  <p><sub>Captured in Korean on a Lenovo Android 16 tablet.</sub></p>
</div>

Dalbit is an independent fork of [Artemis Android](https://github.com/ClassicOldSong/moonlight-android) built and maintained by one developer. It adds Control Deck touch controls, per-network display presets, layered settings, and a Liquid Glass interface. Because it uses its own package ID, it installs alongside the official Artemis app. It is not affiliated with Artemis, Apollo, Moonlight, or Moonlight V+.

## Requirements & Installation

- **Android**: 7.0 or newer
- **Host**: [Vibepollo](https://github.com/Nonary/Vibepollo), [Apollo](https://github.com/ClassicOldSong/Apollo), or [Sunshine](https://github.com/LizardByte/Sunshine)

Automatic bitrate adjustment and remote PC sleep require Vibepollo.

Download the APK for your device from [Releases](https://github.com/Jipumpkin/dalbit/releases), install it manually, and pair with your host on first launch. Existing Artemis KR users can update in place without losing settings or paired hosts.

| APK | Target devices |
|---|---|
| `arm64-v8a` | Most modern Android devices |
| `armeabi-v7a` | Older 32-bit devices |
| `x86_64` / `x86` | Emulators and some Chromebooks |

## Key Features

### Control Deck

Custom on-screen controls ported from Crown in [Moonlight V+](https://github.com/qiin2333/moonlight-vplus). Place gamepad, keyboard, and mouse buttons, sticks, touchpads, and radial/square menus in per-game profiles.

- **Portrait mode**: stores landscape and portrait layouts separately in the same profile while keeping button size and corner radius consistent across screen sizes.
- **Unified sticks & extensions**: combines analog and digital sticks into one element, adds **follow-center dynamic joysticks** on hidden sticks, and supports **full-tilt click** (L3/R3 or custom key) on every stick.
- **Radial & square menus**: supports circular and 4-quadrant square menus with Always-on, Hold, and Toggle modes plus optional opener key bindings.
- **Preview while off**: open the panel or editor from the quick menu even when Control Deck is turned off to preview and edit your layout.

<table>
  <tr>
    <td align="center"><img src="docs/images/deck-layout.webp" alt=""></td>
    <td align="center"><img src="docs/images/deck-panel.webp" alt=""></td>
    <td align="center"><img src="docs/images/deck-editor.webp" alt=""></td>
  </tr>
</table>

<p align="center"><img src="docs/images/deck-input.webp" alt=""></p>

### In-Stream Controls

- **Swipe-up quick menu**: swipe up from the lower middle half of the screen to open the dock. Also accessible via Back or the Floating Button.
- **Cursor-following zoom**: while zoomed in, trackpad, absolute touch, and physical mouse modes automatically follow the cursor.
- **PC cursor toggle**: hide or show the host PC cursor from the quick menu's **Mouse mode** panel.
- **Gyro aiming & full keyboard**: tilt to steer the mouse or right stick, and open the full keyboard with F1–F12, arrow keys, and right-side modifiers.

### Layered Settings, Display Presets & Wallpapers

- **Global → PC → App settings**: each layer stores only changed values, with built-in settings search and importing settings from another app.
- **Display presets**: configure resolution, FPS, and bitrate per network category (LAN, WAN, Mobile data) per PC. Vibepollo hosts also support **Automatic bitrate adjustment**.
- **Wallpapers & UI scaling**: choose from 3 dynamic wallpapers (Eclipse Light, Night Aurora, Moonlight Mist), Deep Black, or your own photo with auto-darkening. UI scaling keeps buttons consistent across phones, foldables, and compact tablets.

<table>
  <tr>
    <td align="center"><img src="docs/images/settings.webp" alt=""></td>
    <td align="center"><img src="docs/images/apps.webp" alt=""></td>
  </tr>
</table>

### PC Power Controls & Status Monitor

- **Power & address management**: wake hosts via Wake-on-LAN or put Vibepollo hosts to sleep. Tailscale addresses stay in a separate **VPN fallback** slot used only when other addresses do not respond.
- **Status panel**: tap the network and battery area in the top bar to view a live latency graph, running session controls, controller battery, Wi-Fi signal, refresh rate, device temperature, and start a network test.

<table>
  <tr>
    <td align="center"><img src="docs/images/pcs.webp" alt=""></td>
    <td align="center"><img src="docs/images/status.webp" alt=""></td>
  </tr>
</table>

## Liquid Glass Interactions

<table>
  <tr>
    <td align="center"><img src="docs/images/anim-morph-split.webp" alt=""></td>
    <td align="center"><img src="docs/images/anim-joined-press.webp" alt=""></td>
    <td align="center"><img src="docs/images/anim-more-expand.webp" alt=""></td>
  </tr>
</table>

<table>
  <tr>
    <td align="center"><img src="docs/images/anim-capsule.webp" alt=""></td>
    <td align="center"><img src="docs/images/anim-mark.webp" alt=""></td>
  </tr>
</table>

## Configuration

<details>
<summary>Display Presets</summary>

Turn on **Settings → Network & data → Display presets**. You can create and edit presets from any of three places:

- **More → Display preset** at the top right of the PC list
- The display preset button at the top of the app list → **Edit display presets**
- **Shared presets** at the top of **Settings → Video** or **Network & data** (**Manage presets** when the settings scope is **PC** or **App**)

PCs without their own presets fall back to **Shared presets**. Supported network categories are **LAN**, **WAN**, and **Mobile data**.

Each category can hold multiple presets with one marked as default (★). Drag presets to reorder them. Enabling **Choose a preset when connecting** opens a picker before the stream starts and selects the default after 5 seconds.

</details>

<details>
<summary>Per-PC & Per-App Settings</summary>

Settings are layered **Global → PC → App**, and each layer stores only changed values.

- PC settings: **PC card ⋮ → Streaming settings for this PC** (or select the **PC** scope in Settings)
- App settings: **⋮ → Streaming settings for this app** from the app list

Inside an app's settings, **Import from another app** copies changed settings from another app (excluding fields managed by display presets). When display presets are enabled, preset-controlled fields take priority over app settings. All settings are applied when a stream starts and cannot be changed while streaming.

</details>

<details>
<summary>Quick Menu & In-Stream UI</summary>

While streaming, swipe up from the lower middle half of the screen to open the quick menu. This gesture is enabled by default and can be disabled under **Settings → Screen → Swipe up for the quick menu**. The Back button and the **Floating Button** open it as well. All three require **Settings → Screen → Back Menu** (on by default).

**Full keyboard** is in the quick menu, and **Android keyboard** is under **Advanced Menu**. Only one keyboard can be open at a time.

On Android 12 and newer, **Settings → Screen → In-stream menu UI** switches between **Liquid Glass** (default) and **Tint** (uses less battery), taking effect on the next stream. Transparency for menus, windows, and app buttons can be adjusted under **Settings → Screen → Glass transparency**.

</details>

<details>
<summary>Control Deck Settings</summary>

Enable it under **Settings → Control Deck → Use Control Deck**. During a stream, tap the **Control Deck** tile in the quick menu to turn it on or off, or hold the tile to open the **Control Deck panel**.

Profiles can be edited during a stream or managed under **Settings → Control Deck → Control Deck profiles**, with **Edit layout**, quick sets, import, and export.

On Android 12+, **Settings → Control Deck → Button glass** switches between **Clear glass** (default) and **Blurred glass** from the next stream. Button tint is configured with **Glass color** inside the layout editor.

</details>

<details>
<summary>Gyro Aiming</summary>

Configure it before streaming under **Settings → Controller → Gyro aiming**, or adjust it from the quick menu during a session. This section is hidden on devices without a gyroscope.

- **Gyro mode**: Off / Gyro → right stick / Gyro → mouse
- **Activation**: LT (L2) / RT (R2) / Always
- **Each press switches**: one trigger press turns aiming on and the next turns it off; when disabled, aiming stays active only while holding the trigger.
- **Sensitivity**, **Invert X**, **Invert Y**
- **High-performance mode (experimental)**: polls the gyroscope at the maximum sensor rate instead of 200 Hz, increasing battery use.

</details>

<details>
<summary>PC Power Controls & Addresses</summary>

Wake-on-LAN and **Sleep PC** are available from the PC list. Remote sleep requires Vibepollo with sleep permission enabled for the client.

Open **PC card ⋮ → View Details** to inspect, edit, or remove a host's addresses in connection-attempt order. Entering a Tailscale address (`100.64–127.x.x`, `*.ts.net`) in **Add PC** saves it to **VPN fallback (Tailscale)**. It does not overwrite a typed address such as DDNS and is tried only if no other address responds.

</details>

## Known Limitations

- Real-device testing has been performed on a single Lenovo Android tablet; other form factors have been verified primarily on emulators.
- Phones support landscape orientation only.
- Automatic bitrate adjustment and PC sleep require Vibepollo.
- Glass blur, blurred button glass, and the Liquid Glass in-stream menu require Android 12+. Glass edge bending requires Android 13+. Devices on Android 11 and below display an opaque or translucent tint instead.
- Only the dark theme is available in this version.
- Display presets and per-PC or per-app settings cannot be changed during an active session.
- Reconnecting to an already running app at a different resolution may cause virtual display issues.

## Bug Reports

Report bugs via [GitHub Issues](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml) or in the app under **PC list → More → Report a bug**. Including your device model, app version, and screenshots helps narrow down the cause.

## Build

Requirements: JDK 17, Android SDK, Android NDK `27.0.12077973`

```bash
git clone --recursive https://github.com/Jipumpkin/dalbit.git
cd dalbit
gradlew assembleNonRoot_gameKr
```

The built APKs are written to `app/build/outputs/apk/nonRoot_game/kr/`.

<details>
<summary>Custom Signing (keystore.properties)</summary>

Create `keystore.properties` in the project root:

```properties
storeFile=path/to/keystore.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

**Warning:** Do not commit signing keys or credentials to the repository.

</details>

## License

Distributed under the [GNU General Public License v3.0](LICENSE.txt).

Based on:

- [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android)
- [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)

Modifications and additional open-source attributions are documented in [NOTICE](NOTICE). Files derived from Moonlight V+ carry their own attribution headers.
