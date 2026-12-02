# ARETĒ / Αἰγαῖον — Native design system

The five supplied Pinterest screens are references, not assets to redistribute. Their names, original UI, photography, logos, and commercial content are not included in this repository. The first supplied screenshot documents the V3 Today-card stretching defect. This design deliberately changes the information architecture and interaction model, rather than re-skinning V4.

| Reference | Observed visual principle | Native implementation |
|---|---|---|
| NeuroAstro | Central fluid luminous orb, concentric wave paths, orbiting pill controls, restrained space around a single interaction | Today commitment orb, four staggered tappable check-in bubbles, softly illuminated layered rings, native progress indicator and reduced-motion setting |
| Minimalist pastel home-screen collection | Spacious typography; hazy sky/sea layers; quiet, sparse surfaces; atmospheric colour | Pale mineral background, editorial greeting, Cape Sounion photograph, ivory and muted blue-green palette |
| Casino/social UI | Rounded full-bleed panels, floating transparent navigation bar with visible content underneath, active icon highlight | Native translucent floating dock with sampled backdrop, clipping, API 31+ blur and low-resolution fallback; individual rounded active state and central create bubble. No casino-related content. |
| Beauty studio | Content arranged in layered rounded cards, image-led composition, pill filters, rounded bottom sheets | Cape Sounion photograph inset within the daily wisdom card, overlapping translucent label, horizontal pill tabs, native rounded create/edit sheets |
| Notes concept | Soft colour transitions, glass-like floating controls, modular asymmetric surfaces, generous rounded corners | Layered native canvas gradients, orbit on the page backdrop, focus and week summaries, glass habit controls, restrained visual density |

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

## Today and the navigation dock

The 0.5.1 Today layout puts the luminous orb directly on the mineral backdrop. The four check-in pills sit at staggered positions around the ring. They retain native focus, click and accessibility states. The color and length of the ring show progress alongside the numeric count. The fixed stage is 258 dp on narrow phones or 286 dp at standard widths, with 36 dp added for large text. Drawing coordinates depend only on measured bounds. Checking in updates existing views.

The floating dock is 66 dp tall. It samples the separate backdrop and scroll content into a reusable downsampled bitmap. Android 12 and later apply a native blur. Earlier versions use a softened sample. The blurred image is blended with a light glass surface so the icons and text retain contrast over darker content. Navigation has a 48 dp create button and 54 dp tab targets. The selected icon has a highlighted surface and a separate selected state for accessibility.

On Today the ambient animation pauses when the orbit leaves the scroll viewport or when the app goes to the background. Reduced motion and battery saver also pause orbit and navigation animation. The OpenGL sculpture viewport is fixed at 260 dp and renders only when needed. The packaged Marcus scan uses its source Y-up orientation. User-imported scans retain the Z-up default and a manual axis control.

## Asset credits

- Cape Sounion and the Temple of Poseidon, photograph by George E. Koronaios, 9 June 2018. Resized and cropped within the app. CC0 1.0. [Wikimedia Commons source](https://commons.wikimedia.org/wiki/File:Cape_Sounion_and_the_Temple_of_Poseidon_on_June_9,_2018.jpg)
- Bust of Marcus Aurelius, Ra 61 b. Musée Saint-Raymond and IMA Solutions. CC0 1.0. [Wikimedia Commons source and scan](https://commons.wikimedia.org/wiki/File:MSR-Marc_Aur%C3%A8le-Ra61b.stl)
- The source-text catalogue links to named editions, including public-domain editions from Project Gutenberg. External catalogue links require a browser connection. The app bundles its own practical exercises and clearly labels modern reflections.
