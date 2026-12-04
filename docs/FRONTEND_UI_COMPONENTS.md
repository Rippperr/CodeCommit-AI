# Shared frontend components

P11.2.4 builds on the accepted shell at `e27c676`. Status is awaiting independent acceptance.

## Implementation decision

Use local React 19.3.1 components, strict TypeScript 6.0.3 and the existing Tailwind 4.3.5 semantic tokens. The shell already provides navigation, drawer focus management, route recovery and theme selection. PagePanel now composes Card and retains its named section and h1. Only Card enters the production JavaScript graph through this change. Shared modules import React and sibling presentation primitives. Routes and features own data, authorization decisions, messages and action callbacks.

The npm registry lists shadcn 4.23.1 as MIT with Node >=20.18.1 and no declared peers. Node 24.21.0 satisfies the CLI engine. The npm bulk advisory lookup for that exact package returned an empty object. This check covers the CLI package itself. The application lockfile was audited separately. The absence of CLI peer requirements does not establish generated-code compatibility. [Package metadata](https://registry.npmjs.org/shadcn/4.23.1)

The documented init command installs dependencies and configures utilities and CSS variables. Add copies registry sources and resolves dependencies. Its dry-run, view and diff options support inspection. The reviewed New York v4 button uses Radix Slot, class-variance-authority, cn and a different semantic palette. Its default 36px button would require adjustment. React and Tailwind support the implementation style, but adapting that source adds dependencies and conventions for features this scope can implement with native elements. No CLI execution, installation, generation or alias changes were needed. Registry items are independently mutable. [CLI reference](https://ui.shadcn.com/docs/cli) · [Reviewed registry button](https://ui.shadcn.com/r/styles/new-york-v4/button.json)

## Inventory and usage

- **Button and IconButton** support primary, secondary, ghost and destructive variants, regular and large targets, native form attributes and decorative leading/trailing icons. Set an explicit submit type for submission. Pending actions are disabled and marked busy. IconButton requires a meaningful label. P11.2.7 owns operation-level single-flight protection.
- **Input, Textarea and Label** associate visible labels, caller IDs, external descriptions, helper text and visible validation messages. Pass native required, readOnly, disabled, name, value/onChange or defaultValue. Supply approved validation copy.
- **Card** supplies a surface. Use ordinary headings and paragraphs for content and choose a named section only when it merits a landmark.
- **StatusBadge and Alert** take neutral, information, success, warning or error tones. Provide text that names the status. A static Alert is ordinary content. Set urgent only for a new time-sensitive message.
- **Dialog and ConfirmationDialog** use showModal, native inertness, an explicit dismiss button and Escape. Set open from the owner and clear it in onDismiss. Confirmation initially focuses Cancel. The confirm callback owns the decision to close. The dialog reads initialFocus when opening. Changes to the ref during an open session do not restart the modal. Native method="dialog" submission runs constraint validation before closing. Cleanup closes synchronously and attempts to restore the original trigger. If the trigger is removed or cannot receive focus, the owner can pass returnFocusFallback pointing to a mounted, visible, enabled control outside the dialog. Keep that target mounted through cleanup. The close handler checks current native state to ignore stale events after reopening. Nested or concurrent modals and focus restoration across route unmounts that remove both targets are outside qualification.
- **Spinner and Skeleton** are decorative. **LoadingState** provides one polite status message. Mark a separate updating content region busy when appropriate. A skeleton is static and the spinner animates only under normal motion.
- **EmptyState** represents a completed empty result. **ErrorState** uses fixed display copy for failure, offline or unavailable and accepts a real recovery action. Keep diagnostics and untrusted server strings outside presentation. Route-level errors retain the existing return link.

```tsx
<Input label="Title" id="title" name="title" required helper="Use a descriptive title." />
<Button type="submit" loading={saving}>Save</Button>
<ConfirmationDialog open={asking} title="Discard edits?" description="Unsaved edits will be lost."
  confirmLabel="Discard" onDismiss={cancel} onConfirm={discard} />
```

Tooltips are deferred until a control has supplemental guidance beyond its visible or accessible name. Design for keyboard, hover, dismissal and touch at that point. Toasts are deferred until a real operation needs a transient announcement. Keep actionable errors persistent.

## Appearance and contrast

The existing provider resolves system appearance into dark or light tokens. Controls have at least 44px targets, focus outlines and system focus colors in forced-colors mode. Destructive actions use error-colored text and borders. Ratios below use WCAG sRGB relative luminance and the unrounded token values. Each slash-separated group follows the order in the first column.

| Foreground / backgrounds | Dark | Light |
| --- | --- | --- |
| Error on raised, hover, selected, surface | 7.68 / 6.49 / 6.33 / 8.46 | 7.03 / 6.37 / 6.09 / 7.26 |
| Primary on raised, hover, selected | 14.53 / 12.29 / 11.98 | 15.18 / 13.77 / 13.16 |
| Muted, info, success, warning on surface | 6.45 / 10.17 / 10.17 / 11.09 | 5.50 / 7.08 / 7.18 / 6.92 |
| Boundary on raised, surface | 3.85 / 4.24 | 4.06 / 4.19 |
| Focus on surface, canvas | 9.27 / 10.00 | 8.27 / 7.73 |
| On-action on base, hover, active | 6.08 / 5.61 / 7.53 | 6.20 / 7.31 / 8.81 |
| Disabled text on disabled surface | 6.19 | 4.88 |

## Qualification boundary

Vitest exercises native attributes, labels and descriptions, explicit submission, pending controls, status priorities, heading semantics and state copy under the existing transport guard. Playwright retains the production-only network allowlist. A separate spec builds its own fixture in memory and fulfills only exact generated asset paths for local GET requests. The fixture has no public route, disk build or production import. It exercises native modal behavior, form submission, rapid reopening, focus, dark/light appearance and reduced motion at 360px. Screen-reader and physical touch-device testing remain outside this evidence.

| Production asset | Raw bytes | Node gzip bytes | Gzip delta from P11.2.3 |
| --- | ---: | ---: | ---: |
| Initial JavaScript | 326693 | 102199 | +38 |
| CSS | 14837 | 4491 | +597 |
| HTML | 396 | 267 | +1 |

CSS includes the shared component rules. The JavaScript budget is 250000 gzip bytes. All 25 direct pins match the accepted lockfile. The frontend npm audit reported zero advisories across 286 dependencies.

## Independent review corrections

- **UI-01** Scope button hover and active styles to enabled controls for all variants. The original disabled-hover selector won through source order. The correction makes the interaction-state policy explicit. The browser fixture checks disabled and pending foreground and background before and during hover in both themes, pointer activation, and the pending accessible name.
- **UI-02** The native dialog keeps its current-state check for delayed close events. The browser fixture checks initial focus, explicit and Escape dismissal, repeated forward and reverse keyboard traversal, rejection of background focus, rapid reopen, owner-driven closure, unavailable trigger restoration and unmount. Browser chrome may participate in keyboard traversal. The fixture mounts a dialog already open under StrictMode in a production-mode build.
- **UI-03** An empty required field keeps its native dialog form open. Valid submission closes it. The actual confirmation component defaults to Cancel, tests distinct cancellation and confirmation callbacks, and leaves the decision to close after confirmation with the owner. Component tests also check required and read-only attributes and controlled text updates.
- **UI-04** The fixture checks horizontal fit, dialog viewport fit, scrolling to focused controls, both theme palettes and reduced versus normal spinner motion. Its in-memory asset guard records unexpected request failures and failed HTTP responses. Blocked requests are recorded once. Assistive technology, physical touch devices and minimum supported browser versions remain outside this evidence.

### Final verification

Vitest passed 30 tests in five files. The final complete Playwright run passed 21 distinct journeys with zero failures or skips. This includes the 15 accepted shell journeys and two component fixture journeys per engine. The earlier P11.2.4 Firefox sandbox registry crash occurred before application assertions. The correction runs used the existing browsers outside that sandbox and Firefox launched successfully. The first correction run recorded three fixture assertion failures because the disabled-control pointer probe moved focus before a keyboard activation. Targeting the opener explicitly resolved the fixture issue in all three engines.

Independent TypeScript, ESLint, production build, dependency-tree validation and Git whitespace checks passed. Both package files match the accepted commit. Lockfile SHA-256 is `9B53CEE54AB3E6F53717ADE705B7973DE669ED5CED57E487E91D06EDBDE63F16`. The production bundle check found no fixture markers. P11.2.4 awaits independent acceptance.
