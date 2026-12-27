---
version: alpha
name: Torrential
description: "A warm, low-glare dark design system for finding films and shows and watching them while they download."
colors:
  paper: "#14120f"
  raised: "#1d1a16"
  ink: "#f0e9dc"
  soft: "#bdb5a6"
  pencil: "#837c70"
  rule: "#3b3730"
  action: "#a6c79a"
  error: "#e2806e"
  overlay: "#171717"
  black: "#000000"
  white: "#ffffff"
typography:
  hero-display:
    fontFamily: InterVariable
    fontSize: 48px
    fontWeight: 600
    lineHeight: 1
    letterSpacing: -0.025em
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  hero-display-compact:
    fontFamily: InterVariable
    fontSize: 36px
    fontWeight: 600
    lineHeight: 1.11
    letterSpacing: -0.025em
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  player-heading:
    fontFamily: InterVariable
    fontSize: 36px
    fontWeight: 600
    lineHeight: 1.11
    letterSpacing: -0.025em
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  player-heading-compact:
    fontFamily: InterVariable
    fontSize: 30px
    fontWeight: 600
    lineHeight: 1.2
    letterSpacing: -0.025em
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  page-heading:
    fontFamily: InterVariable
    fontSize: 18px
    fontWeight: 500
    lineHeight: 1.56
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  section-heading:
    fontFamily: InterVariable
    fontSize: 14px
    fontWeight: 500
    lineHeight: 1.43
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  body:
    fontFamily: InterVariable
    fontSize: 16px
    fontWeight: 400
    lineHeight: 1.5
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  body-ui:
    fontFamily: InterVariable
    fontSize: 14px
    fontWeight: 400
    lineHeight: 1.43
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  row-title:
    fontFamily: InterVariable
    fontSize: 14px
    fontWeight: 500
    lineHeight: 1.43
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  button-label:
    fontFamily: InterVariable
    fontSize: 14px
    fontWeight: 500
    lineHeight: 1.43
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  label:
    fontFamily: InterVariable
    fontSize: 12px
    fontWeight: 500
    lineHeight: 1.33
    fontFeature: "\"cv02\", \"cv03\", \"cv04\", \"cv11\""
  code:
    fontFamily: ui-monospace
    fontSize: 14px
    fontWeight: 400
    lineHeight: 1.43
  pairing-code:
    fontFamily: ui-monospace
    fontSize: 36px
    fontWeight: 500
    lineHeight: 1.11
    letterSpacing: 0.1em
rounded:
  sm: 4px
  md: 6px
  lg: 8px
  xl: 12px
  2xl: 16px
  full: 9999px
spacing:
  base: 4px
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 20px
  2xl: 24px
  section: 32px
  page-block: 48px
  hero-gap: 64px
  page-gutter: 24px
  content-max: 896px
  touch-target: 44px
  search-height: 48px
  player-edge: 12px
