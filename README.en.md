# Dalbit

[한국어](README.md) | English

Unofficial Android streaming client based on [Artemis Android](https://github.com/ClassicOldSong/moonlight-android).

Stream PC games and desktop to Android phones and tablets.

This is an independent fork with additional features and UI modifications. It is not affiliated with Artemis, Apollo, Moonlight, or Moonlight V+.

## Features

- **Control Deck** — Custom on-screen buttons, joysticks, and touchpads with per-game profiles. Based on Crown from [Moonlight V+](https://github.com/qiin2333/moonlight-vplus).
- **Gyro Aiming** — Aim by tilting the device, as mouse or right-stick input. From Moonlight V+.
- **Network Presets** — Separate streaming profiles for home Wi-Fi, external networks, and mobile data.
- **Settings Presets** — Screen and control settings by use, such as game, remote monitor, or virtual desktop. Each app can have its own.
- **Adaptive Bitrate** — Adjusts bitrate based on network conditions. Requires Vibepollo.
- **PC Power Controls** — Wake-on-LAN and sleep commands. Sleep requires Vibepollo.
- **Full Keyboard** — Extended on-screen keyboard with function keys, navigation keys, and right-side modifiers.
- **Adaptive UI** — Layout adjustments for phones, tablets, and foldables. Dark and light themes.
- **Korean Translation** — Additional Korean translations.
- **Standalone Package** — Can be installed alongside the official Artemis app.

## Requirements

- Android 5.0+
- Compatible host: [Vibepollo](https://github.com/Nonary/Vibepollo), [Apollo](https://github.com/ClassicOldSong/Apollo), or [Sunshine](https://github.com/LizardByte/Sunshine).

Some features require Vibepollo.

## Installation

Download the APK from [Releases](https://github.com/Jipumpkin/dalbit/releases).

Most modern Android devices use `arm64-v8a`.

Install the APK manually. Pairing with the host is required on first launch.

Existing Artemis KR installations can be updated directly without losing settings or paired hosts.

## Configuration

### Network Presets

Enable **Settings → Network & data → Per-network profiles**.

Create profiles from the **Network** button at the top of the PC and app lists, assign a network category, and configure resolution, FPS, bitrate, and other streaming options.

Available categories:

- LAN
- WAN
- Mobile data
- Override

Assign profiles under **Settings → Network profiles**.

### Settings Presets

A settings preset saves screen and control settings together: floating button, touch mode, virtual display, Control Deck and more.

Create them under **Settings → Manage settings presets**.

Link a preset to an app from the app list with **⋮ → Settings preset**, for one PC or for the app of that name on every PC. Apps without a preset use the global settings (the values in Settings).

The preset is chosen when a stream starts and cannot be changed while streaming.

### Control Deck

Enable Control Deck from the streaming quick menu.

Profiles can be edited during a session or independently through **Settings → Control Deck profiles**.

Supports custom layouts, presets, import, and export.

### Gyro Aiming

Set it up before streaming under **Settings → Gyro aiming**, or change it from the quick menu while streaming.

- Gyro mode: off / mouse / right stick
- Activation: while LT (L2) or RT (R2) is held, or always
- Sensitivity, invert X and Y
- High-performance mode (experimental): reads the gyro as fast as the sensor allows instead of 200 Hz. Uses more battery.

The section is hidden on devices without a gyroscope.

### PC Power Controls

Wake-on-LAN and sleep controls are available on the PC list.

Sleep requires Vibepollo and the appropriate client permissions.

### Addresses

**PC card ⋮ → View Details** lists the PC's addresses in the order they are tried; you can edit or remove them.

A Tailscale address (100.x.x.x, *.ts.net) added with Add PC is kept as a separate VPN fallback. It doesn't replace a typed address such as DDNS and is used only when no other address answers.

## Known Limitations

- Device compatibility has only been tested on a Lenovo Android tablet. Other form factors have primarily been tested using emulators.
- Phones currently support landscape orientation only.
- Seamless bitrate adjustment and PC sleep require Vibepollo.
- Network profiles and settings presets cannot be changed during an active session.
- Switching resolutions when reconnecting to an existing application may cause virtual display issues.

## Bug Reports

Please report bugs in [GitHub Issues](https://github.com/Jipumpkin/dalbit/issues/new?template=bug_report.yml).

Include your device model, app version, and screenshots when applicable.

A bug report template is also available in the app through **PC list → ⋮ → Report a bug**.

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

Licensed under [GNU General Public License v3.0](LICENSE), same as the upstream project.

Based on:

- [Artemis Android](https://github.com/ClassicOldSong/moonlight-android)
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android)
- [Moonlight V+](https://github.com/qiin2333/moonlight-vplus)

Modifications are documented in [NOTICE](NOTICE). Files derived from Moonlight V+ include their respective attribution notices.
