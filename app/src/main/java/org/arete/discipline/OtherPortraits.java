package org.arete.discipline;

/** Documented portraits and later depictions in museum and archive collections. */
final class OtherPortraits {
    private OtherPortraits() {}

    static GuidePortrait find(String id) {
        if (id == null) return null;
        return switch (id) {
            case "seneca" -> new GuidePortrait(
                    R.drawable.portrait_seneca,
                    "Seneca on the inscribed double herm",
                    "Roman marble copy, second quarter of the 3rd century CE",
                    "Berlin Antikensammlung, SK 391. Photo by Sergey Sosnovskiy (CC BY-SA 2.0).",
                    "https://commons.wikimedia.org/wiki/File:Seneca_(4_BCE_%E2%80%94_65_CE)._Berlin,_State_Museums._(10942369536).jpg");
            case "zeno" -> new GuidePortrait(
                    R.drawable.portrait_zeno,
                    "Marble bust of Zeno of Citium",
                    "Ancient marble, Farnese Collection",
                    "National Archaeological Museum of Naples, inv. 6128. Photo by Jeremy Weate, resized (CC BY 2.0).",
                    "https://commons.wikimedia.org/wiki/File:Zeno_of_Citium_-_Museo_archeologico_nazionale_di_Napoli.jpg");
            case "cleanthes" -> new GuidePortrait(
                    R.drawable.portrait_cleanthes,
                    "Cleanthes from the title page of Seneca’s collected works",
                    "Later engraving, first published in 1605",
                    "Theodoor Galle, after Peter Paul Rubens. Public domain.",
                    "https://commons.wikimedia.org/wiki/File:Cleanthes_from_L._Annaei_Senecae_philosophi_Opera,_1605,_title_page_detail.png");
            case "chrysippus" -> new GuidePortrait(
                    R.drawable.portrait_chrysippus,
                    "Marble portrait head of Chrysippos",
                    "Roman marble, 1st century CE",
                    "The Metropolitan Museum of Art, Fletcher Fund, 1924 (24.243). Public domain.",
                    "https://www.metmuseum.org/art/collection/search/251787");
            case "diogenes" -> new GuidePortrait(
                    R.drawable.portrait_diogenes,
                    "Diogenes of Sinope with his lantern",
                    "Later painting, 1637",
                    "Jusepe de Ribera. Gemäldegalerie Alte Meister, Dresden (Gal.-Nr. 682). Public domain.",
                    "https://commons.wikimedia.org/wiki/File:Ribera_-_Diogenes,_Gal.-Nr._682,_1637.jpg");
            case "nietzsche" -> new GuidePortrait(
                    R.drawable.portrait_nietzsche,
                    "Portrait photograph of Friedrich Nietzsche",
                    "Lifetime photograph, September 1882",
                    "Gustav Adolf Schultze, Naumburg. Public domain.",
                    "https://commons.wikimedia.org/wiki/File:Nietzsche1882.jpg");
            case "schopenhauer" -> new GuidePortrait(
                    R.drawable.portrait_schopenhauer,
                    "Portrait photograph of Arthur Schopenhauer",
                    "Lifetime photograph, March 1859",
                    "Johann Schäfer. Frankfurt am Main University Library. Public domain.",
                    "https://commons.wikimedia.org/wiki/File:Arthur_Schopenhauer_by_J_Sch%C3%A4fer,_1859b.jpg");
            case "laozi" -> new GuidePortrait(
                    R.drawable.portrait_laozi,
                    "Laozi Riding an Ox",
                    "Later painting, Ming dynasty",
                    "Zhang Lu. National Palace Museum, Taipei. Public domain.",
                    "https://commons.wikimedia.org/wiki/File:Zhang_Lu-Laozi_Riding_an_Ox_(cropped).jpg");
            case "confucius" -> new GuidePortrait(
                    R.drawable.portrait_confucius,
                    "Confucius from Half Portraits of the Great Sage and Virtuous Men of Old",
                    "Later depiction attributed to the Yuan dynasty",
                    "Unknown artist. National Palace Museum, Taipei. Public domain.",
                    "https://commons.wikimedia.org/wiki/File:%E8%87%B3%E8%81%96%E5%85%88%E8%B3%A2%E5%8D%8A%E8%BA%AB%E5%83%8F_%E5%86%8A-001-%E5%AD%94%E5%AD%90.jpg");
            default -> null;
        };
    }
}
