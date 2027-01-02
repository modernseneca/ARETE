# Aretē — Native design system

## Mist

Today, Plan and You share a softly colored header and a floating dock. Day uses a pearl surface and dark text. Night uses graphite and pale lavender. The header fades into the page as it scrolls. When reduced motion is on, the header stays still.

Plan opens as a left-aligned vertical index. Each section has a distinct icon, label and disclosure arrow. One row opens at a time. Calendar keeps its date gestures. You leads with the user's profile and seven days of activity. A day's ring compares check-offs with the most active day in that period. Tap the week to read the totals.

The centered dialog frame adapts to the keyboard and lets longer forms scroll. Both Call Aura controls open the same conversation. The separate microphone in the dock starts quick dictation.

Today shares the other tabs’ Mist header. Call Aura sits beside the date. A greeting, tappable counts and a seven-day strip lead into the Daily brief shortcut. Each ring shows completed tasks and habits as a share of planned items on that date. The timeline highlights the current time alongside nearby events. The welcome mark settles into place and a short crossfade accompanies tab changes. The reading panel fades in without scaling. It stays silent until the reader selects Listen to Aura. A selected date in You reveals that day's recap. In Plan, a rightward swipe on a local list entry toggles its importance. The same control stays available in the item details.

Settings is a full page. Appearance and the daily reminder sit above grouped rows. Profile, membership and About use the same spacing, surface colors and back navigation.

### Small actions in Mist

Today shows at most one routine suggestion. **Aura noticed** links to the evidence and privacy controls. The suggested action and **Skip today** stack at larger font sizes. The existing daily reminder can flag a suggestion without repeating a task or habit name on the lock screen.

An empty Plan section pairs a small line drawing with one useful action. Completion and reminder confirmations sit above the dock and keep Undo or View reminder reachable when the text scrolls. A completed day gets a single summary. New forms can be resumed from Add after Back or leaving the app. Cancel remains an explicit discard.

Daily brief uses still placeholders while it reads the plan, calendar and permitted activity. The label follows the outstanding work. Retry stays inside the panel and never starts the voice. On the launcher, task and agenda rows spend any extra height on longer titles while preserving the page controls and tap targets.

## Previous experience

The five supplied Pinterest screens are references, not assets to redistribute. Their names, original UI, photography, logos, and commercial content are not included in this repository. The first supplied screenshot documents the V3 Today-card stretching defect. This design deliberately changes the information architecture and interaction model, rather than re-skinning V4.

| Reference | Observed visual principle | Native implementation |
|---|---|---|
| NeuroAstro | Central fluid luminous orb, concentric wave paths, orbiting pill controls, restrained space around a single interaction | Today commitment dial, habit controls in a grid, layered rings, native progress indicator and reduced-motion setting |
| Minimalist pastel home-screen collection | Spacious typography; hazy sky/sea layers; quiet, sparse surfaces; atmospheric colour | Pale mineral background, editorial greeting, Cape Sounion photograph, ivory and muted blue-green palette |
| Casino/social UI | Rounded full-bleed panels, floating transparent navigation bar with visible content underneath, active icon highlight | Native translucent floating dock with live content underneath, a selected icon state and a central Create button. |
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
- Native sans and the bundled Google Sans and Manrope fonts are used across the interface. Native serif is used for quoted passages, guide details and EPUB reading.
- Original native vector iconography. The bundled fonts use the SIL Open Font License.

## Aretē mark

The folded A uses a violet ribbon, a blue wave and a pearl background. The in-app mark and repository SVG share the same curves. The launcher adds a safe inset for the Android mask. The system can tint it for themed icons.

The name is Aretē, with a macron on the last letter. The tagline is “A day well lived.” Welcome introduces the meaning of the name. About includes pronunciation and a replay of Aura’s introduction. The transcript is available with sound off.

## Local-time appearance

The app reads the device clock and time zone. Morning starts at 05:00, daytime at 12:00, evening at 17:00 and night at 21:00. The device time zone controls all four boundaries. The morning and daytime palettes use pale mineral colors. Evening shifts to lavender and warm highlights. Night uses a graphite background, charcoal surfaces, warm ivory text and sand accents. The clock is shown on Today, and Settings shows the active device time zone.

