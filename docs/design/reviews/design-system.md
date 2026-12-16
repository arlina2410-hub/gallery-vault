## Design review: Design system and top bar (Phase 1 P2)

### Context and limits

- **Platform / framework:** Android-only, minSdk 29, Jetpack Compose + Material3, Haze 1.7.2.
- **Artifact:** source code of `:core:designsystem` and four Compose previews (light, dark, 200% font, RTL). Previews were not rendered on a device, emulator, or Android Studio in this environment, so layout/appearance points are source-inspected; contrast ratios are computed from the hex tokens by `ColorContrastTest`.
- **App category / thesis:** a quiet lightbox for personal photos organised by time. Neutral grays keep photos untinted; darkroom-safelight amber carries selection/actions; the Living Date is the signature.
- **User goal:** P2 acceptance review against HIG foundations, with Android conventions and `docs/PHASE1_UI.md` §2 taking precedence. No Apple fonts, SF Symbols, or Apple assets.

### Summary

**Good.** The token table is applied exactly and verified by computed WCAG ratios; there is one glass surface with tested solid fallbacks, and the top bar keeps a default-empty backup slot with no backup UI. Two High findings (title truncation at 200% font and unenforced ink content color on glass) and two Medium preview issues were fixed before commit. Remaining items are deferred screen-level work (P4–P6/P8) or the missing Nippo font (H-11).

### Critical

None.

### Improvements

- **[High, fixed] Date title truncates at large text sizes.** *What:* `GalleryTopBar` capped the 32/36 sp date at two lines with ellipsis; at 200% font that is 64/72 sp, so a long localized date could be cut off. *Why:* `accessibility.md › Vision` asks for text enlargement up to 200% with legible content, and `typography.md › Supporting Dynamic Type` says: "Keep text truncation to a minimum as font size increases." *Fix:* removed `maxLines` and ellipsis so the title wraps, kept the row at `heightIn(min = 48.dp)` rather than fixed height, added heading semantics, and covered 200% in the preview. **Fixed before commit.**
- **[High, fixed] Ink was not guaranteed for arbitrary content on glass.** *What:* `GlassSurface` did not provide `LocalContentColor`; slot content such as `backupStatusSlot` or `actions` could inherit black in dark mode on dark glass (for example black on the dark glass over pure white `#474747` is about 2.2:1). *Why:* `dark-mode.md › Dark Mode colors` requires at least 4.5:1 contrast in both appearances. *Fix:* `GlassSurface` now provides `GalleryTheme.colors.ink` as `LocalContentColor` to all content, so descendants default to ink. **Fixed before commit.**
- **[Medium, fixed] Preview body text sat on an untested colorful backdrop.** *What:* the preview placed sample section/body text over the gradient stand-in, where ink contrast was not one of the verified pairs. *Why:* `accessibility.md › Vision` requires contrast checks on actual background pairs; `layout.md › Visual hierarchy` keeps content distinct from floating controls. *Fix:* media content occupies only the top 180 dp under the glass header; text starts below it on the canvas. **Fixed before commit.**
- **[Medium, fixed] Preview chips were smaller than the 48 dp target.** *What:* sample filter chips were roughly 36 dp tall. *Why:* `cross-platform.md › Conventions to check` specifies 48 dp on Material; `PHASE1_UI.md` §2 requires touch targets of at least 48 dp. *Fix:* preview chips now use `widthIn`/`heightIn(min = 48.dp)`. **Fixed before commit.**
- **[Medium, open] Chip selection is conveyed by fill color only in the preview.** *What:* sample selected/unselected chips differ only by color. *Why:* `accessibility.md › Vision`: "Convey information with more than color alone." *Fix in P4:* build the real filter chip with `Modifier.semantics { selected = ... }` so TalkBack announces state, and add a non-color cue (checkmark or weight shift) if it fits the spec visual. The preview chip is non-interactive decoration and does not ship as a control.
- **[Medium, open] Motion and haptics behavior is deferred to screens.** *What:* P2 defines the four motion tokens and Compose snaps animations when the system animator scale is 0, but haptic triggers (pinch steps, selection start, month boundaries) are not implemented yet. *Why:* `motion.md › Best practices`: "Make motion optional." *Fix in P4–P6:* consume `GalleryMotion`, keep movement replaceable by `fade`/snaps, and add the PHASE1 §2 haptic points with tests on device.
- **[Medium, open] Nippo display face is absent in this checkout.** *What:* date/title/section styles fall back to system sans-serif, so the Living Date's intended personality is not visible. *Why:* `typography.md › Using custom fonts` requires custom fonts to stay legible and adapt; the fallback does, but the brand type is missing. *Fix:* supply `nippo_medium.ttf` and confirm its license through H-11 and `docs/design/FONTS.md`; no code change can provide the font.
- **[Low, open] No separate increased-contrast palette.** *What:* the palette already clears 4.5:1 everywhere (minimum 5.46:1 for muted text on surface; glass minimum 8.30:1), but there is no alternate palette keyed to an increased-contrast setting. *Why:* `color.md › Best practices` asks custom colors to supply light, dark, and increased-contrast variants. *Fix in P8:* evaluate whether any pair needs a stronger variant; the default floor is already met.
- **[Low, open] Glass surface has no hairline edge.** *What:* the header is blur plus tint only. *Why:* `materials.md › Liquid Glass` notes the regular variant preserves legibility on busy backgrounds; PHASE1 §2 specifies 24 dp blur and 72% canvas tint only. *Fix:* keep the spec values; verify over real photos on device and add an edge only if a spec change is approved.

