# Fonts — GalleryVault Phase 1

The design system loads fonts from Android assets, never from `res/font` or `R.font.*`, so a
missing file cannot break compilation. Both families fall back to `FontFamily.SansSerif`.

PHASE1 P2 says "use Nippo from res/font if the files are there". It is loaded from assets
instead because P2 also requires the module to build and fall back when Nippo is absent; any
`R.font.*` reference would fail compilation in that case. The asset path is
`assets/fonts/nippo_medium.ttf` for local/CI injection, and the loader probes for it at runtime.

## Inter (bundled)

- Files: `core/designsystem/src/main/assets/fonts/Inter-Regular.ttf`,
  `core/designsystem/src/main/assets/fonts/Inter-Medium.ttf`
- Version: Inter 4.1 static TTF, from the official release
  <https://github.com/rsms/inter/releases/tag/v4.1>
- License: SIL Open Font License 1.1, bundled at
  `core/designsystem/src/main/assets/fonts/INTER_OFL.txt`
- Used for body, label, meta and micro styles (PHASE1_UI §2).

Inter is committed because its OFL license permits bundling. The app never downloads fonts at
runtime.

## Nippo Medium (not committed; inject for local/CI builds)

- Expected asset path: `core/designsystem/src/main/assets/fonts/nippo_medium.ttf`
- Used only for the Living Date, screen titles and day/month headers at 17 sp or larger.
- **Status:** no Nippo files or Nippo license file were present in this checkout, so the loader
  currently falls back to the system sans-serif. Nippo was not downloaded.
- **Public repo rule:** keep Nippo files out of git. `.gitignore` ignores
  `**/assets/fonts/nippo_*.ttf`.
- **Before adding:** check the license shipped with Nippo to confirm the app may embed and
  redistribute the font. Record the result and proof link in `RELEASE_GATES.md`.

### How CI should receive Nippo

Pick one method that keeps font bytes out of the public repository:

1. **GitHub Actions secret (base64):** store the file as `NIPPO_MEDIUM_TTF_BASE64` in the
   protected build environment or repository secrets, then add a step before `./gradlew`:

   ```yaml
   - name: Materialize Nippo font
     run: |
       if [ -n "$NIPPO_MEDIUM_TTF_BASE64" ]; then
         mkdir -p core/designsystem/src/main/assets/fonts
         printf '%s' "$NIPPO_MEDIUM_TTF_BASE64" | base64 -d \
           > core/designsystem/src/main/assets/fonts/nippo_medium.ttf
       fi
     env:
       NIPPO_MEDIUM_TTF_BASE64: ${{ secrets.NIPPO_MEDIUM_TTF_BASE64 }}
   ```

   Do not expose the secret to untrusted pull-request workflows. The `if`-style skip
   deliberately lives in the shell because GitHub Actions does not allow the `secrets` context
   directly in a step's `if:` expression.

2. **Private asset artifact:** keep the font in a private repository or release and download it
   in a trusted job with a read-only token into the same path before building.

For local builds, copy `nippo_medium.ttf` into that folder; it is ignored by git. Without it the
app compiles and runs with the system sans-serif.

## Icons

The overflow icon is `Icons.Filled.MoreVert` from
`androidx.compose.material:material-icons-core` (Apache-2.0, pinned by the Compose BOM). Future
icons use Material or Lucide vectors only; no Apple SF Symbols or Apple assets.