components:
  button-primary:
    backgroundColor: "{colors.ink}"
    textColor: "{colors.paper}"
    typography: "{typography.button-label}"
    rounded: "{rounded.lg}"
    height: 32px
  button-primary-hover:
    backgroundColor: "{colors.white}"
    textColor: "{colors.paper}"
    rounded: "{rounded.lg}"
  button-secondary:
    textColor: "{colors.ink}"
    typography: "{typography.button-label}"
    rounded: "{rounded.lg}"
    height: 32px
  button-quiet:
    textColor: "{colors.soft}"
    typography: "{typography.button-label}"
    rounded: "{rounded.lg}"
    height: 32px
  button-quiet-hover:
    textColor: "{colors.ink}"
    rounded: "{rounded.lg}"
  button-large:
    typography: "{typography.body}"
    rounded: "{rounded.lg}"
    height: 44px
  chip-plain:
    textColor: "{colors.soft}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: 20px
  chip-good:
    textColor: "{colors.action}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: 20px
  chip-bad:
    textColor: "{colors.error}"
    typography: "{typography.label}"
    rounded: "{rounded.md}"
    height: 20px
  search-input:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.ink}"
    typography: "{typography.body}"
    rounded: "{rounded.xl}"
    height: 48px
  result-row:
    textColor: "{colors.ink}"
    typography: "{typography.row-title}"
    rounded: "{rounded.lg}"
    padding: 10px
  control-button:
    textColor: "{colors.ink}"
    rounded: "{rounded.full}"
    size: 40px
  popover-menu:
    backgroundColor: "{colors.overlay}"
    textColor: "{colors.ink}"
    typography: "{typography.body-ui}"
    rounded: "{rounded.2xl}"
    width: 320px
  side-panel:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.ink}"
    typography: "{typography.body-ui}"
    width: 352px
  device-card:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.ink}"
    typography: "{typography.body-ui}"
    rounded: "{rounded.2xl}"
    padding: 20px
  dialog:
    backgroundColor: "{colors.overlay}"
    textColor: "{colors.ink}"
    typography: "{typography.body-ui}"
    rounded: "{rounded.2xl}"
  meter:
    rounded: "{rounded.full}"
    height: 4px
  search-field-icon:
    textColor: "{colors.pencil}"
    size: 16px
  pairing-code:
    textColor: "{colors.ink}"
    typography: "{typography.pairing-code}"
---

# Torrential Design System

## Overview

Torrential is a quiet, cinema-first utility. It finds films and shows, starts playing them while they download, and stays out of the way once playback begins. The interface is a warm, near-black room with cream text and a single muted sage accent — closer to a printed film programme than to a dashboard.

The product runs in four contexts with one visual language: a desktop browser, a paired phone, a TV browser driven by a remote, and an overlay player that fills the screen. Each context changes density, input targets, and type scale, never the palette or the component shapes.

The design principles are:

- **Warm, not cold.** Every neutral has a brown-orange undertone. Pure grey is never used for surfaces or body text. The palette is shared with the terminal UI (`crates/tui/src/theme.rs`) so both read as one product.
- **One accent, earned.** Sage (`action`) marks progress, focus, success, and the primary link to "keep watching". It is never decorative.
- **Flat by default, glass only over video.** Lists and pages sit directly on `paper` with tonal steps and hairline inset rings. Blurred, translucent surfaces are reserved for controls floating over a playing picture.
- **Content is the hero.** Posters, backdrops, and title art carry the visual weight; chrome is small, low-contrast, and pushed to edges. Playback is one primary button, with everything else secondary or quiet.
- **Input-aware.** Pointer-fine desktops get compact rows; touch screens get 44px hit areas; TVs scale `rem` with viewport and use thick, bright focus rings visible across a room.

The canonical source of truth is the Tailwind `@theme` block in `web/src/index.css` (and its Blood port in `pkg/web/app.css`). This document maps those tokens and the component patterns built on them.

## Colors

The palette is eight semantic warm tokens. Defaults are chosen for dark rooms, not maximum contrast.

- **Paper (`#14120f`):** The page background. Warm near-black with an oil-slick brown undertone. Also used as the text color on filled `ink` buttons and as the base of title-page scrims.
- **Raised (`#1d1a16`):** The first tonal step above paper. Used for the search input, the "Add a device" card, side panels, and fallback poster tiles.
- **Ink (`#f0e9dc`):** Primary text, headings, selected controls, the fill of primary buttons, and the played portion of the seek bar. Cream, never white.
- **Soft (`#bdb5a6`):** Default body copy, secondary text, quiet button labels, and chip text. This is the base `color` of the page.
- **Pencil (`#837c70`):** Metadata, section headings, placeholders, icons, and inactive hints. Used for secondary information, not for long passages.
- **Rule (`#3b3730`):** Hard borders and dividers (cast bar border, step dots, cast top border). Most borders in the app are instead translucent white inset rings.
- **Action (`#a6c79a`):** Muted sage green. Progress meters, focus rings, selection highlight (`action` at 35%), active download counts, success chips, completed steps, and links. One of very few saturated colors in the product.
- **Error (`#e2806e`):** Muted terracotta. Error messages, dead torrents (zero seeders), bad chips, and failure readouts. Never a bright alarm red.

