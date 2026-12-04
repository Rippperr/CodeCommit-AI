# Frontend design system

P11.2.2 established the shared appearance at baseline `52dc0c1` and was accepted at `960a6a6`. Use the existing surface and focus tokens across the shell. The shared header owns the single appearance selector.

## Palette and roles

CSS defines runtime variables on the document root and maps them to Tailwind v4 utilities with `@theme inline`. Application-only source discovery remains enabled. The original six dark values are preserved. The light palette refines the preliminary values in the architecture using the milestone’s proposed starting colors.

| Token | Dark | Light | Role |
|---|---|---|---|
| canvas | #0C0E13 | #F6F7FB | Document backdrop |
| surface | #141720 | #FFFFFF | Reading panel and status background |
| outline | #242833 | #DCE0E8 | Decorative panel border and divider |
| accent | #7064F5 | #5948DC | Decorative accent rule |
| primary | #F1F2F7 | #20232D | Headings and body |
| muted | #969BAA | #626979 | Supporting copy |
| raised | #1C202C | #FBFBFE | Resting control fill |
| hover | #282D3B | #EEF0F7 | Hovered control |
| selected | #302B49 | #ECE9FC | Pressed control |
| boundary | #747B90 | #757C8B | Required control outline |
| action | #5B4BD9 | #5948DC | Primary action fill |
| on-action | #FFFFFF | #FFFFFF | Text on action fills |
| action-hover | #6251DD | #503DCB | Hovered action |
| action-active | #4E3DC4 | #4532B6 | Pressed action |
| link | #B9B2FF | #4937BA | Underlined navigation |
| focus | #B9B2FF | #4937BA | Keyboard focus ring |
| disabled-surface | #242833 | #ECEEF2 | Inactive control fill |
| disabled-text | #A3A8B6 | #606777 | Inactive label |
| success | #78D6A1 | #17643C | Success text on surface |
| warning | #F2C572 | #785300 | Warning text on surface |
| error | #FF939E | #A62137 | Error text on surface |
| information | #92C8FF | #215A96 | Information text on surface |

Use `bg-canvas text-primary` on the main landmark, `bg-surface border-outline` on a panel and `text-muted` on supporting copy. Use action foreground with action fills when implementing a primary action. Future status messages should include a textual result such as “Completed” or “Failed” alongside their semantic color. Disabled states also require native disabled semantics where applicable.

## Type, spacing and interaction

Use system UI sans and the system monospace stack for identifiers. Page headings scale from 30 to 36px with a 1.15 line height; use 24px/600 section headings, 18px/600 component headings, 16px body and 14px supporting labels or monospace identifiers. These values assume a 16px root and scale with user settings. Use the Tailwind 4px spacing scale, typically 8–12px between related controls, 16px across a divider and 24–40px panel padding. A 12px panel radius, 6px control radius, 1px borders and a soft theme-specific shadow establish depth. Native controls and the recovery link have a 44px minimum height. Forms should wrap before causing horizontal scroll.

Keep keyboard focus visible with a 3px outline and a 3px offset. Forced colors uses the system Highlight color. Links remain underlined. Select hover feedback takes 150ms and only animates background color when motion is permitted. Reduced motion uses the default zero transition duration. No page or theme-change animation runs on startup.

## Preference lifecycle and data boundary

Dark is the default even on a light operating system. The only persisted value is the validated string dark, light or system at `codecommit-ai.theme`. Early initialization in the reviewed local main module sets `data-theme` before mounting React. CSS sets color-scheme and supplies a dark base before the module executes. A stored light preference can briefly encounter that base while assets load. No inline script or CSP exception is needed.

The provider uses the same resolution function, retains the selected preference in memory, and listens for light-scheme changes only while system mode is active. It removes listeners on preference change or unmount. Unavailable media detection falls back to dark in system mode. A failed storage read defaults to dark; a failed write leaves the current selection usable until reload. Each tab keeps its own live choice and reads the last persisted preference on reload. No cross-tab listener, identity data, network calls or other storage keys are involved. The labeled native select shows the preference even when system resolves to another appearance.

## Contrast qualification

Ratios use sRGB channels linearized at 0.04045, relative luminance weights 0.2126/0.7152/0.0722 and (lighter + 0.05)/(darker + 0.05). Threshold comparisons use full precision; figures below are displayed to two decimals. Normal text targets 4.5:1. Essential boundaries and focus indicators target 3:1.