## Today and the navigation dock

Today uses a set of individually styled native widgets. Focus and Rhythm sit side by side where width and text size allow. The daily reading pairs a source-labelled passage with the Cape Sounion photograph. The fixed check-in stage keeps its dimensions while habits are marked. The customization screen stores widget order and visibility on the device, and tracking backups preserve them.

The background extends behind the Android status icons. The foreground content uses the system insets so that text and buttons stay clear of the status bar, screen cutout and navigation controls.

The compact dock has a translucent tint, edge and directional sheen. Mint and iris accents carry through the active destination, the check-in dial, the weekly rhythm bars and the quick-actions panel. Actual content scrolls behind it. The dock keeps no sampled image or screenshot of the page. Each destination has a centered vector icon, label and accessible selected state. The referenced interfaces informed the grouping, visual hierarchy and translucency. Their art and brands remain outside the app.

Horizontal swipes move one main destination at a time. The page follows the swipe and settles into place. Vertical scrolling, the horizontally scrollable tab rows and the 3D studio retain their own gestures. The Create panel opens in the center and can close from the close button, outside the panel, or with Android Back.

The current time marker stops pulsing when Today loses focus. Reduced motion keeps the marker and page transitions still. The OpenGL sculpture viewport is fixed at 260 dp and renders only when needed. The packaged Marcus scan uses its source Y-up orientation. User-imported scans retain the Z-up default and a manual axis control.

## Guide profiles

Profiles place the name, school and era above a mounted artwork record. Each artwork is shown in full without text across the portrait. The caption identifies the subject, date or type, photographer or collection, license and source. About, Practice and Reading group the biography, exercise and linked edition. The record identifies period photographs, ancient works, Roman copies and later works as applicable. Epictetus has a text-led profile with a visible portrait availability note.