Supporting values come from translucent `white` overlays and `black` scrims rather than new hues:

- **Translucent white:** hover and selected row fills (`white/5`, `white/8`, `white/10`, `white/15`), inset rings (`white/8`, `white/10`, `white/15`, `white/20`, `white/25`, `white/30`), meter tracks (`white/10`), seek-bar tracks (`white/15`, `white/25`), and buffered video (`white/50`).
- **Black scrims:** player top gradients (`black/80` → transparent), buffered overlay background (`black/35`), modal play surfaces (`black/55`, `black/70`), and the "ended" overlay (`black/70`). These darken video without introducing a cool grey.
- **Overlay neutral (`#171717`):** Tailwind's `neutral-900`, used only as the base of blurred popovers, dialogs, and the player settings menu (`neutral-900/85`–`90` with `backdrop-blur-xl`).
- **White (`#ffffff`):** Primary button hover fill, QR code card background, and white text/icons over dark video. Not a page surface.
- **Black (`#000000`):** Gradients, subtitle outlines, and the QR code modules.

Semantic mapping for new work: treat `paper/raised` as surfaces, `ink/soft/pencil` as a three-level text hierarchy, `action` as the only positive/interactive accent, and `error` as the only destructive/failure accent. Do not add blue, purple, or saturated green accents.

## Typography

The typeface is **InterVariable** (variable weight 100–900), loaded from `inter-ui`, with fallback `ui-sans-serif, system-ui, sans-serif`. OpenType character variants `"cv02", "cv03", "cv04", "cv11"` are enabled globally for a friendlier, more legible UI tone. `font-sans` is applied on `<body>` with `antialiased`.

Type is small and restrained, with contrast coming from weight and color rather than size. Counts, timers, sizes, and metadata should use `tabular-nums`. Long copy uses `text-pretty`; large hero titles use `text-balance`.

- **Hero display (`text-4xl` 36px, `sm:text-5xl` 48px, semibold 600, tracking `-0.025em`):** Film and series names on title pages. Sits at the bottom of a `min-h-24`/`min-h-32` block, optionally replaced by the title's logo image.
- **Player heading (`text-3xl` 30px, `sm:text-4xl` 36px, semibold 600, tracking-tight):** Release title on the pre-play "Starting" screen. The first player frame uses `text-base font-medium` for the title and `text-sm text-ink/60` for the episode/detail line.
- **Page heading (`text-lg` 18px, medium 500, ink):** Top-level page titles such as "Devices" and error headings. Section headings are `text-sm font-medium` in `pencil` (e.g. "Continue watching", "Downloads", "Paired").
- **Body (`text-base` 16px; `sm:text-sm` 14px):** Descriptive copy, synopses, status lines, and empty states. Mobile-first uses 16px, tightening to 14px from `sm` up. Paragraphs are capped at `max-w-[60ch]`.
- **UI rows (`text-base` mobile, `sm:text-sm` desktop, medium 500, ink):** Result names, download names, and device names. Tags within a name are `font-normal text-pencil` on the same line. Metadata lines are `text-sm text-pencil`.
- **Labels and chips (`text-xs` 12px, medium 500):** Chips, menu section headers, QR expiry notes, and shortcut column labels.
- **Buttons (`text-sm` 14px medium 500; large buttons `text-base` mobile, `sm:text-sm`):** All buttons use `font-medium`; no bold (700) weight exists in the system.
- **Code and pairing codes:** Inline commands (e.g. `torrential web`) use the system monospace stack at `text-sm`. Device pairing codes use `font-mono text-4xl font-medium tracking-widest tabular-nums`, formatted in two groups of three (`482 913`).

