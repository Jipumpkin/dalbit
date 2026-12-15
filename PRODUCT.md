# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

People who stream their own Windows PC to an Android tablet or phone. They play PC games on it, and they also use the remote desktop for ordinary PC work (documents, browsing, coding). They use it at home on Wi-Fi, away from home over the internet or a VPN, and on mobile data. The main device is a tablet; phones must work too.

## Product Purpose

Dalbit (formerly Artemis KR) is an unofficial Android client for Moonlight-protocol hosts, built on Artemis (moonlight-android). It connects to the user's PC, picks stream settings that fit the network the device is on, and gives touch users the controls a keyboard-and-mouse PC needs. Success: the user taps a PC, lands in a stream that fits the connection, and can do what they came to do without fighting the controls.

## Positioning

- **Network-aware presets.** The app tells LAN, remote network and mobile data apart (registered home Wi-Fi, VPN, routes, metered state) and applies a per-network profile of resolution, FPS, bitrate and any other setting. A "forced" profile overrides the network choice.
- **Control Deck.** An on-stream panel for custom on-screen buttons and layouts, a full laptop-layout keyboard, and touch and vibration settings. Ported from Moonlight V+ and reworked.

## Operating Context

- Host: Vibepollo (recommended), Apollo, or Sunshine on Windows. Pairing, apps, virtual displays and power state come from the host.
- The stream fills the screen; the app's own screens (PC list, app list, settings, profiles) are used before and between sessions. Control Deck and edit mode sit on top of the live stream.
- Users switch networks often (home Wi-Fi to mobile data), so the current network type should be easy to see.

## Capabilities and Constraints

- PC list with Wake-on-LAN and sleep (Vibepollo), app list with hidden apps, profile management with categories LAN / remote / mobile data / forced, per-network preset assignment, mobile data usage warning, optional automatic bitrate adjustment, update check against GitHub releases.
- Android 5.0+; tablet first, phone supported. Layouts must hold on small phone screens.
- Anything shown over the stream stays light and can be hidden.
- Do not rebuild in the app what the host (Vibepollo) already does.
- Installs alongside official Artemis (separate package ID, kept as `com.limelight.noirkr`).
- Open decision: brand accent colour (moving away from violet).

## Brand Commitments

- Name: **Dalbit**, read "달빗" (Dal + bit), not "달빛". It is a sound choice, not a moon/space theme; the earlier moon and space identity is being dropped.
- Chosen app icon direction: a pixel "D" with one pixel breaking away (the "bit").
- Korean is a first-class language; English is kept.
- Licence: GPL-3.0. Upstream credit to Moonlight, Artemis and Moonlight V+ must stay visible.

## Evidence on Hand

- README.md (Korean) describes features and setup.
- No user counts, testimonials or benchmarks exist; do not invent them.

## Product Principles

1. Get the user into a stream that fits the connection with as few taps as possible.
2. Make the network state visible; never leave the user guessing which preset applies.
3. Stay out of the way of the stream.
4. Work as well on a phone as on a tablet.
5. Leave host work to the host.
