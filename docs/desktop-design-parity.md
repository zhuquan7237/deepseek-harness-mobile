# Desktop visual parity (v0.6.5)

Reference: DSH Desktop 0.8.6, engine 0.3.0-rc.3, installed official
\`dsh-client-ui-theme/src/styles/design-platform.css\` and \`base.css\`.
This is the standard desktop appearance, not the optional maid-atelier skin.
The inspected user's desktop has skins disabled. No third-party skin artwork is copied.

## Ten acceptance rounds
1. Freeze the reference token and interaction map (this document).
2. Implement neutral light/dark canvases, desktop-brand primary actions, accessible business blue,
   and the official 4/8/12/16/20/28 radius hierarchy in Android.
3. Consolidate outlined fields, button states, toolbar and sheet components, no pill-only controls.
4. Adapt desktop sidebar/workspace navigation to the phone: persistent New session, workspace
   selection, compact rows, retain search/filter, reconnect and cached session functionality.
5. Match the desktop conversation header: session title, machine/state context, explicit actions.
6. Match the desktop input card and model selector; focus outline, attachment/send/queue/steer,
   no cramped controls at narrow widths.
7. Match transcript, reasoning/tool/approval/file cards and preview framing; retain selectable Markdown.
8. Pairing, model configuration, settings and transfer diagnostics share the same controls.
9. iOS native shell uses the same neutral theme and system appearance; scoped presentation-only
   WebView CSS brings the live companion into alignment without touching authentication.
10. Render light/dark and large-text/narrow layouts, test pairing/replay/preview/regression,
    validate build/signature/relay before release.

## Design decisions
- Official desktop canvas white (#FFFFFF) / #151517, sidebar #F9FAFB / #1B1B1C,
  primary text #0F1115 / #F9FAFB, elevated dark panel #232324.
- Primary solid action is near-black / near-white, not a saturated blue CTA. Blue is used for
  links, focus and activity. Small text adjusts the desktop muted/desaturated tokens for WCAG AA.
- Desktop shapes: xs 4, sm 8, md 12, lg 16, xl 20, panel 28; mobile retains touch targets >=48dp
  where controls are primary/standalone and does not shrink text to desktop pixel sizes.
- Desktop sidebar becomes a phone workspace list, not a clipped desktop; keep all supported actions,
  avoid changing API/relay/pairing/token behavior or claiming unavailable desktop capabilities.
- Physical device, Android emulator, iOS web shell and relay are distinct acceptance environments.
