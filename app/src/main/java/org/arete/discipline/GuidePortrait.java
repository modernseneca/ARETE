package org.arete.discipline;

/** The bundled image and the documentary record for the depicted guide. */
final class GuidePortrait {
    final int image;
    final String title;
    final String dating;
    final String credit;
    final String url;

    GuidePortrait(int image, String title, String dating, String credit, String url) {
        this.image = image;
        this.title = title;
        this.dating = dating;
        this.credit = credit;
        this.url = url;
    }

    static GuidePortrait find(String guide) {
        GuidePortrait ancient = AncientPortraits.find(guide);
        return ancient != null ? ancient : OtherPortraits.find(guide);
    }
}
