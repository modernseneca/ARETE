package org.arete.discipline;

/** Identified ancient portraits in museum collections, sourced through Wikimedia Commons. */
final class AncientPortraits {
    private AncientPortraits() {}

    static GuidePortrait find(String id) {
        if (id == null) return null;
        return switch (id) {
            case "marcus" -> new GuidePortrait(
                    R.drawable.portrait_marcus,
                    "Bust of Marcus Aurelius",
                    "Roman marble, c. 170–180 CE",
                    "Musée Saint-Raymond, Ra 61 b · Photograph by Daniel Martin · CC BY-SA 4.0 · Resized",
                    "https://commons.wikimedia.org/wiki/File:MSR-ra-61-b-1-DM.jpg");
            case "socrates" -> new GuidePortrait(
                    R.drawable.portrait_socrates,
                    "Portrait of Socrates",
                    "Roman marble after a Greek portrait, c. 75–125 CE",
                    "Musée du Louvre, Ma 59 · Photograph by Derek Key · CC BY 2.0 · Resized",
                    "https://commons.wikimedia.org/wiki/File:Socrates_statue_at_the_Louvre,_8_April_2013.jpg");
            case "plato" -> new GuidePortrait(
                    R.drawable.portrait_plato,
                    "Portrait of Plato",
                    "First-century CE Roman copy after Silanion",
                    "Capitoline Museums, MC 1377 · Photograph by Marie-Lan Nguyen / Wikimedia Commons · CC BY 2.5 · Resized",
                    "https://commons.wikimedia.org/wiki/File:Plato_Silanion_Musei_Capitolini_MC1377.jpg");
            case "aristotle" -> new GuidePortrait(
                    R.drawable.portrait_aristotle,
                    "Bust of Aristotle",
                    "Roman copy after a Greek portrait attributed to Lysippos • restored bust",
                    "National Roman Museum, Palazzo Altemps, inv. 8575 · Photograph by Jastrow · Public domain · Resized",
                    "https://commons.wikimedia.org/wiki/File:Aristotle_Altemps_Inv8575.jpg");
            case "epicurus" -> new GuidePortrait(
                    R.drawable.portrait_epicurus,
                    "Portrait of Epicurus",
                    "Second-century CE Roman marble copy after a Greek portrait",
                    "British Museum, 1873,0820.726 · Photograph by ChrisO · Public domain",
                    "https://commons.wikimedia.org/wiki/File:Epicurus_bust.jpg");
            default -> null;
        };
    }
}