Mono is reserved for commands, codes, and technical identifiers. Everything else is InterVariable. Avoid uppercase tracking, italic body copy, and introducing additional weights.

## Layout

Layout is a single centered column with generous vertical air and edge-to-edge rows inside it.

- **Page column:** `mx-auto flex min-h-dvh max-w-4xl flex-col px-page pb-16` (`max-w-4xl` = 56rem / 896px). Title pages add `pb-24` and a `relative isolate` wrapper for the backdrop. The top-level header sits inside the column; content starts below it.
- **Page gutters:** `px-page` is `16px` (`--spacing(4)`) plus safe-area insets on small screens, rising to `24px` (`--spacing(6)`) at `sm` and up, each combined with `max()` against `env(safe-area-inset-*)`. Some older page shells still spell out `px-4 sm:px-6`; both resolve to the same 16/24px rhythm. The viewport uses `viewport-fit=cover`.
- **Vertical rhythm:** The header is `py-4` (`py-2` on coarse pointers). Main content begins with `pt-[min(8vh,--spacing(16))]` (up to 64px). Title-page details begin at `pt-[min(24vh,--spacing(52))]` (up to 208px) so the artwork breathes. Major sections are separated by `gap-12` (48px) on title pages and `gap-8` (32px) between groups on home/list pages.
- **Base spacing scale:** Tailwind's `--spacing: 0.25rem` (4px) unit. Common steps: 1 = 4px, 1.5 = 6px, 2 = 8px, 2.5 = 10px, 3 = 12px, 4 = 16px, 5 = 20px, 6 = 24px, 8 = 32px, 12 = 48px, 16 = 64px. Component padding is usually 8–12px; page blocks are 32–48px; hero offsets are 64–208px.
- **Measure:** Prose is capped at `max-w-[60ch]` (and player step detail at `52ch`, ended/up-next copy at `52ch`); synopsis blocks use `max-w-xl`. Rows and controls may fill the 56rem column.
- **Header/navigation:** Flex-wrap bar with the wordmark (`text-base font-semibold tracking-tight text-ink`) left, an engine-status/update line in the flexible middle, and nav links right (`Search`, `Downloads`, `Devices`) as `rounded-lg px-2.5 py-1.5 text-sm font-medium text-soft hover:bg-white/5 hover:text-ink`. Active links use `aria-[current=page]:text-ink`. On narrow screens the status line wraps onto its own row under navigation; the active download count is `text-action tabular-nums`.
- **Lists and rows:** Lists use `-mx-3` so row hover fills bleed slightly past the text column. Rows are `rounded-lg px-3 py-2.5` with `gap-1.5` internally and `gap-x-6` between primary content and right-aligned stats. Results use a one-column mobile layout that becomes `grid-cols-[minmax(0,1fr)_auto]` at `sm`; stats align right with fixed widths (`sm:w-20`, `sm:w-16`, `sm:w-9`) and `tabular-nums`.
- **Title grid:** Posters in a CSS grid: `grid-cols-2`, 3 columns at `min-[30rem]`, 4 at `sm`, 5 at `md`; `gap-x-4 gap-y-6`. Posters are `aspect-2/3`, `rounded-lg`, `object-cover`, with a 1px inset outline (`outline-white/10`, brightening to `outline-white/30` on hover). The name sits below in `text-base sm:text-sm font-medium`, with facts in `text-sm text-pencil tabular-nums`. Keyboard arrows move by row; TV focus scales the card 1.05 with a `0.1875rem` ink outline.
- **Search bar:** Sticky at `top-0 z-10`, full column width, `bg-paper`, `pt-3 pb-2`. The input is 48px tall (`h-12`), `rounded-xl`, `bg-raised`, `pl-11 pr-12`, with a 16px icon/spinner at left and a clear button or `/` hint at right. Status sits under it in a `min-h-7` line, `text-sm text-pencil tabular-nums`, with the `/` shortcut hidden on mobile and TV.
- **Player edges:** The player uses CSS variables `--edge-left`, `--edge-right` = `max(12px, 2vw, safe-area-inset-*)` and `--edge-top`, `--edge-bottom` = `max(12px, 1.5vh, safe-area-inset-*)`. Controls, top bar, and menus anchor to these edges rather than fixed padding.
- **TV mode:** `data-tv` on `<html>` scales the root font size to `max(16px, 1.25vw)` (24px at 1920px wide). All `rem`-based sizes grow with the screen. TV focus uses a `0.1875rem` solid `ink` outline with `0.1875rem` offset, replacing the 2px `action` focus ring; grid cards scale on focus; menu rows use `tv:focus:bg-white/25`–`/30`.
- **Touch and pointer:** `pointer-coarse` increases controls to at least 44px (`size-11`, `min-h-11`, `py-3` nav items, seek bar `h-11`). Small inline controls on desktop use the `hit-area` utility — an invisible centered `::after` of at least `2.75rem` (44px) square — which is disabled on `pointer-fine`. Buttons also add `disabled:opacity-50`.
- **Player controls layout:** Top bar spans the top with a back button, truncated title/detail and optional download readout. Bottom controls hold transport, time, volume/menu/fullscreen and the seek bar; overlays and menus are anchored to the player edges. Source/file side panels are full-height right drawers (`w-88`, max `100vw`).