| Foreground / adjacent background | Dark | Light |
|---|---:|---:|
| primary / canvas | 17.27 | 14.64 |
| primary / surface | 16.01 | 15.67 |
| muted / canvas | 6.95 | 5.14 |
| muted / surface | 6.45 | 5.50 |
| primary / raised | 14.53 | 15.18 |
| primary / hover | 12.29 | 13.77 |
| primary / selected | 11.98 | 13.16 |
| on-action / action | 6.08 | 6.20 |
| on-action / action-hover | 5.61 | 7.31 |
| on-action / action-active | 7.53 | 8.81 |
| link / surface | 9.27 | 8.27 |
| boundary / surface | 4.24 | 4.19 |
| boundary / raised | 3.85 | 4.06 |
| boundary / hover | 3.26 | 3.68 |
| boundary / selected | 3.18 | 3.52 |
| focus / surface | 9.27 | 8.27 |
| focus / canvas | 10.00 | 7.73 |
| focus / raised | 8.41 | 8.01 |
| disabled-text / disabled-surface | 6.19 | 4.88 |
| success / surface | 10.17 | 7.18 |
| warning / surface | 11.09 | 6.92 |
| error / surface | 8.46 | 7.26 |
| information / surface | 10.17 | 7.08 |
| on-action / accent | 4.35 | 6.20 |

The final row is a diagnostic: white on the dark decorative accent fails the normal-text threshold. Use the dedicated action fill. Decorative panel outlines carry no control-identification responsibility. Status colors above are qualified on the surface fill. Recheck contrast before using any token on a different background.

## Qualification evidence

- All 24 direct pins matched installed packages and the accepted lock. npm ls --all passed; npm audit reported zero advisories for 285 lock entries. Node 24.21.0 and npm 11.19.0 came from the standard Windows installation. No installation was needed.
- Strict typecheck, ESLint and production build passed. Vitest passed 23 tests across four files, including parsing, failed storage operations, missing media API fallback, live system resolution, explicit preferences, StrictMode subscription cleanup, route states and offline probes.
- Playwright passed 12 journeys: Chromium, Firefox and WebKit at 360, 768, 1024 and 1440px. Fresh contexts started dark under a light OS. Tests tabbed to the selector, checked its visible outline, selected all preferences, reloaded to verify persistence, emulated OS changes and reduced motion, and checked computed colors, viewport fit, document overflow, history and recovery navigation. The existing origin/asset allowlist stayed in place. No unexpected application requests, console errors or page exceptions were observed.
- Initial JS measured 317573 bytes raw / 99240 gzip (+1391 / +439 from P11.2.1). CSS measured 8147 / 2867 (+1401 / +612). HTML measured 396 / 267. The small JS increase covers preference management and the control; CSS adds both palettes and interaction styles. The initial JS budget is 250 KB gzip. No additional production chunks or remote assets were introduced.
- This evidence covers the P11.2.2 screens and tested engines. Oldest-browser qualification, assistive-technology testing, complete WCAG conformance and integrated runtime remain separate.

## Responsive shell conventions

At 1024px and above, use a 240px sticky navigation rail beside a shrinkable workspace. Below that breakpoint, expose the same navigation through a named native modal dialog. The header retains appearance and route context. Use a single main landmark, a skip link and visible focus. Keep unavailable capabilities descriptive. Decorative Lucide SVGs are hidden from accessibility APIs; icon-only controls have text alternatives.

When motion is permitted, the drawer uses a 180ms transform. Native modal release must take effect immediately on dismissal. The exiting visual surface ignores pointer input. Reduced motion omits the slide. Native focus containment handles Tab and Shift+Tab; browsers may briefly move focus to their own chrome at the sequence boundary. Resize to desktop dismisses the modal and focuses main. [Shell qualification](../frontend/README.md#p1123-shell-qualification)

Shared controls use 44px minimum targets, visible validation text and semantic status foregrounds. Confirmation dialogs initially focus Cancel. The component guide records token pairings and announcement conventions. [Shared UI components](FRONTEND_UI_COMPONENTS.md)

Apply button hover and active styles only to enabled controls. Dialog owners can supply a meaningful restoration target when the trigger becomes unavailable. [Dialog and button guidance](FRONTEND_UI_COMPONENTS.md#inventory-and-usage)
