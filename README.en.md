# Dalbit

[한국어](README.md) | English

Unofficial Android streaming client based on [Artemis Android](https://github.com/ClassicOldSong/moonlight-android).

Stream PC games and desktops to Android devices.

This is an independent fork with additional features and UI modifications. It is not affiliated with Artemis, Apollo, Moonlight, or Moonlight V+.

## Features

- **Control Deck** — Custom on-screen buttons, joysticks, and touchpads with per-game profiles. Based on Crown from [Moonlight V+](https://github.com/qiin2333/moonlight-vplus).
- **Gyro Aiming** — Aim by tilting the device, as mouse or right-stick input. From Moonlight V+.
- **Display Presets** — Separate streaming profiles for LAN, WAN, and mobile data. Managed per PC.
- **Per-PC & Per-App Settings** — Override streaming and control settings in layers: Global → PC → App.
- **Automatic Bitrate Adjustment** — Adjusts bitrate based on network conditions. Requires Vibepollo.
- **PC Power Controls** — Wake-on-LAN and sleep commands. Sleep requires Vibepollo.
- **Full Keyboard** — Extended on-screen keyboard with function keys, navigation keys, and right-side modifiers.
- **Adaptive UI** — Layout adjustments for phones, tablets, and foldables. Dark theme (currently dark only).
- **Korean Translation** — Additional Korean translations.
- **Standalone Package** — Can be installed alongside the official Artemis app.

## Requirements

- Android 7.0+
- Compatible host: [Vibepollo](https://github.com/Nonary/Vibepollo), [Apollo](https://github.com/ClassicOldSong/Apollo), or [Sunshine](https://github.com/LizardByte/Sunshine).

Some features require Vibepollo.

## Installation

Download the APK from [Releases](https://github.com/Jipumpkin/dalbit/releases).

Most modern Android devices use `arm64-v8a`.

Install the APK manually. Pairing with the host is required on first launch.

Existing Artemis KR installations can be updated directly without losing settings or paired hosts.

## Configuration

### Display Presets

Enable **Settings → Network & data → Display presets**.

Create presets in any of these places:

- **More → Display preset** at the top right of the PC list
- The display preset button at the top of the app list → **Edit display presets**
- **Shared presets** at the top of **Settings → Video** or **Network & data** (**Manage presets** when the settings scope is a PC or an app)

PCs without their own presets use **Shared presets**.

Available categories:

- LAN
- WAN
- Mobile data

Each network can hold multiple presets with one default (★). Presets can be reordered by dragging. With **Choose a preset when connecting** enabled, a picker opens before connecting (and picks the default after 5 seconds).

Default assignments can also be viewed under **Settings → Network & data → Display presets**.

### Per-PC & Per-App Settings

Settings are layered **Global → PC → App**, and each layer stores only the values you changed.

- PC settings: **PC card ⋮ → Streaming settings for this PC** (or choose the **PC** scope in Settings)
- App settings: **⋮ → Streaming settings for this app** from the app list

Use **Import from another app** inside an app's settings to copy changed settings from another app (excluding settings controlled by the display preset). When Display presets are on, preset-controlled settings take priority over app settings.

Settings are applied when a stream starts and cannot be changed while streaming.

### Quick Menu

While streaming, swipe up from the lower middle half of the screen. This is on by default and can be turned off under **Settings → Screen → Swipe up for the quick menu**. The Back button and the floating button open it too. All three need **Settings → Screen → Back Menu**, which is on by default.

**Full keyboard** is in the quick menu, and **Android keyboard** is in the advanced menu. Only one keyboard is shown at a time.

On Android 12+, **Settings → Screen → In-stream menu UI** switches the quick menu, advanced menu, and notices between **Liquid Glass** (default) and **Tint** (uses less battery). Changes apply from the next stream.

### Control Deck

Enable Control Deck under **Settings → Control Deck → Use Control Deck**.

While streaming, tap the **Control Deck** tile in the quick menu to toggle it on or off, or hold the tile to open the **Control Deck panel**.

Profiles can be edited during a session or managed under **Settings → Control Deck → Control Deck profiles**. Supports custom layouts, quick sets, import, and export.

On Android 12+, choose between **Clear glass** (default) and **Blurred glass** under **Settings → Control Deck → Button glass** (applies from the next stream). Button tint is set with **Glass color** in the layout editor.

### Gyro Aiming

Set it up before streaming under **Settings → Controller → Gyro aiming**, or change it from the quick menu while streaming.

- Gyro mode: Off / Gyro → right stick / Gyro → mouse
- Activation: LT (L2) / RT (R2) / Always
- Each press switches: one press of the trigger turns aiming on and the next turns it off. When off, you aim only while holding the trigger.
- Sensitivity, Invert X and Y
- High-performance mode (experimental): reads the gyro as fast as the sensor allows instead of 200 Hz. Uses more battery.

The section is hidden on devices without a gyroscope.

### PC Power Controls

Wake-on-LAN and sleep controls are available on the PC list.

Sleep requires Vibepollo and the appropriate client permissions.

### Addresses

**PC card ⋮ → View Details** lists the PC's addresses in the order they are tried; you can edit or remove them.

A Tailscale address (100.64–127.x.x, *.ts.net) added with Add PC is kept as a separate VPN fallback. It doesn't replace a typed address such as DDNS and is used only when no other address answers.

## Known Limitations

- Device compatibility has only been tested on a Lenovo Android tablet. Other form factors have primarily been tested using emulators.
- Phones currently support landscape orientation only.
- Automatic bitrate adjustment and PC sleep require Vibepollo.
- Glass blur, blurred button glass, and the Liquid Glass in-stream menu require Android 12+. Glass edge bending requires Android 13+. Android 11 and below show an opaque or translucent tint instead.
- Only the dark theme can be selected in this version.
- Display presets and per-PC/app settings cannot be changed during an active session.
- Switching resolutions when reconnecting to an existing application may cause virtual display issues.

## Bug Reports

Please report bugs in [GitHub Issues](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml).

Include your device model, app version, and screenshots when applicable.

A bug report template is also available in the app through **PC list → More → Report a bug**.

## Build

Requirements:

- JDK 17
- Android SDK
- Android NDK 27.0.12077973

```
git clone --recursive https://github.com/Jipumpkin/dalbit.git
cd dalbit
gradlew assembleNonRoot_gameKr
```

APK output:

```
app/build/outputs/apk/nonRoot_game/kr/
```

For custom signing, create `keystore.properties` in the project root:

```
storeFile=path/to/keystore.jks
storePassword=your_store_password
keyAlias=your_key_alias
keyPassword=your_key_password
```

> [!WARNING]
> Do not commit signing keys or credentials.

## License

Licensed under [GNU General Public License v3.0](LICENSE.txt), same as the upstream project.

Based on:

- [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android)
- [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)

Modifications are documented in [NOTICE](NOTICE). Files derived from Moonlight V+ include their respective attribution notices.