## Elevation & Depth

Torrential is predominantly flat. Hierarchy comes from tonal stepping, translucency, and thin inset rings — not from drop shadows.

- **Tonal layers:** `paper` is the page. `raised` is the next step for inputs, device cards, panels, and placeholder posters. Interaction increases lightness in place: rows use `hover:bg-white/5`, selected rows `bg-white/8`, buttons/icon controls `hover:bg-white/10` or `/15`, pressed menu buttons `aria-pressed:bg-white/15`, TV-focused items `bg-white/25`–`/30`.
- **Hairlines:** Borders are avoided where possible. Components use `inset-ring` (1px inner stroke via Tailwind) in translucent white: `white/10` for inputs, cards, chips, menus, and posters; `white/15` for secondary buttons; tinted `action/30` and `error/30` for good/bad chips. Hard `border-rule` divides the cast bar; `divide-white/8` separates device rows; menu sections use `border-t border-white/8`.
- **Glass overlays (only over video):** Popovers, the player settings menu, shortcuts help dialog, and buffered-playback status use translucent dark surfaces with backdrop blur: `bg-neutral-900/85`–`/90` + `backdrop-blur-xl` (`24px`) for menus/dialogs; `bg-black/55`–`/70` + `backdrop-blur-md` (`12px`) for player HUD cards, readouts, and source/file drawers (`bg-raised/95 backdrop-blur-md`). The big central play overlay is `size-20 rounded-full bg-black/55 backdrop-blur-sm` with `inset-ring-white/20`. Small popovers use `backdrop-blur-sm` (`8px`).
- **Scrims:** The player darkens video behind chrome with gradients — top bar `from-black/80 via-black/40 to-transparent` down to `pb-16`; starting screen radial gradient `bg-radial-[at_15%_95%] from-raised to-black`; ended screen `bg-black/70`. Text over video adds `text-over-video` (layered black text shadow) and subtitles add `text-outlined` (hard black outline) for legibility on bright frames. Title pages fade artwork into paper with multi-stop `from-paper`/`via-paper` gradients horizontally and vertically.
- **Shadows:** Almost none. `shadow-xl`/`drop-shadow-lg` occur only in a few legacy/player spots; do not add shadows to cards, rows, inputs, or buttons. Depth between overlapping layers is expressed by z-index (`z-10` sticky search, `z-20` cast bar/menus, `z-30` side panels) plus blur and ring, not by lifted shadows.
- **Motion as elevation cue:** Transient layering uses short, ease-out motion: `appear` (160ms, opacity + 4px rise), `page` (140ms, opacity + 8px horizontal slide, direction set by `--page-from`), `pop` (180ms, opacity + scale 0.96), `bezel` (500ms, scale/fade ring), and linear `countdown`. Spinners use 1s linear rotation. All `animate-*` usages pair with `motion-reduce:animate-none` (spinners slow to 3s). Under reduced motion, elements appear at their final state with no translation or scale.

