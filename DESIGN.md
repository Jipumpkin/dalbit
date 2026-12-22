---
name: Dalbit
description: Android client for streaming your own PC; quiet chrome around the stream in the iOS Settings palette, dark by default with a light theme.
colors:
  accent: "#0A84FF"
  accent-soft: "#330A84FF"
  accent-focus: "#660A84FF"
  on-accent: "#FFFFFF"
  deck-entry: "#1E3A8A"
  ground: "#000000"
  card: "#1C1C1E"
  panel: "#F71C1C1E"
  surface: "#2C2C2E"
  surface-raised: "#3A3A3C"
  surface-pressed: "#1FFFFFFF"
  outline: "#5C545458"
  text-primary: "#FFFFFF"
  text-secondary: "#8D8D93"
  text-disabled: "#4DEBEBF5"
  section-label: "#8D8D93"
  switch-on: "#30D158"
  switch-off: "#39393D"
  net-lan: "#30D158"
  net-remote: "#5E5CE6"
  net-metered: "#FF9F0A"
  net-forced: "#FF375F"
  danger: "#FF453A"
  edit-guide: "#64B5F6"
  edit-hazard: "#FF5252"
typography:
  title:
    fontFamily: "sans-serif-medium (Roboto Medium)"
    fontSize: "18sp"
  body:
    fontFamily: "sans-serif (Roboto)"
    fontSize: "13sp"
  label:
    fontFamily: "sans-serif-medium (Roboto Medium)"
    fontSize: "12sp"
  caption:
    fontFamily: "sans-serif (Roboto)"
    fontSize: "11sp"
rounded:
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  pill: "999dp"
spacing:
  xs: "4dp"
  sm: "6dp"
  md: "12dp"
  lg: "16dp"
  xl: "32dp"
components:
  button-primary:
    backgroundColor: "{colors.accent}"
    textColor: "{colors.on-accent}"
    rounded: "{rounded.pill}"
  button-ghost:
    backgroundColor: "{colors.accent-soft}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.md}"
  header-chip:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.pill}"
  deck-panel:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.lg}"
  section-card:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.md}"
    padding: "12dp"
  pc-card:
    backgroundColor: "{colors.surface-raised}"
    textColor: "{colors.text-primary}"
    rounded: "{rounded.md}"
    width: "148dp"
  loading-panel:
    backgroundColor: "{colors.panel}"
    textColor: "{colors.text-primary}"
    padding: "40dp 32dp 28dp"
---

> 이 문서는 아직 개편하지 않은 옛 화면 전용이다. 새 글래스 화면은 저장소 상위 폴더의 `liquid-glass-plan.md`를 따른다.

# Design System: Dalbit

## Overview

**Creative North Star: "The cockpit of a dark monitor"**

Dalbit is the cockpit beside a screen that is mostly switched off. The stream is the subject; everything Dalbit draws is the instrument panel around it: dark, low, and lit only where a light means something. A light on means a state (which network, is the PC awake, is this key locked, is this zone unsafe), never decoration.

The chrome follows the iOS Settings palette (decided 2026-12-16): grouped grey or black ground, plain cards, system blue for actions, system green for switches. The light theme is the reference and the dark theme uses the iOS dark counterpart of each colour. One element has its own colour: the Control Deck entry is navy in both themes. The pixel-D mark keeps the old warm off-white as the brand mark. Surfaces are told apart by tone steps and hairlines, not shadows. Over a live stream the chrome stays thin and can always be hidden.

Rejected on purpose: violet accents and purple-to-blue gradients (read as generic AI UI), colour used as decoration, glow and drop shadows, moon and space imagery (the old Artemis identity).

**Key Characteristics:**
- Dark (default) and light themes, both on the iOS system palette.
- System blue for every action and selection; system green for switches; navy only for the Control Deck entry.
- Colour only as status lights, each with one fixed meaning.
- Flat tonal layers with 1dp translucent outlines.
- Tablet first; must hold on a phone.

## Colors

The iOS Settings palette. Light is the reference; dark uses the iOS dark counterpart of the same role. Dark values live in `res/values/`, light ones in `res/values-notnight/`. In code and drawables use the named colours (`ui_shell_*`, `ui_card_*`, `ui_switch_*`, `ui_ripple`, `deck_tone_*`, `deck_entry_fill`), never a hard-coded hex. The theme is picked in Settings → UI 설정 → 테마 (dark, light, system).

