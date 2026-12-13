package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Mietende baut die Kistenshops ab [I42, Nutzerentscheid 12.12.2026] - die Anschlusstafel.
 *
 * <p>Die Regel steht in {@code Shopabbau}, der Anschluss an die Ladenmiete in
 * {@link Ladenshops}. Ohne Aufruf aus jedem Mietende waere sie gruen geprueft und im
 * Spiel wirkungslos. Beide Richtungen: Jedes bekannte Mietende ruft den Abbau VOR dem
 * Loeschen des Vertrags, und es gibt keinen Weg, der einen Ladenvertrag loescht und hier
 * nicht steht.
 */
class ShopabbauTafelTest {

    /** .../freimarken/paper/src/main/java/de/freimarken/paper -> .../freimarken */
    private static Path wurzel() {
        Path ordner = Quellen.ordner();
        assertTrue(ordner != null, "Quellordner nicht gefunden");
        Path wurzel = ordner;
        for (int schritt = 0; schritt < 7; schritt++) {
            wurzel = wurzel.getParent();
        }
        return wurzel;
    }

    private static String ohneKommentare(String relativ) throws Exception {
        Path datei = wurzel().resolve(relativ).normalize();
        assertTrue(Files.isRegularFile(datei), "fehlt: " + datei);
        return Quellen.ohneKommentare(Quellen.text(datei));
    }

    private static void vorDem(String text, String erst, String dann, String wo) {
        int a = text.indexOf(erst);
        int b = text.indexOf(dann);
        assertTrue(a >= 0, wo + ": fehlt " + erst);
        assertTrue(b >= 0, wo + ": fehlt " + dann);
        assertTrue(a < b, wo + ": " + erst + " muss VOR " + dann + " stehen");
    }

    @Test
    @DisplayName("42i-8: Jedes Mietende baut die Shops ab, vor dem Vertrag und der Truhe")
    void jedesMietendeBautAb() throws Exception {
        String lauf = ohneKommentare("paper/src/main/java/de/freimarken/paper/Mietlauf.java");
        String beenden = lauf.substring(lauf.indexOf("private Posten beenden("));
        vorDem(beenden, "shops.raeume(vertrag.einheit())", "truhe.lese(vertrag.einheit())",
                "Mietlauf.beenden");
        vorDem(beenden, "shops.raeume(vertrag.einheit())", "ablage.loesche(vertrag.einheit())",
                "Mietlauf.beenden");
        String buch = ohneKommentare("paper/src/main/java/de/freimarken/paper/Mietbuch.java");
        String kuendigen = buch.substring(buch.indexOf("Kuendigung kuendigen(UUID wer)"));
        vorDem(kuendigen, "shops.raeume(alter.einheit())", "ablage.loesche(alter.einheit())",
                "Mietbuch.kuendigen");
        // [I42 Nacharbeit] Die Ladentruhe wird erst NACH den Shops gelesen - sonst ginge
        // eine Shopkiste als Truhe doppelt ins Fach.
        vorDem(kuendigen, "shops.raeume(alter.einheit())", "truhe.lese(alter.einheit())",
                "Mietbuch.kuendigen");
        String plugin = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreimarkenPlugin.java");
        assertTrue(plugin.contains("mietlauf.gibLadenshops(ladenshops);"),
                "der Lauf braucht den Shopabbau");
        assertTrue(plugin.contains("mietbuch.gibLadenshops(ladenshops);"),
                "die Kuendigung braucht den Shopabbau");
        String laden = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/Ladenshops.java");
        assertTrue(laden.contains("Shopabbau.baueAb("), "Ladenshops ruft die Regel");
        // [Prueferbefund I42] Bleibt ein Shop stehen, bleibt der Vertrag: Das Ergebnis
        // des Abbaus wird gelesen, nicht verworfen.
        assertTrue(laden.contains("boolean raeume(String einheit)"),
                "Ladenshops meldet, ob alles ab ist");
        assertTrue(laden.contains("return e.stehen() == 0;"),
                "ein stehengebliebener Shop ist kein Erfolg");
        assertTrue(beenden.contains("!shops.raeume(vertrag.einheit())"),
                "Mietlauf.beenden laesst den Vertrag stehen, wenn Shops bleiben");
        assertTrue(kuendigen.contains("!shops.raeume(alter.einheit())"),
                "Mietbuch.kuendigen lehnt ab, wenn Shops bleiben");
    }

    @Test
    @DisplayName("42i-16: Ladenshops ohne gelesene Shopablage meldet keinen Erfolg")
    void ohneAblageKeinErfolg() {
        de.freimarken.kern.Ladenverzeichnis verzeichnis =
                de.freimarken.kern.Ladenverzeichnis.ausEinheiten(java.util.List.of());
        Ladenshops laden = new Ladenshops(verzeichnis, "w", () -> null,
                new de.freimarken.kern.SpeicherAbholfach(),
                new de.freimarken.kern.Speicherzug(), null,
                java.time.Clock.systemUTC(),
                java.util.logging.Logger.getLogger("42i-16"));
        org.junit.jupiter.api.Assertions.assertFalse(laden.raeume("A1"), "Shops nicht gelesen: der Vertrag muss bleiben");
    }

