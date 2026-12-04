# Play Store Assets & Copy

Static Play Store listing copy and visual assets for Memory Lights (`com.happypuppy.memorylights`).

## Asset Inventory

| Path | Description |
|---|---|
| `listing.md` | Store listing copy (title, descriptions, what's new, categorization) |
| `privacy_policy.md` | Privacy policy text and hosting notes |
| `icon_master.png` / `icon_512.png` | Master and 512x512 Play Store app icons |
| `feature_graphic.png` | 1024x500 feature graphic (rendered via `render_feature_graphic.sh`, spec in `feature_graphic.md`) |
| `screenshots/` | 8 phone screenshots (`1080x2424`) |
| `share_card_preview.png` | Sample `1080x1080` score-card share image |
| `RELEASE.md` | Legacy manual Play Console upload notes |

## Live Status & Sync

Live Play Console track state and release status live in `/Users/guy/dev/android/cicd/app-state.md`. Validate and sync store listings/graphics via `/Users/guy/dev/android/scripts/play-store-sync.py`.