| Role | Light | Dark |
|---|---|---|
| Accent (primary buttons, links, selection) | #007AFF | #0A84FF |
| On-accent text | #FFFFFF | #FFFFFF |
| Ground (pages) | #F2F2F7 | #000000 |
| Card on a page | #FFFFFF, no outline | #1C1C1E, no outline |
| Pop-up / panel | #F2F2F7 at 97% | #1C1C1E at 97% |
| Section inside a pop-up | #FFFFFF | #2C2C2E |
| Raised / secondary button | #E9E9EB | #3A3A3C |
| Segment track / selected segment | #E3E3E8 / #FFFFFF | #2C2C2E / #636366 |
| Switch on / off | #34C759 / #E9E9EA | #30D158 / #39393D |
| Outline / card divider | #3C3C43 at 18% / at 29% | #545458 at 36% / at 40% |
| Text primary / secondary | #000000 / #8A8A8E | #FFFFFF / #8D8D93 |
| Section label, settings category, current value | #6D6D72 / #6D6D72 / #8A8A8E | #8D8D93 |
| LAN / remote / data / forced | #34C759 / #5856D6 / #FF9500 / #FF2D55 | #30D158 / #5E5CE6 / #FF9F0A / #FF375F |
| Danger | #FF3B30 | #FF453A |
| Control Deck entry (quick menu) | navy #1E3A8A, white text | the same |
| Deck veil | black | white |
| Loading panel → cover | #3A3936 at 95% → white | #1C1C1E at 95% → black |