    @Test
    @DisplayName("43b-5: Unerreichbare Shopkiste - raeume false, stehend nennt WELCHE und WO;"
            + " ein Shop draussen und ein Bundshop nie")
    void stehendNenntDieShops() {
        de.freimarken.kern.Ladeneinheit a1 = new de.freimarken.kern.Ladeneinheit("A1",
                new de.freimarken.kern.Quader(0, 70, 0, 9, 75, 9), 1, 70, 1);
        de.freimarken.kern.Ladenverzeichnis verzeichnis =
                de.freimarken.kern.Ladenverzeichnis.ausEinheiten(List.of(a1));
        de.freimarken.kern.SpeicherShops ablage = new de.freimarken.kern.SpeicherShops();
        java.util.UUID mieter = java.util.UUID.randomUUID();
        ablage.schreibe(new de.freimarken.kern.Kistenshop("w", 3, 71, 5, 4, 71, 5, mieter,
                16, 100L, 80L, new de.freimarken.kern.Warenprobe("Stein", "x"),
                java.util.Set.of()));
        ablage.schreibe(new de.freimarken.kern.Kistenshop("w", 20, 71, 5, 21, 71, 5, mieter,
                16, 100L, 80L, new de.freimarken.kern.Warenprobe("Stein", "x"),
                java.util.Set.of()));
        ablage.schreibe(new de.freimarken.kern.Kistenshop("w", 6, 71, 5, 7, 71, 5, null,
                16, 100L, 80L, new de.freimarken.kern.Warenprobe("Stein", "x"),
                java.util.Set.of()));
        de.freimarken.kern.Shopabbau.Welt keineKiste = new de.freimarken.kern.Shopabbau.Welt() {
            @Override
            public de.freimarken.kern.Shopabbau.Kiste kiste(String w, int x, int y, int z) {
                return null;
            }

            @Override
            public void schildWeg(String w, int x, int y, int z) {
            }
        };
        Ladenshops laden = new Ladenshops(verzeichnis, "w", () -> ablage,
                new de.freimarken.kern.SpeicherAbholfach(),
                new de.freimarken.kern.Speicherzug(), keineKiste,
                java.time.Clock.systemUTC(), java.util.logging.Logger.getLogger("43b-5"));
        org.junit.jupiter.api.Assertions.assertFalse(laden.raeume("A1"));
        assertEquals("3/71/5", Ladenshops.orte(laden.stehend("A1")));
        assertEquals("", Ladenshops.orte(laden.stehend("gibt-es-nicht")),
                "unbekannte Einheit: leer - dann die allgemeine Stoerungsmeldung");
    }

    @Test
    @DisplayName("42i-9: Nur Mietlauf und Mietbuch loeschen Ladenvertraege")
    void keinWegOhneAbbau() throws Exception {
        TreeSet<String> gefunden = new TreeSet<>();
        for (String modul : List.of("core", "paper", "daten")) {
            Path quelle = wurzel().resolve(modul).resolve("src/main/java");
            if (!Files.isDirectory(quelle)) {
                continue;
            }
            try (Stream<Path> dateien = Files.walk(quelle)) {
                for (Path d : dateien.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String t = Quellen.ohneKommentare(Quellen.text(d));
                    if (t.contains("Mietablage") && t.contains(".loesche(")
                            && !t.contains("implements Mietablage")) {
                        gefunden.add(d.getFileName().toString());
                    }
                }
            }
        }
        assertEquals(new TreeSet<>(List.of("Mietbuch.java", "Mietlauf.java")), gefunden,
                "ein neuer Weg loescht Ladenvertraege - er muss Ladenshops.raeume rufen und"
                        + " hier eingetragen werden");
    }

