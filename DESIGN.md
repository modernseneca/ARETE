# ARETĒ / Αἰγαῖον — Native design system

The five supplied Pinterest screens are references, not assets to redistribute. Their names, original UI, photography, logos, and commercial content are not included in this repository. The first supplied screenshot documents the V3 Today-card stretching defect. This design deliberately changes the information architecture and interaction model, rather than re-skinning V4.

| Reference | Observed visual principle | Native implementation |
|---|---|---|
| NeuroAstro | Central fluid luminous orb, concentric wave paths, orbiting pill controls, restrained space around a single interaction | Today commitment orb, four tappable check-in bubbles, softly illuminated layered rings, native progress indicator and reduced-motion setting |
| Minimalist pastel home-screen collection | Spacious typography; hazy sky/sea layers; quiet, sparse surfaces; atmospheric colour | Pale mineral background, editorial greeting, original Aegean landscape/ruin illustration, ivory and muted blue-green palette |
| Casino/social UI | Rounded full-bleed panels, floating transparent navigation bar with visible content underneath, active icon highlight | Native translucent floating dock with sampled backdrop, clipping, API 31+ blur and low-resolution fallback; individual rounded active state and central create bubble. No casino-related content. |
| Beauty studio | Content arranged in layered rounded cards, image-led composition, pill filters, rounded bottom sheets | Aegean scene inset within reflection card, overlapping translucent label, horizontal pill tabs, native rounded create/edit sheets |
| Notes concept | Soft colour transitions, glass-like floating controls, modular asymmetric surfaces, generous rounded corners | Layered native canvas gradients, orbit panel, focus/rhythm bento row, glass habit controls, restrained visual density |

## Design tokens

- Ivory marble: `#F3F4F0`
- Ink/slate: `#253B43`
- Aegean blue: `#426C7C`
- Sea mist: `#D9E8E6`
- Lavender mineral: `#DEDFEB`
- Warm limestone: `#EBDFD0`
- Primary surface radius: 28–34 dp; pill controls approximately 24–36 dp; dock 36 dp.
- Native system sans for controls; native serif for philosophical reflection, main headings and EPUB reading.
- Original native vector iconography; no licensed typefaces or copied Pinterest imagery.

## Native layout and animation safeguards

- `FrameLayout` root with a native `ScrollView` and independent fixed-height floating dock.
- Orb stage height is explicit (251 dp or 283 dp); its View draws in its measured bounds. No child calculates or changes its parent's height. Habit check-ins update existing labels, bubble styles and the orbit percentage instead of rebuilding the Today screen.
- Orb motion animates only the internal curves and light. It stops when its window/view is no longer visible or when reduced motion/system animation settings are disabled. A scrolling view may still animate while attached to its visible window; profile battery use on device.
- Glass sampling draws the independent background and content views, not the dock or root. The sample is downscaled, the dock has fixed bounds, and Android 12+ applies a native `RenderEffect` blur. Earlier devices use a downsampled soft-glass fallback. This is not HTML/CSS backdrop-filter.
- Native 3D scene lives in its own 260 dp viewport in Academy → Gallery. OpenGL ES renders real geometry with a fixed projection; drag or keyboard arrows rotate it, no infinite layout loop or automatic frame loop. A CC0 museum scan can be bundled if the verified download succeeds. Otherwise, original Doric-inspired geometry is used.
- UI navigation fades/translates briefly; reduced motion and system animator settings are respected. Default Android dialog/system transitions may depend on system settings.

## Scope and visual verification

This is the implemented native source design, not an emulator screenshot. The Android compiler, SDK and emulator were unavailable in the authoring environment, so visual parity and native device behaviour are pending the CI run and manual review. The workflow produces screenshots of the actual emulator if successful. Review the dock blur, 3D framing and accessibility at 320–430 dp phone widths, tablet/landscape widths, and large font settings before release.
