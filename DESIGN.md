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

## Local-time appearance

The app reads the device clock and time zone. Morning starts at 05:00, daytime at 12:00, evening at 17:00 and night at 21:00. The device time zone controls all four boundaries. The morning and daytime palettes use pale mineral colors. Evening shifts to lavender and warm highlights. Night uses dark blue and lavender with light text. The clock is shown on Today, and Settings shows the active device time zone.

## Today and the navigation dock

Today uses a set of individually styled native widgets. Focus and Rhythm sit side by side where width and text size allow. The daily reading pairs a source-labelled passage with the Cape Sounion photograph. The fixed check-in stage keeps its dimensions while habits are marked. The customization screen stores widget order and visibility on the device, and tracking backups preserve them.

The compact dock has a translucent tint, edge and directional sheen. Actual content scrolls behind it. The dock keeps no sampled image or screenshot of the page. Each destination has a centered vector icon, label and accessible selected state. The referenced interfaces informed the grouping, visual hierarchy and translucency. Their art and brands remain outside the app.

On Today the ambient animation pauses when the orbit leaves the scroll viewport or when the app goes to the background. Reduced motion and battery saver also pause orbit and navigation animation. The OpenGL sculpture viewport is fixed at 260 dp and renders only when needed. The packaged Marcus scan uses its source Y-up orientation. User-imported scans retain the Z-up default and a manual axis control.

## Guide profiles

The full-page profiles use an artwork-led hero with the guide’s name, school and era above the biography, teachings, recommended reading and a practical reflection. Portraits are used when there is suitable verified artwork. The remaining profiles use original architecturally inspired artwork.

## Asset credits

- Cape Sounion and the Temple of Poseidon, photograph by George E. Koronaios, 9 June 2018. Resized and cropped within the app. CC0 1.0. [Wikimedia Commons source](https://commons.wikimedia.org/wiki/File:Cape_Sounion_and_the_Temple_of_Poseidon_on_June_9,_2018.jpg)
- Marcus Aurelius, Italian, late 16th century, bronze and brass. The Metropolitan Museum of Art, Gift of Ogden Mills, 1927, 27.36.10. Public Domain. The app renders a desaturated crop. [The Met collection](https://www.metmuseum.org/art/collection/search/195735)
- Bust of Marcus Aurelius, Ra 61 b. Musée Saint-Raymond and IMA Solutions. CC0 1.0. [Wikimedia Commons source and scan](https://commons.wikimedia.org/wiki/File:MSR-Marc_Aur%C3%A8le-Ra61b.stl)
- The source-text catalogue links to named editions, including public-domain editions from Project Gutenberg. External catalogue links require a browser connection. The app bundles its own practical exercises and clearly labels modern reflections.