## Shapes

Shapes are soft and restrained: most interactive surfaces use 8px corners, with round shapes reserved for controls that float over video or read as handles.

- **`rounded-lg` (8px):** The default for buttons, navigation items, list/result rows, posters, header links, and inline action buttons. This is the most common radius.
- **`rounded-md` (6px):** Chips, small keyboard hints, inline icon/clear buttons, stepper buttons, and the update-notice action. Small elements step down one level.
- **`rounded-xl` (12px):** The search input, QR code card, cast/notification toast bars, stats popover, and seek-bar preview image.
- **`rounded-2xl` (16px):** Settings popover/menu, shortcuts dialog, player buffering card, and the "Add a device" card.
- **`rounded-sm` (4px):** Text links and the seek bar hit area.
- **`rounded-full`**: Round player/control buttons (`size-10`/`size-11`), progress meters (`h-1`), slider track and thumb, posters' status dots, and play overlay.
- **Sharp edges:** Side panels and the top/bottom player chrome are flush to the window edges by design; they are not given partial corner radii. Avoid mixing a sharp-cornered card with rounded controls inside the same group. Nested radii step down (16px container → 8px row → 6px chip). Focus outlines follow the element's radius.

## Components

Components are built from small primitives in `web/src/ui/`, with domain rows in `search/`, `titles/`, `downloads/`, `devices/`, and `player/`. The Blood UI in `pkg/web/` mirrors the same classes; keep both implementations aligned until the Rust 0.8.1 reference is removed.

- **Buttons:** `inline-flex items-center justify-center gap-1.5 rounded-lg font-medium disabled:opacity-50`. Three variants:
  - *Primary:* `bg-ink text-paper hover:bg-white` — the single main action of a screen (e.g. "Add a device", "Play").
  - *Secondary (default):* `text-ink inset-ring inset-ring-white/15 hover:bg-white/10` — Save, Cast, standard actions.
  - *Quiet:* `text-soft hover:bg-white/10 hover:text-ink` — low-emphasis actions such as Remove or Dismiss.
  Three sizes: small `px-2 py-1 text-sm` (inline in text/notices, uses `hit-area`), medium `px-3 py-1.5 text-sm` (default; `pointer-coarse:min-h-11`), large `px-4 py-2.5 text-base sm:py-2 sm:text-sm` (page primary actions; `pointer-coarse:min-h-11`). Links styled as buttons use the same `buttonClass` with no underline; icons are 16px (`size-4`) and `aria-hidden`.