Stays the same in both themes: the stream and everything drawn on it (Control Deck buttons, the floating menu button, the performance overlay, the on-screen keyboard), the loading screen's off-white D and text and its dark ground, the Control Deck preview thumbnails and the offline layout editor's stream-like ground. Edit guide blue (#64B5F6) and hazard red (#FF5252) are for the Control Deck edit grid, guides and unsafe zone only.

### Named Rules
**The System Colour Rule.** Use the iOS system colour for each role, in its light or dark variant. No custom accent hues, with one exception: the navy Control Deck entry, which looks the same in both themes so it is always recognisable.

**The Status Light Rule.** A colour means one thing everywhere. Green is LAN and online (and the switch on state), indigo is remote, orange is mobile data, pink is forced. Never reuse these hues for decoration or for a different meaning, and pair each with an icon or label so colour is not the only cue.

## Typography

**Font:** the system sans (Roboto; `sans-serif` and `sans-serif-medium`). No brand face; the stream and the pixel-D mark carry the identity.

### Hierarchy
- **Title** (medium, 18sp): screen and panel titles, the app name on the loading panel.
- **Body** (regular, 13sp): descriptions, stage text, values.
- **Label** (medium, 12–14sp): buttons, chips, row titles.
- **Caption** (regular, 11sp): hints, versions, secondary values; 10sp only for keycaps and dense badges.

Sizes are in sp so they follow the system font size. Long Control Deck descriptions over 28 characters collapse behind an ⓘ pop-up instead of shrinking type.

## Layout

- Spacing rhythm: 4, 6, 12, 16 and 32dp; 12dp is the default inner padding.
- Headers are 64dp tall with 44–48dp touch targets.
- PC cards are 148dp wide in a grid; app cards stagger in (240ms).
- Control Deck panels size to their content; they sit beside or over the stream, never under system bars.
- The loading panel takes about a third of the width (300–440dp), the whole width on a narrow screen.

### Phones

Phones (smallest width under 600dp) run landscape only, outside the stream as well, and get a tighter UI. Tablets keep the sizes above.

- Home and app list: sizes live in `res/values/dalbit_dimens.xml` (phone) and `res/values-sw600dp/dalbit_dimens.xml` (tablet). On phones: header 52dp, chips 34dp at 12sp, icon buttons 40dp, PC cards 120dp, app cards 128×166dp.
- Loading panel on phones: 240–320dp wide, mark 40–56dp, title 15sp.
- Control Deck panels (inflated and code-built views), edit toolbars, the full keyboard, DeckDialog and the settings and profile screens use `DeckScale` on phones: spacing and sizes at 72% (`PHONE_SCALE`), type at 85% (`PHONE_TEXT_SCALE`), so panels get tighter while text stays readable. On-screen controls themselves are never scaled.
- Short screens are short: on phones and on any screen under 800dp tall (8-inch tablets, an unfolded foldable), DeckDialog menus go wide (up to 620dp) with rows two to a line and the leave/quit buttons side by side on one line, so the Quick Menu fits without scrolling.
- The edit toolbar stays beside the deck panel, never under it: centred when there is room, otherwise at the start of the free side, scrolling sideways if it is still too long.
- Screen sides keep clear of a camera cutout (non-stream screens pad by the cutout's safe inset).
- Foldables: folding or unfolding mid-stream rebuilds the Control Deck (and the full keyboard) at the new size; the stream keeps running.

### Debug PC

For UI work without a host: `adb shell am start -n com.limelight.noirkr/com.limelight.PcView --ez dalbit_debug_pc true` adds a "Debug PC" card (false removes it). It opens a pretend stream: the loading stages, a test picture and the Control Deck, with nothing sent.

## Elevation & Depth

Flat. Depth comes from tone steps (ground → surface → elevated → raised) and the 1dp outline. No drop shadows, no glow, no blur on chrome. The one blur is the game's box art behind the loading screen.

**The Lights-Off Rule.** If an element needs a shadow to stand out, it needs a tone step or an outline instead.

## Shapes

- Corners: 8dp for small controls and keycaps, 12dp for cards, sections and info blocks, 16dp for panels and floating bars, pill for header chips and primary header buttons.
- Borders: hairline outline (see Colors); selected states swap the outline to the accent.
- The pixel motif: square pixels with a small corner (about a fifth of the pixel), on a fixed grid, as in the pixel-D mark.

## Components

**Primary button.** The one action on a surface. Accent fill, white text, pill on headers and 12dp elsewhere. Pressed: soft accent fill. Disabled: secondary text at 40%.

**Secondary button.** Cancel, Close, Back in pop-up footers: text only, no fill, in both themes (a filled grey read too close to the light-theme panel). Primary text, 13sp bold; a press shows a 12dp ripple, focus a 1dp accent outline. Filled buttons (Save, Add, Delete) stay as they are.

**Home grids.** The PC list and the app list share one spacing: grid edge in line with the header content (24dp tablet / 16dp phone), 16dp / 12dp below the header, 14dp / 10dp between cards both ways, left aligned. Cards are flat (no shadow, 16dp corners).

**Choice in use.** In any pick-one list (Control Deck profiles, mouse mode, gyro mode and activation, app settings preset) the row in use gets the soft accent fill with a 1dp accent outline and an 18dp round accent check with a white ✓ at its end; an ⓘ, if any, comes after the check. Build every new picker this way (DeckDialog `Item.selected`, `MenuOption.selected(...)`), never with a "✓ " label prefix. A pick returns to the menu that opened the picker, which shows the new value; it never closes the menus and drops back to the stream. The picker's footer has ‹ back to that menu.

**Current value.** A row that opens a picker or a value dialog shows its name as the label and the value in use in grey at the row's end (`withValue(...)`, iOS Settings style): "마우스 … 관성 트랙패드", not "마우스: 관성 트랙패드". An on/off setting is a switch at the row's end (`withSwitch(...)`); a tap flips it and the menu stays open.

**Menu back.** A sub-menu's ‹ back names and opens the menu it was opened from (the gyro menu goes back to the advanced menu, not the quick menu).

**Quick menu end buttons.** Disconnect (orange), Quit session (red) and Sleep (indigo) share one white card at the top, like the other rows, split by thin dividers; only icon and label take the colour, no tinted fill or outline. Indigo here is an action colour, not the remote status light. On phones (wide menu) icon and label sit side by side; in the narrower tablet menu the icon sits above a 13sp label, so every label stays on one line. Quit & sleep reads just "절전" (Sleep).

**Control Deck entry.** The split button in the quick menu: navy #1E3A8A in both themes, white icon and title, the switch on the right shows on and off (white track when on, white at 25% when off).

**Header chip (Profile pill).** Raised surface, 1dp outline, pill. Network icon, label, then an 8dp status-light dot for the current network type.

**Segmented switch.** Two or more choices in a track (profile kinds, Control Deck panel tabs): the selected one is a raised pill in the selected-segment tone, the others plain text on the track.

**Control Deck panel.** Panel tone, 16dp corners, 1dp outline; sections inside on the surface tone at 12dp corners; section labels in the section-label tone.

**PC card.** 148dp wide, raised surface. Status dot (LAN green online, grey offline, amber unknown); power button tinted green (wake) or amber (sleep).

**Keyboard keys.** 8dp keycaps on the surface tone; modifier keys a step darker; Enter and locked modifiers in the accent with white labels.

**Loading panel (signature).** Slides in from the left over the blurred box art. The pixel-D mark draws itself in along its stroke; its twelve pixels fill with ink as connection stages pass while the bit pixel breathes. At the last stage the pixels merge into a smooth D, the panel and the D go black together, and the black panel widens over the screen as one shape whose right edge starts sharp and softens as it moves (no separate band). When the stream is up the black fades away (450ms). The loading screen starts in the lists' ground colour and darkens to its own ground as the panel slides in, so the window's fade-in never shows black.

**Leaving the stream.** Disconnect, quit or any other exit: the lists' grey sweeps in from the right over the stream (480ms, same curve and softening edge as the loading finale, mirrored), the activity closes with no window animation, then the PC or app list draws itself in on that grey: header items one after another, the divider from the left, then the cards in a stagger.

## Do's and Don'ts

### Do:
- **Do** use the system accent for every primary action and selection, and system green for switches.
- **Do** keep status colours to their one meaning: LAN green, remote indigo, mobile data orange, forced pink.
- **Do** separate surfaces with tone steps; cards need no outline.
- **Do** keep motion short and purposeful: 120–280ms for state changes, about 420ms for panel slides.
- **Do** check every layout on a phone-width screen as well as the tablet, in both themes.

### Don't:
- **Don't** use violet, purple-to-blue gradients, or any custom accent hue besides the Control Deck navy.
- **Don't** add drop shadows, glow or blur to chrome.
- **Don't** bring back moon or space imagery.
- **Don't** cover the stream with chrome that cannot be hidden.
