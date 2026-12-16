---
name: Dalbit
description: Android client for streaming your own PC; quiet chrome around the stream, dark by default with a light theme.
colors:
  ink-offwhite: "#ECE8E1"
  ink-offwhite-soft: "#33ECE8E1"
  ink-offwhite-focus: "#66ECE8E1"
  on-ink: "#1A1A1D"
  ground: "#1A1A1A"
  panel: "#F21A1A1A"
  surface: "#E61E1E1E"
  surface-elevated: "#F2262626"
  surface-raised: "#2E2E2E"
  surface-pressed: "#33303033"
  outline: "#2EFFFFFF"
  text-primary: "#F7F3F7"
  text-secondary: "#C9D0D8"
  text-disabled: "#66C9D0D8"
  section-label: "#DCD8D1"
  net-lan: "#34D399"
  net-remote: "#60A5FA"
  net-metered: "#FBBF24"
  net-forced: "#F472B6"
  danger: "#FF9AAA"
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
    backgroundColor: "{colors.ink-offwhite}"
    textColor: "{colors.on-ink}"
    rounded: "{rounded.pill}"
  button-ghost:
    backgroundColor: "{colors.ink-offwhite-soft}"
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

# Design System: Dalbit

## Overview

**Creative North Star: "The cockpit of a dark monitor"**

Dalbit is the cockpit beside a screen that is mostly switched off. The stream is the subject; everything Dalbit draws is the instrument panel around it: dark, low, and lit only where a light means something. A light on means a state (which network, is the PC awake, is this key locked, is this zone unsafe), never decoration.

The chrome is neutral charcoal with one warm off-white ink. Buttons, switches, selection and the pixel-D mark all use that ink; real colour is reserved for status lights. Surfaces are told apart by tone steps and hairline outlines, not shadows. Over a live stream the chrome stays thin and can always be hidden.

Rejected on purpose: violet accents and purple-to-blue gradients (read as generic AI UI), colour used as decoration, glow and drop shadows, moon and space imagery (the old Artemis identity).

**Key Characteristics:**
- Dark only; no light theme.
- One ink (warm off-white) for every interactive and brand element.
- Colour only as status lights, each with one fixed meaning.
- Flat tonal layers with 1dp translucent outlines.
- Tablet first; must hold on a phone.

## Colors

A charcoal ground, one warm off-white ink, and a small set of status lights.

