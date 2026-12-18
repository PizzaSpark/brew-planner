# Modrinth publishing kit: Brew Planner

Everything for Modrinth's "Publishing checklist", in order. Gallery images come from the
game test in gallery mode (see "Regenerating" below), so they're real in-game screenshots.

## 1. Description (required)

- **Summary** (the one-liner under the title): `Plan any potion and get guided through it at the brewing stand.`
- **Description**: paste [`description.md`](description.md).

## 2. Upload a version (required)

This is the "Versions" page: one upload per release.

| Field | Value |
| --- | --- |
| File | `exports/brew-planner/brew-planner-0.1.0+mc26.4.1.jar` in the workspace root. Make it with `.\build.ps1 export` |
| Version number | `0.1.0` (must match `mod_version` in `gradle.properties`) |
| Version title | `Brew Planner 0.1.0` |
| Release channel | Beta (first release; switch to Release once people have tried it) |
| Loaders | Fabric |
| Game versions | 26.4.1 |
| Changelog | paste [`versions/0.1.0.md`](versions/0.1.0.md) |
| Dependencies | **Fabric API**: required. **Mod Menu**: optional |

For later releases: bump `mod_version`, build, add `versions/<version>.md`, upload.

## 3. Icon

See the note on the icon in the Disclosures section first.

## 4. Gallery

Upload in this order; mark the first one **Featured**.

| File | Title | Description |
| --- | --- | --- |
| `gallery/1-planner.png` | Planner | Pick any potion and see every brew in the chain, plus everything it takes. |
| `gallery/2-search.png` | Search | Type to find a potion; drinkable, splash and lingering each have a tab. |
| `gallery/3-stand-guide.png` | Brewing stand guide | Says what goes in next and outlines the stacks to use. |
| `gallery/4-brewing.png` | Keeps up by itself | Reads the bottles in the stand, so it always knows the next step. |
| `gallery/5-take-out.png` | Done | Every step checked off; take the potions out. |
| `gallery/6-chest-roles.png` | Chest roles | Mark chests for ingredients, bottles, fuel or finished potions. |
| `gallery/7-from-chests.png` | Ingredients from nearby chests | With automation on, it counts what's in chests within reach. |
| `gallery/8-do-it-for-me.png` | Do it for me | Automation fetches from the marked chests, runs the stand and stores the potions. |
| `gallery/9-settings.png` | Settings | Guide, highlights, default bottles, sounds and automation (off by default). |
| `gallery/10-mod-menu.png` | Mod Menu | Configure it from Mod Menu. |

## 5. External links

| Link | URL |
| --- | --- |
| Source code | https://github.com/PizzaSpark/brew-planner |
| Issue tracker | https://github.com/PizzaSpark/brew-planner/issues |

(The GitHub repo doesn't exist yet: create it before publishing.)

## 6. Other project settings

- **License**: MIT
- **Environment**: client-side only (works on vanilla servers)
- **Categories**: Utility (suggested; add Magic if you like it for potions)

## 7. Content disclosures

Based on Modrinth's Content Rules and its Content Disclosures help article (checked 2026-12-18):

| Disclosure | Applies? | Why |
| --- | --- | --- |
| AI-generated code | **Yes** | The mod's code was written with Claude (an AI assistant). |
| AI-generated text | **Yes, if you use these files as-is** | `description.md` and the changelog were drafted by Claude. Rewrite them yourself and this no longer applies. |
| AI-generated assets | **Yes, for the current icon** | See the icon note below. |
| AI functionality | No | Nothing uses AI while running. |
| Contains Advertisements | No | |
| Contains Paid Features | No | |
| Contains Telemetry | No | The mod makes no network requests. |
| Contains Derivative Content | No | Written from scratch; no one else's code or assets. |
| Photosensitivity Warning | No | Nothing flashes. |
| External System Interactions | No | It only writes its own config files, which Modrinth explicitly excludes. |

**Icon note:** Modrinth's rule 6.2 says no image on a project page (icon, gallery, description) "may be created or derived from generative AI output". The current icon was drawn by Claude (`art/make_icon.py`), so it **can't be the Modrinth project icon**. Draw your own 32×32 pixel-art icon, save it scaled up to 512×512 as `src/main/resources/assets/brew-planner/icon.png`, and use it for both the mod and Modrinth. Then "AI-generated assets" no longer applies. The gallery images are fine: they're real in-game screenshots.

## 8. Submit for review

Once 1–7 are done. Moderators review it before it's public.

## Regenerating the gallery

```powershell
$env:BREWPLANNER_GALLERY = "1"; .\build.ps1 runClientGameTest; Remove-Item Env:BREWPLANNER_GALLERY
```

Starts the game at 1280×720 with GUI scale 2 and saves `gallery-*` shots in
`build\run\clientGameTest\screenshots\`. Copy the good ones into `gallery/`.