- **Chips:** `rounded-md px-1.5 py-0.5 text-xs font-medium whitespace-nowrap inset-ring`. Tones: plain `text-soft inset-ring-white/10`, good `text-action inset-ring-action/30`, bad `text-error inset-ring-error/30`. Used for resolution, codec, HDR, language, flags, "Pick", and failure notes. Always pair a chip's color meaning with text; `title` carries the explanation for hover.
- **Search field:** 48px tall, `rounded-xl bg-raised text-base text-ink px-3 pl-11 pr-12`, `inset-ring-white/10`, placeholder `text-pencil`; focus draws a 2px `action/70` outline with `-1px` offset (TV: `0.1875rem ink`). Native search cancel button is hidden; a custom clear button appears inside a `size-8` `rounded-lg hover:bg-white/10` hit area. The `/` key focuses from anywhere on the page. Typing debounces 300ms; Enter commits immediately; Escape clears. Sticky status line underneath uses `text-sm text-pencil tabular-nums`. No general-purpose text inputs exist; forms are minimal by design.
- **Result and download rows:** Full-width interactive rows `rounded-lg px-3 py-2.5`, `hover:bg-white/5`, selected `data-selected:bg-white/8`, `text-left`. Primary block holds the release name (`text-base sm:text-sm font-medium text-ink`, tags in `font-normal text-pencil`), a `flex-wrap gap-1.5` chip line, and source names in `text-sm text-pencil`. Secondary block is right-aligned `text-sm text-soft tabular-nums` with size, seeders (green-ish arrow icon, `text-error` when zero), age, and copy state. Rows that are not playable copy a monospace `torrential get …` command on click, showing a clipboard-check icon in `action` for 2 seconds. Download rows show `title · tags` and one summary line (`rate · percent`, `paused · percent`, or state word); error state text is `text-error`.
- **Cards:** No elevated cards. The only card-like panel is the device pairing offer: `rounded-2xl bg-raised p-5`, laid out as column on mobile and row from `sm`, with a 208px white QR tile (`rounded-xl bg-white`) and instructions. Poster tiles are image-only with a 1px inset outline and a `raised` fallback tile. Avatars and decorative illustrations are not part of the system.
- **Title page:** A full-bleed backdrop image sits behind the column at `-z-10`, fading into `paper` horizontally and vertically; mobile hides the horizontal fade and uses a shorter height. Content: logo or hero title, a facts line (`text-sm text-soft tabular-nums`, separated by `·`), synopsis at `max-w-[60ch] text-base text-soft sm:text-sm`, cast line in `text-sm text-pencil`, then actions: primary Play/Resume (large), optional Cast, secondary Save (pressed state turns bookmark icon `action` and label "Saved"), all in `flex flex-wrap gap-2`. Sources and season/episode lists follow with `gap-12` separation.
- **Controls and meters:** Round icon buttons are `size-10` (`size-11` coarse), `rounded-full`, centered 20px SVG in `ink`, `hover:bg-white/15`, `aria-expanded:bg-white/15`, with `aria-label` and `title`. Progress meters are `h-1 rounded-full bg-white/10` with an inner `rounded-full bg-action` (or `bg-pencil` for muted) filling to a percentage. Spinners are circular `border-2 border-current/20 border-t-current` in a 16/20px box, `animate-spin`.
- **Player shell:** The picture is full-bleed black with controls overlaid using the edge variables. The top bar is a dark-to-transparent gradient with back circle button (`size-10`/`size-11`), `text-over-video` title/meta, and readout (`text-sm text-ink/75 tabular-nums`, hidden on mobile). The bottom controls are a scrim/row with round control buttons, a seek bar whose track is 4px (grows to 7px on hover/focus/drag; 6px on touch) with downloaded/buffered/played layers, chapter tick masks, a 3px–14px thumb, and a preview card above showing frame (if available), chapter, and time. Hover/focus reveals controls; while playing idle, controls fade away. Starting and ended screens use centered/edge-anchored layouts with step lists, large titles, and large primary buttons.
- **Player menus and panels:** A menu floats `mb-3` above bottom controls, anchored right, `w-80`, max height `min(78vh, 36rem)`, `rounded-2xl bg-neutral-900/85 p-1.5 inset-ring-white/10 backdrop-blur-xl`, entering with `animate-pop`. Rows are `rounded-lg px-2.5 py-2 text-sm text-ink hover:bg-white/10 focus-visible:bg-white/10`; selected choices show a check icon in `action`; disabled items are `text-pencil`; menu sections use a hairline `border-white/8` and `text-xs font-medium text-pencil` headings. Small stepper buttons are `h-7 min-w-7 rounded-md px-2 inset-ring-white/10`, pressed state `bg-white/15 ring-white/25`. Side panels (files/sources) slide from the right as flush, full-height `w-88 max-w-full bg-raised/95 backdrop-blur-md inset-ring-white/10` drawers with a header row and close button.
- **Dialogs and toasts:** Shortcuts help is a centered `max-w-3xl` `rounded-2xl bg-neutral-900/90 inset-ring-white/10 backdrop-blur-xl` dialog over a `bg-black/60` dimmed layer; its header is `py-3 pr-3 pl-6` with a `size-8 rounded-lg` close button, and its shortcut list uses `px-6 pb-6`, `sm:grid-cols-2`, `gap-x-10 gap-y-6`, with rows separated by `border-white/8` and `<kbd>` labels in `font-medium text-ink`. Player notifications are small floating pills `rounded-xl bg-black/70 py-2 pr-2 pl-4 text-sm text-ink backdrop-blur-md`. Update notices and status lines are inline text in the header, not floating toasts.
- **Header and navigation:** Wordmark left (`font-semibold tracking-tight`), status line (`text-sm text-pencil`, `text-error` when the engine is unreachable; inline code in `font-mono`), nav right. Update notice shows one quiet line with a small text button (`Reload` or `Dismiss`) that is `rounded-sm text-soft hover:text-ink`. The active downloads count is appended in `text-action tabular-nums`.
- **Devices:** The pairing offer uses the card, QR tile, and large monospace code described above; the code has `tracking-widest tabular-nums`. Paired devices are a plain `divide-y divide-white/8` list of rows with name (`text-base sm:text-sm font-medium`), metadata line (`text-sm text-pencil tabular-nums`), and a quiet Remove button. Error states are inline text in `text-error` with optional `text-pencil` hints, never banners.
- **Focus and selection:** Global `:focus-visible` is `2px solid action` with `2px` offset. Search/player inputs use a variant with `action/70` and negative offset. TV mode replaces this with a `0.1875rem` `ink` outline at `0.1875rem` offset. Text selection is `action` at 35%. Every icon-only control carries `aria-label` and `title`. Hit areas stay at least 44px on touch via `pointer-coarse` sizing or `hit-area`.