### Craft notes

The point of view is present in the tokens: darkroom-safelight amber (`#9A4D00` / `#FFB45C`) against strictly neutral grays, with a 32/36 sp date as the screen title. Restraint is good: the header is monochrome on glass and accent is reserved for selection/primary state. The previews only show a header and small content sample, not the grid or scrubber, and the missing Nippo fallback dilutes the signature today; the Living Date moments in P4 will carry it. Not a template look; the glass media stand-in is needed to demonstrate blur, and no shipped chrome is superfluous.

### What works

- Exact PHASE1 §2 tokens with tests: color table, type scale (including Nippo ≥17 sp guard and `tnum` micro), spacing steps/gutter/48 dp target, shapes, and motion specs.
- Computed contrast: every defined text/background pair passes 4.5:1 in both themes (light 5.46–18.42:1, dark 7.42–18.76:1). Ink on 72% glass passes over pure black and pure white (light 9.25:1 / 18.42:1; dark 18.76:1 / 8.25:1). The 94% solid fallback also passes over pure black and white (light 16.12:1 / 18.42:1; dark 18.76:1 / 17.09:1).
- One `GlassSurface` enforces the layer rule from `materials.md › Liquid Glass`: glass only on floating chrome, never content. Fallback decisions (below API 31, low RAM, Reduce transparency, missing haze state) are a pure function covered by `GlassFallbackTest`.
- `GalleryTopBar` has `backupStatusSlot: BackupStatusSlot = {}` that renders nothing by default; Phase 1 adds no backup UI. Overflow is a 48 dp Material icon button with a localized content description, and the date has heading semantics.
- Theme follows `isSystemInDarkTheme()`, has no dynamic color and no app-level switch; `MainActivity` wraps the Phase 0 harness without changing public APIs. Inter 4.1 is bundled with its OFL license; Material icons are Apache-2.0; no Apple fonts or assets are present.
- Previews cover light, dark, 200% font, and RTL; the RTL preview flips layout direction so `Row` and status-bar padding follow reading order.

### Platform notes

- Android/Material conventions apply over Apple's: 48 dp touch targets, Compose semantics/TalkBack, `isSystemInDarkTheme()`, and `enableEdgeToEdge()` with `statusBarsPadding()` on the header; sentence case per PHASE1 §2 writing.
- Android has no system Reduce Transparency setting; `GalleryVaultTheme(reduceTransparency = ...)` exposes the flag for P7 Settings. Low RAM uses `ActivityManager.isLowRamDevice`.
- Haze blur uses RenderEffect on API 31+; blur quality, performance on real photos, and the solid fallback paths still need a device test (H-5).
- Nippo delivery for CI and local builds is documented in `docs/design/FONTS.md` (H-11).
