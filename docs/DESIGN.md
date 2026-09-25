# 웹툰 리모트 · Native utility UI

## Scope and tokens

Android Views, platform Material light theme, no additional dependencies. The implementation contract follows UI_UPDATE_SPEC.md: compact status-first utility screen, settings always visible, target picker and help progressively disclosed. Native runtime screenshots and A52s visual QA are unavailable under the no-device-operations constraint; font scaling, TalkBack, rotation, Samsung One UI and visual appearance remain explicit manual verification items.

Use an 8dp spacing grid: 16dp screen/card padding and gaps, 8dp internal spacing, 24dp header bottom space. Background #F3F5F7, white cards with 16dp corners and #DEE5E8 border, primary text #172B3A, secondary text #536473, one accent #135C67 and pale accent #E8F1F2. Typography uses Android's system font: header 28sp, card heading 18sp, labels/body 14–16sp. No fixed text heights, ellipsis, or single-line restrictions. Text wraps and the root scrolls. Controls retain native focus, touch feedback and semantics; buttons, switches, checkboxes and SeekBars have minimum 48dp touch height.

## Screen hierarchy and components

1. Brand header with title and one brief subtitle.
2. White status card: master switch, explicit readiness text, compact accessibility/overlay rows with settings actions. Readiness requires enabled master, enabled and connected accessibility service, overlay permission and a selected app; a connected service alone is not readiness. Refresh while resumed and stop callbacks on pause.
3. White settings card: five labeled native SeekBars with current values and short hints. Distance 5–40%/18%, interval 60–1000ms/380ms, transparency 0–70%/12%, horizontal 0–100%/100%, vertical 0–100%/50%. Native accessibility descriptions include current values. Secondary reset restores only these settings and preserves app selections/master state.
4. White target card: selected count and app names, no raw package IDs in the summary. Expandable launcher-app checkbox list; initially expanded only with no selection. Optional package IDs stay inside picker rows. Missing installed apps remain removable. Expansion state survives rotation.
5. White help card, initially collapsed: use, gesture/CANCEL limitations, node fallback distance, accessibility purpose, overlay permission, restricted-settings recovery, service restart and privacy. Disclosure buttons state expand/collapse and preserve state across rotation.

## Insets and accessibility

On API 30+, opt into edge-to-edge explicitly, apply system bar/display-cutout insets to the scrolling root and use dark system-bar icons. Older supported versions retain decor fitting and dark icons. No fixed screen width, horizontal scrolling or nested scrolling lists. TalkBack headings identify cards; controls have informative text/current value. Status text is refreshed only when changed, without periodic announcement spam. Visible words convey state independent of color.

## Overlay contract

The overlay remains a narrow 64dp vertical two-button panel with 56dp buttons and 4dp padding. Its dark #243345 panel has alpha `(100 - transparencyPercent) / 100f`, clamped through normalized 0–70% transparency. Touch bounds and Korean accessibility descriptions do not depend on alpha. Safe position uses 12dp margins where possible, system bars/cutouts and focused app split-screen bounds; tiny bounds clamp panel size. Changes update the existing overlay without service restart.

Tap gestures use the chosen safe-height proportion. Later hold ticks use at most 5% micro-steps, interval 60–1000ms, and gesture duration `(normalized interval − 20ms).coerceIn(40ms, 180ms)`. At 60ms the gesture lasts 40ms; every allowed interval leaves at least 20ms between the nominal gesture duration and the repeat interval. Preserve the 380ms default and existing settings on upgrade. Gesture-first scrolling falls back to app-controlled node actions when unavailable/rejected. UP/CANCEL/leave/foreground change/destruction stop repetition. Android may CANCEL a physical hold during injected gestures, and an already dispatched short gesture may finish after release; disclose this without promising continuous holding on every device.