The Marcus Aurelius image shows the documented Roman marble Ra 61 b held at Musée Saint-Raymond. It is a photograph of the same object as the bundled 3D scan. The profile opens the museum model directly. The Academy Gallery can still show a user-imported model. [Musée Saint-Raymond collection](https://villachiragan.saintraymond.toulouse.fr/en/ark:/87276/a_ra_61_b)

## Asset credits

- Manrope and Google Sans are bundled under the SIL Open Font License 1.1. [Manrope notice](app/src/main/assets/licenses/Manrope-OFL.txt) · [Google Sans notice](app/src/main/assets/licenses/google-sans.txt)

- Cape Sounion and the Temple of Poseidon, photograph by George E. Koronaios, 9 June 2018. Resized and cropped within the app. CC0 1.0. [Wikimedia Commons source](https://commons.wikimedia.org/wiki/File:Cape_Sounion_and_the_Temple_of_Poseidon_on_June_9,_2018.jpg)
- Bust of Marcus Aurelius, Ra 61 b. Musée Saint-Raymond and IMA Solutions. CC0 1.0. [Wikimedia Commons source and scan](https://commons.wikimedia.org/wiki/File:MSR-Marc_Aur%C3%A8le-Ra61b.stl)
- The source-text catalogue links to named editions, including public-domain editions from Project Gutenberg. External catalogue links require a browser connection. The app bundles its own practical exercises and clearly labels modern reflections.

## Bundled portrait photographs

- Bust of Marcus Aurelius. Roman marble, c. 170–180 CE. Musée Saint-Raymond, Ra 61 b · Photograph by Daniel Martin · [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) · Resized. [Image record](https://commons.wikimedia.org/wiki/File:MSR-ra-61-b-1-DM.jpg)
- Portrait of Socrates. Roman marble after a Greek portrait, c. 75–125 CE. Musée du Louvre, Ma 59 · Photograph by Derek Key · [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) · Resized. [Image record](https://commons.wikimedia.org/wiki/File:Socrates_statue_at_the_Louvre,_8_April_2013.jpg)
- Portrait of Plato. First-century CE Roman copy after Silanion. Capitoline Museums, MC 1377 · Photograph by Marie-Lan Nguyen / Wikimedia Commons · [CC BY 2.5](https://creativecommons.org/licenses/by/2.5/) · Resized. [Image record](https://commons.wikimedia.org/wiki/File:Plato_Silanion_Musei_Capitolini_MC1377.jpg)
- Bust of Aristotle. Roman copy after a Greek portrait attributed to Lysippos • restored bust. National Roman Museum, Palazzo Altemps, inv. 8575 · Photograph by Jastrow · Public domain · Resized. [Image record](https://commons.wikimedia.org/wiki/File:Aristotle_Altemps_Inv8575.jpg)
- Portrait of Epicurus. Second-century CE Roman marble copy after a Greek portrait. British Museum, 1873,0820.726 · Photograph by ChrisO · Public domain. [Image record](https://commons.wikimedia.org/wiki/File:Epicurus_bust.jpg)
- Seneca on the inscribed double herm. Roman marble copy, second quarter of the 3rd century CE. Berlin Antikensammlung, SK 391. Photo by Sergey Sosnovskiy ([CC BY-SA 2.0](https://creativecommons.org/licenses/by-sa/2.0/)). [Image record](https://commons.wikimedia.org/wiki/File:Seneca_(4_BCE_%E2%80%94_65_CE)._Berlin,_State_Museums._(10942369536).jpg)
- Marble bust of Zeno of Citium. Ancient marble, Farnese Collection. National Archaeological Museum of Naples, inv. 6128. Photo by Jeremy Weate, resized ([CC BY 2.0](https://creativecommons.org/licenses/by/2.0/)). [Image record](https://commons.wikimedia.org/wiki/File:Zeno_of_Citium_-_Museo_archeologico_nazionale_di_Napoli.jpg)
- Cleanthes from the title page of Seneca’s collected works. Later engraving, first published in 1605. Theodoor Galle, after Peter Paul Rubens. Public domain. [Image record](https://commons.wikimedia.org/wiki/File:Cleanthes_from_L._Annaei_Senecae_philosophi_Opera,_1605,_title_page_detail.png)
- Marble portrait head of Chrysippos. Roman marble, 1st century CE. The Metropolitan Museum of Art, Fletcher Fund, 1924 (24.243). Public domain. [Image record](https://www.metmuseum.org/art/collection/search/251787)
- Diogenes of Sinope with his lantern. Later painting, 1637. Jusepe de Ribera. Gemäldegalerie Alte Meister, Dresden (Gal.-Nr. 682). Public domain. [Image record](https://commons.wikimedia.org/wiki/File:Ribera_-_Diogenes,_Gal.-Nr._682,_1637.jpg)
- Portrait photograph of Friedrich Nietzsche. Lifetime photograph, September 1882. Gustav Adolf Schultze, Naumburg. Public domain. [Image record](https://commons.wikimedia.org/wiki/File:Nietzsche1882.jpg)
- Portrait photograph of Arthur Schopenhauer. Lifetime photograph, March 1859. Johann Schäfer. Frankfurt am Main University Library. Public domain. [Image record](https://commons.wikimedia.org/wiki/File:Arthur_Schopenhauer_by_J_Sch%C3%A4fer,_1859b.jpg)
- Laozi Riding an Ox. Later painting, Ming dynasty. Zhang Lu. National Palace Museum, Taipei. Public domain. [Image record](https://commons.wikimedia.org/wiki/File:Zhang_Lu-Laozi_Riding_an_Ox_(cropped).jpg)
- Confucius from Half Portraits of the Great Sage and Virtuous Men of Old. Later depiction attributed to the Yuan dynasty. Unknown artist. National Palace Museum, Taipei. Public domain. [Image record](https://commons.wikimedia.org/wiki/File:%E8%87%B3%E8%81%96%E5%85%88%E8%B3%A2%E5%8D%8A%E8%BA%AB%E5%83%8F_%E5%86%8A-001-%E5%AD%94%E5%AD%90.jpg)