### Primary
- **Warm off-white ink** (#ECE8E1): primary buttons (Add PC, the profile + button, dialog confirm), checked switches and radios, sliders, selected chips, locked keyboard keys, the Enter key, the pixel-D mark and the launcher icon. Text on it is **on-ink** (#1A1A1D).
- **Soft ink** (#ECE8E1 at 20%) and **focus ink** (at 40%): pressed and selected fills behind white text; focus rings.

### Neutral
- **Ground** (#1A1A1A): page background, launcher icon background, panel footers.
- **Panel** (#1A1A1A at 95%): Control Deck panels and the loading panel, over the stream or blurred box art.
- **Surface** (#1E1E1E at 90%), **elevated** (#262626 at 95%), **raised** (#2E2E2E), **pressed** (#303033 at 20%): the tone steps for sections, pop-ups, cards and pressed rows.
- **Outline** (white at 18%): 1dp borders on panels, cards, chips and inputs.
- **Text primary** (#F7F3F7), **secondary** (#C9D0D8), **disabled** (secondary at 40%); **section label** (#DCD8D1) for Control Deck section headings.

### Status lights
- **LAN green** (#34D399): LAN network, PC online.
- **Remote blue** (#60A5FA): remote network or VPN.
- **Data amber** (#FBBF24): mobile data / metered.
- **Forced pink** (#F472B6): a forced profile overriding the network.
- **Danger rose** (#FF9AAA): destructive actions in sheets and dialogs.
- **Edit guide blue** (#64B5F6) and **hazard red** (#FF5252): the Control Deck edit grid, guides and the unsafe zone only.

### Light theme
Settings → UI 설정 → 테마 picks dark (default), light, or the system setting. Dark stays the reference; light swaps each token in `res/values-notnight/` and keeps every role the same. In code and drawables, use the named colours (`ui_shell_*`, `ui_card_*`, `ui_ripple`, `ui_switch_track_off`, `deck_tone_*`), never a hard-coded hex, so both themes follow.

| Role | Dark | Light (iOS Settings palette) |
|---|---|---|
| Ink (primary fill, links, selection) | #ECE8E1 | #007AFF (iOS blue) |
| On-ink text | #1A1A1D | #FFFFFF |
| Ground | #1A1A1A | #F2F2F7 (grouped background) |
| Card / surface | white 8% | #FFFFFF, no outline |
| Elevated pop-up / panel | #262626 / #1A1A1A at 95% | #F2F2F7 at 97% |
| Raised / pressed / secondary button | #2E2E2E | #E9E9EB |
| Switch on / off | ink at 82% / ink at 20% | #34C759 / #E9E9EA |
| Outline / card divider | white 18% / white 9% | #3C3C43 at 18% / at 29% |
| Text primary / secondary | #F7F3F7 / #C9D0D8 | #000000 / #8A8A8E |
| Section label, settings category, current value | #DCD8D1 / ink / ink | #6D6D72 / #6D6D72 / #8A8A8E |
| LAN / remote / data / forced | #34D399 / #60A5FA / #FBBF24 / #F472B6 | #34C759 / #5856D6 (indigo, apart from the blue ink) / #FF9500 / #FF2D55 |
| Danger | #FF9AAA | #FF3B30 |
| Deck veil | white | black |
| Loading panel → cover | #1A1A1A at 95% → black | #3A3936 at 95% → white |

Stays the same in both themes: the stream and everything drawn on it (Control Deck buttons, the floating menu button, the performance overlay, the on-screen keyboard), the loading screen's off-white D and text and its dark ground, the Control Deck preview thumbnails and the offline layout editor's stream-like ground.

### Named Rules
**The One Ink Rule.** Every interactive or brand element uses the off-white ink; no second accent colour is added.

**The Status Light Rule.** A colour means one thing everywhere. Green is LAN and online, blue is remote, amber is mobile data, pink is forced. Never reuse these hues for decoration or for a different meaning, and pair each with an icon or label so colour is not the only cue.

## Typography

**Font:** the system sans (Roboto; `sans-serif` and `sans-serif-medium`). No brand face; the stream and the ink carry the identity.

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
- Borders: 1dp outline (white at 18%); selected states swap the outline to the ink.
- The pixel motif: square pixels with a small corner (about a fifth of the pixel), on a fixed grid, as in the pixel-D mark.

## Components

**Primary button.** The one action on a surface. Ink fill, on-ink text, pill on headers and 12dp elsewhere. Pressed: soft ink fill. Disabled: secondary text at 40%.

**Ghost button.** Secondary actions. Soft ink fill with a 1dp ink outline; text in primary white.

**Header chip (Profile pill).** Raised surface, 1dp outline, pill. Network icon, label, then an 8dp status-light dot for the current network type.

**Control Deck panel.** Panel tone, 16dp corners, 1dp outline; sections inside on the surface tone at 12dp corners; section labels in the section-label tone.

**PC card.** 148dp wide, raised surface. Status dot (LAN green online, grey offline, amber unknown); power button tinted green (wake) or amber (sleep).

**Keyboard keys.** 8dp keycaps on the surface tone; modifier keys a step darker; Enter and locked modifiers in ink with on-ink labels.

**Loading panel (signature).** Slides in from the left over the blurred box art. The pixel-D mark draws itself in along its stroke; its twelve pixels fill with ink as connection stages pass while the bit pixel breathes. At the last stage the pixels merge into a smooth D, the panel and the D go black together, and the black panel widens over the screen as one shape whose right edge starts sharp and softens as it moves (no separate band). When the stream is up the black fades away (450ms). The loading screen starts in the lists' grey (#1A1A1A) and darkens to its own ground as the panel slides in, so the window's fade-in never shows black.

**Leaving the stream.** Disconnect, quit or any other exit: the lists' grey sweeps in from the right over the stream (480ms, same curve and softening edge as the loading finale, mirrored), the activity closes with no window animation, then the PC or app list draws itself in on that grey: header items one after another, the divider from the left, then the cards in a stagger.

## Do's and Don'ts

### Do:
- **Do** use the off-white ink (#ECE8E1) for every primary action, selection and checked state, with on-ink (#1A1A1D) text on it.
- **Do** keep status colours to their one meaning: LAN #34D399, remote #60A5FA, mobile data #FBBF24, forced #F472B6.
- **Do** separate surfaces with tone steps and a 1dp outline (white at 18%).
- **Do** keep motion short and purposeful: 120–280ms for state changes, about 420ms for panel slides.
- **Do** check every layout on a phone-width screen as well as the tablet, in both themes.

### Don't:
- **Don't** use violet, purple-to-blue gradients, or any second accent hue.
- **Don't** put white or light text on the ink fill.
- **Don't** add drop shadows, glow or blur to chrome.
- **Don't** bring back moon or space imagery.
- **Don't** cover the stream with chrome that cannot be hidden.