## Do's and Don'ts

- **Do** use the eight warm palette colors as the only hues; express hovers, borders, and scrims with translucent white or black over them.
- **Do** use `action` only for progress, focus, selection, success, and the main positive link; keep screens mostly paper, ink, and soft.
- **Do** keep one primary (ink-filled) button per screen or major section; make every other action secondary, quiet, or a link.
- **Do** use `tabular-nums` for counts, clocks, sizes, percentages, and seeders, and `text-pretty`/`text-balance` for wrapping prose and headings.
- **Do** respect `prefers-reduced-motion`: every entrance/spinner animation keeps `motion-reduce` handling, and no essential information may depend on motion.
- **Do** provide 44px touch targets on coarse pointers, keep `pointer-fine` density on desktop, and use the `data-tv` focus/scale rules for TV layouts.
- **Do** set `aria-label`/`title` on icon-only controls and use semantic roles (`role="menu"`, `role="menuitemradio"`, `role="progressbar"`, `role="status"`, `aria-live`) as the existing components do.
- **Do** keep safe-area insets on page gutters and player edges, and test layouts at narrow phone widths, TV scale, and wide desktop columns.
- **Do** use glass/blur only when content must sit over moving video; use flat tonal layers and inset white rings everywhere else.
- **Don't** add drop shadows, glossy gradients, rounded card grids, or floating "dashboard" panels to page content.
- **Don't** use pure grey, cool blue/purple accents, saturated green/red, or pure white as a page background or body text color (white is for video overlays, hover fills, and QR paper only).
- **Don't** introduce new font weights, uppercase label tracking, or decorative display fonts; InterVariable and the system mono stack are the entire type system.
- **Don't** use `pencil` for long prose or rely on color alone to convey state (pairs of colored chips always include text, seeders include an icon, errors include a sentence).
- **Don't** hide or restyle the focus ring, remove touch hit areas on coarse pointers, or shrink interactive controls below 40px (44px on touch).
- **Don't** widen text past the `60ch` measure or stretch the main column past `max-w-4xl`; player overlays are the only full-bleed surfaces.
- **Don't** invent separate desktop or mobile UI components; the web app, phone, TV, and future desktop shell must reuse the same primitives, tokens, and CSS.