    @Test
    @DisplayName("42i-n8 (zu 42i-9): Jeder Wegfall eines Grundes baut vorher ab")
    void jederWegfallBautAb() throws Exception {
        // [I42 Nacharbeit] Beide Richtungen wie 42i-9: Jede Datei, die Grund loescht
        // (BesitzLager oder Grundstuecksablage, .entfernen), steht hier - und jede ruft
        // den Abbau vor dem Loeschen und liest sein Ergebnis.
        TreeSet<String> gefunden = new TreeSet<>();
        for (String modul : List.of("core", "paper", "daten")) {
            Path quelle = wurzel().resolve(modul).resolve("src/main/java");
            if (!Files.isDirectory(quelle)) {
                continue;
            }
            try (Stream<Path> dateien = Files.walk(quelle)) {
                for (Path d : dateien.filter(p -> p.toString().endsWith(".java")).toList()) {
                    String t = Quellen.ohneKommentare(Quellen.text(d));
                    if ((t.contains("BesitzLager") || t.contains("Grundstuecksablage"))
                            && t.contains(".entfernen(")
                            && !t.contains("implements BesitzLager")
                            && !t.contains("implements Grundstuecksablage")) {
                        gefunden.add(d.getFileName().toString());
                    }
                }
            }
        }
        assertEquals(new TreeSet<>(List.of("Besitzbuch.java", "Freistadtbuch.java",
                        "Grundstuecksbuch.java")), gefunden,
                "ein neuer Weg loescht Grund - er muss shopabbau.raeume rufen und hier"
                        + " eingetragen werden");
        String kern = "core/src/main/java/de/freimarken/kern/";
        String stadt = ohneKommentare(kern + "Freistadtbuch.java");
        String beende = stadt.substring(stadt.indexOf("private Endeentscheid beende("));
        vorDem(beende, "fremdesGrundstueckIn(stadt)", "!shopabbau.raeume(stadtgebiet(stadt)",
                "Freistadtbuch.beende");
        vorDem(beende, "!shopabbau.raeume(stadtgebiet(stadt)",
                "zug.fuehreAus(() -> beendeImZug(stadt))", "Freistadtbuch.beende");
        assertTrue(stadt.indexOf("return beende(stadt.get());")
                        != stadt.lastIndexOf("return beende(stadt.get());"),
                "gibAuf und raeume enden beide ueber beende");
        String grund = ohneKommentare(kern + "Grundstuecksbuch.java");
        String loese = grund.substring(grund.indexOf("public Entscheid loeseAuf("));
        vorDem(loese, "!eines.gehoert(spieler)", "!shopabbau.raeume(", "Grundstuecksbuch");
        vorDem(loese, "!shopabbau.raeume(", "ablage.entfernen(eines.id())",
                "Grundstuecksbuch.loeseAuf");
        String besitz = ohneKommentare(kern + "Besitzbuch.java");
        String aufgeben = besitz.substring(besitz.indexOf("public Entscheid aufgeben("));
        vorDem(aufgeben, "!shopabbau.raeume(", "lager.entfernen(parzelle.id())",
                "Besitzbuch.aufgeben");
        assertTrue(besitz.contains("return aufgeben(welt, eigentuemer, weltX, weltZ);"),
                "betreiberFreigeben laeuft ueber aufgeben");
        String plugin = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreimarkenPlugin.java");
        // Seit B43 Nacharbeit das Exemplar selbst (Anschluss mit stehend), keine
        // Methodenreferenz mehr.
        for (String zeile : List.of("freistadtbuch.gibShopabbau(ladenshops);",
                "grundstuecksbuch.gibShopabbau(ladenshops);",
                "this.buch.gibShopabbau(ladenshops);",
                "mietbuch.gibAbholfach(abholablage);")) {
            assertTrue(plugin.contains(zeile), "das Plugin verdrahtet: " + zeile);
        }
        String laden = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/Ladenshops.java");
        String kernweg = laden.substring(
                laden.indexOf("boolean raeume(Shopabbau.Raum raum, String herkunft)"));
        assertTrue(kernweg.contains("Shopabbau.baueAb(")
                && kernweg.contains("return e.stehen() == 0;"),
                "der Anschluss ruft die Regel und meldet stehengebliebene Shops");
    }

    @Test
    @DisplayName("42i-12: Beide Besitzwechsel reichen die Folge im Spiel weiter")
    void besitzwechselMitFolge() throws Exception {
        String plugin = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreimarkenPlugin.java");
        assertTrue(plugin.contains(".mitShopfolge(shopfolge)"),
                "Grundstueckskauf: FreistadtBefehle braucht die Folge");
        assertTrue(plugin.contains("Betreiberbesitz.uebertrage(buch, shopablage, shopfolge,"),
                "Parzelle von Hand: Betreiberbesitz braucht die Folge");
        assertTrue(plugin.contains("registerEvents(shopfolge, this)"),
                "das Nachziehen beim Chunkladen braucht die Anmeldung");
        vorDem(plugin, "shopfolge = new Shopfolge(", ".mitShopfolge(shopfolge)",
                "FreimarkenPlugin");
        String freistadt = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/FreistadtBefehle.java");
        assertTrue(freistadt.contains("verkaeufer, kaeufer.getUniqueId(), shopfolge)"),
                "kaufe reicht die Folge an shopsFolgen");
        String besitz = ohneKommentare(
                "paper/src/main/java/de/freimarken/paper/Betreiberbesitz.java");
        assertTrue(besitz.contains("alterBesitzer,\n                            anWen, folge)")
                || besitz.replaceAll("\\s+", " ").contains("alterBesitzer, anWen, folge)"),
                "Betreiberbesitz reicht die Folge an die Regel");
    }
}
