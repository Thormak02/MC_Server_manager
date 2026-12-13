package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Bauplan;
import de.freimarken.kern.Bautenverzeichnis;
import de.freimarken.kern.Baustil;
import de.freimarken.kern.Dachart;
import de.freimarken.kern.Platzhalterbau;
import de.freimarken.kern.Quader;
import de.freimarken.kern.Richtung;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Das Setzen eines Hansehauses - ohne Server, ueber den {@link Weltgriff}.
 *
 * <p>Dieselbe Bauart wie {@code WolkenaufbauTest}: Die Welt ist eine Karte, und jeder
 * gesetzte Block bleibt nachzaehlbar. Die Zahlen stehen als RECHNUNG und nicht als
 * Ergebnis.
 *
 * <p>Das Haus der Proben ist das Buergeramt der ausgelieferten Datei: elf tief, sieben
 * breit, vierzehn hoch, Tuer nach OST, Backstein mit Ziegeldach.
 */
@DisplayName("Das Setzen eines Hansehauses in Altfurt")
class AltfurtaufbauTest {

    private static String schluessel(int x, int y, int z) {
        return x + "/" + y + "/" + z;
    }

    /** Eine Welt als Karte - jeder gesetzte Block bleibt nachzaehlbar. */
    private static final class Kartengriff implements Weltgriff {

        private final Map<String, Material> gesetzt = new HashMap<>();
        private int rufe;

        @Override
        public int unten() {
            return -64;
        }

        @Override
        public int oben(int x, int z) {
            return -61;
        }

        @Override
        public Material bei(int x, int y, int z) {
            return gesetzt.getOrDefault(schluessel(x, y, z), Material.AIR);
        }

        @Override
        public void setze(int x, int y, int z, Material block) {
            rufe++;
            gesetzt.put(schluessel(x, y, z), block);
        }
    }




    /** Das Buergeramt der ausgelieferten Datei. */
    private static Platzhalterbau haus() {
        return haus(Richtung.OST, Baustil.BACKSTEIN, Dachart.ZIEGEL);
    }

    private static Platzhalterbau haus(Richtung tuer, Baustil stil, Dachart dach) {
        return new Platzhalterbau("buergeramt", new Quader(48, -61, 3, 58, -48, 9),
                tuer, stil, dach);
    }

    /** Dasselbe Haus aus einer VORLAGE - nur die steht in der Normlage und dreht sich. */
    private static Platzhalterbau vorlagenhaus() {
        return new Platzhalterbau("buergeramt", new Quader(48, -61, 3, 58, -48, 9),
                Richtung.OST, Baustil.BACKSTEIN, Dachart.ZIEGEL, "hansehaus-mittel");
    }

    private static Altfurtaufbau hand() {
        return new Altfurtaufbau(Baustoffe.abWerk());
    }

    /** Der Block, den ein Stueck in diesem Stil bekommt - aus derselben Tabelle. */
    private static Material block(Platzhalterbau bau, Bauplan.Stueck stueck) {
        return Baustoffe.abWerk().block(bau.stil(), bau.dach(), stueck);
    }












    /** Eine Mitschrift der Strukturnaht - mit einstellbarer Groesse. */
    private static final class Strukturmitschrift implements Strukturgriff {

        private final List<String> rufe = new ArrayList<>();
        private int[] masse;
        private int liefert = 1;

        /** Was {@code sichere} zurueckgibt - eine Klage oder {@code null}. */
        private String klagt;

        @Override
        public int[] groesse(String name) {
            rufe.add("groesse " + name);
            return masse;
        }

        @Override
        public int setze(String name, Quader bereich, int grad) {
            rufe.add("setze " + name + " " + bereich.alsText() + " " + grad + " Grad");
            return liefert;
        }

        @Override
        public String sichere(String name, Quader bereich) {
            // VOR dem Rueckgabewert mitgeschrieben: Sonst waere ein Ruf, der klagt, in
            // der Mitschrift unsichtbar.
            rufe.add("sichere " + name);
            return klagt;
        }
    }

    @Test
    @DisplayName("Gibt es eine Datei, GEWINNT sie - und wird gedreht gesetzt")
    void dateiGewinnt() {
        // DER GANZE SINN DIESER FASSUNG [23.11.2026]: Der gerechnete Bauplan erzeugt neun
        // gleichfoermige Haeuser; ein von Hand gebautes Haus sieht aus wie ein Haus. Der
        // Rechenweg ist seitdem der RUECKFALL.
        Strukturmitschrift strukturen = new Strukturmitschrift();
        // Eine VORLAGE steht in der Normlage: ungedreht 7 breit, 14 hoch, 11 tief - nach
        // 90 Grad passt das genau in den Quader 11x14x7.
        strukturen.masse = new int[]{7, 14, 11};
        strukturen.liefert = 7 * 14 * 11;

        Altfurtaufbau.Ergebnis ergebnis = hand().baue(vorlagenhaus(), strukturen);

        assertEquals(Altfurtaufbau.Weg.STRUKTUR, ergebnis.weg());
        assertEquals(7 * 14 * 11, ergebnis.bloecke());
        assertNull(ergebnis.klage());
        assertEquals(List.of("groesse hansehaus-mittel",
                        "setze hansehaus-mittel 48/-61/3 bis 58/-48/9 90 Grad"),
                strukturen.rufe,
                "der Name der VORLAGE, nicht der des Baus - und gedreht");
    }

    @Test
    @DisplayName("Die EIGENE Datei gewinnt auch - aber UNGEDREHT")
    void eigeneDateiUngedreht() {
        // AM LAUFENDEN SERVER GESEHEN [23.11.2026]: Eine mit /freimarken altfurt sichern
        // geschriebene Datei ist der Quader selbst, in der Lage, in der er in der Welt
        // steht. Wurde sie trotzdem gedreht, war sie 7x14x11 statt 11x14x7 und passte
        // nicht mehr in ihren EIGENEN Quader - vier von neun Haeusern wurden gerechnet,
        // obwohl ihre Datei dalag.
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = new int[]{11, 14, 7};   // genau der Quader
        strukturen.liefert = 11 * 14 * 7;

        Altfurtaufbau.Ergebnis ergebnis = hand().baue(haus(), strukturen);

        assertEquals(Altfurtaufbau.Weg.STRUKTUR, ergebnis.weg());
        assertNull(ergebnis.klage());
        assertEquals(List.of("groesse buergeramt",
                        "setze buergeramt 48/-61/3 bis 58/-48/9 0 Grad"),
                strukturen.rufe,
                "der Name des Baus - und NULL Grad, obwohl die Tuer nach OST zeigt");
    }





    @Test
    @DisplayName("43f-n1 Steht der Bau schon, sagt die Hand es - am SOCKEL der Wandecke")
    void stehtSchon() {
        // Gefragt wird die Sockelecke ueber dem Boden und nicht der Boden: Altfurt ist
        // eine Ebene, dort liegt auf Bodenhoehe ueberall schon etwas.
        Platzhalterbau bau = haus();
        Kartengriff welt = new Kartengriff();
        Altfurtaufbau hand = hand();

        assertFalse(hand.stehtSchon(bau, welt), "auf unberuehrter Ebene steht nichts");
        welt.setze(48, -61, 3, block(bau, Bauplan.Stueck.SOCKEL));
        assertFalse(hand.stehtSchon(bau, welt),
                "ein Block auf Bodenhoehe ist kein Haus - in einer Ebene liegt er ueberall");
        welt.setze(48, -60, 3, block(bau, Bauplan.Stueck.SOCKEL));
        assertTrue(hand.stehtSchon(bau, welt), "die Sockelecke steht - der Bau steht");
    }

    @Test
    @DisplayName("43f-n2 Ohne Datei setzt die Hand NICHTS - der gerechnete Rueckfall ist"
            + " gestrichen, und die Klage sagt es")
    void ohneDateiNichts() {
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = null;

        Altfurtaufbau.Ergebnis ergebnis = hand().baue(haus(), strukturen);

        assertEquals(Altfurtaufbau.Weg.NICHTS, ergebnis.weg());
        assertEquals(0, ergebnis.bloecke());
        assertNotNull(ergebnis.klage());
        assertTrue(ergebnis.klage().contains("keine Datei buergeramt"), ergebnis.klage());
        assertEquals(List.of("groesse buergeramt"), strukturen.rufe,
                "ohne Datei wird nichts gesetzt");
    }

    @Test
    @DisplayName("43f-n3 Eine Datei, die nicht passt, wird NICHT gesetzt - und beklagt")
    void dateiPasstNicht() {
        // Ein Haus, das ueber seinen Quader hinausragt, steht in der Nachbarwand oder im
        // Ankunftsweg - und genau dagegen ist jeder Quader geprueft.
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = new int[]{11, 14, 7};   // nach 90 Grad 7x14x11 - zu tief

        Altfurtaufbau.Ergebnis ergebnis = hand().baue(vorlagenhaus(), strukturen);

        assertEquals(Altfurtaufbau.Weg.NICHTS, ergebnis.weg());
        assertEquals(0, ergebnis.bloecke());
        assertNotNull(ergebnis.klage());
        assertTrue(ergebnis.klage().contains("90 Grad"), ergebnis.klage());
        assertTrue(ergebnis.klage().contains("Nichts gesetzt"), ergebnis.klage());
        assertEquals(List.of("groesse hansehaus-mittel"), strukturen.rufe,
                "setze darf gar nicht erst gerufen werden");
    }

    @Test
    @DisplayName("43f-n4 Laesst sich die Datei nicht setzen, steht NICHTS - und die Klage"
            + " sagt es")
    void dateiLaesstSichNichtSetzen() {
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = new int[]{11, 14, 7};   // genau der eigene Quader
        strukturen.liefert = 0;                    // die Naht meldet: nichts gesetzt

        Altfurtaufbau.Ergebnis ergebnis = hand().baue(haus(), strukturen);

        assertEquals(Altfurtaufbau.Weg.NICHTS, ergebnis.weg());
        assertEquals(0, ergebnis.bloecke());
        assertNotNull(ergebnis.klage());
        assertTrue(ergebnis.klage().contains("liess sich nicht setzen"), ergebnis.klage());
    }

    @Test
    @DisplayName("43f-n5 Ohne Baustoffe, ohne Bau oder ohne Strukturgriff wirft die Hand")
    void ohneAllesWirft() {
        assertThrows(IllegalArgumentException.class, () -> new Altfurtaufbau(null));
        assertThrows(IllegalArgumentException.class,
                () -> hand().baue(null, new Strukturmitschrift()));
        assertThrows(IllegalArgumentException.class, () -> hand().baue(haus(), null));
        assertThrows(IllegalArgumentException.class,
                () -> hand().stehtSchon(null, new Kartengriff()));
    }

    /** Zwei Bauten - das Buergeramt und das Zunfthaus daneben. */
    private static Bautenverzeichnis zweiBauten() {
        return Bautenverzeichnis.ausBauten(List.of(haus(),
                new Platzhalterbau("zunfthaus", new Quader(48, -61, 13, 58, -48, 19),
                        Richtung.OST, Baustil.FACHWERK, Dachart.ZIEGEL)));
    }

    @Test
    @DisplayName("Sichern schreibt jeden Quader, der noch keine Datei hat")
    void sichernSchreibtAlle() {
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = null;

        Altfurtaufbau.Sicherung raus = hand().sichere(zweiBauten(), strukturen, null,
                false);

        assertEquals(List.of("buergeramt", "zunfthaus"), raus.gesichert());
        assertEquals(List.of(), raus.schonDa());
        assertEquals(List.of(), raus.klagen());
        assertNull(raus.unbekannt());
        assertEquals(List.of("groesse buergeramt", "sichere buergeramt",
                        "groesse zunfthaus", "sichere zunfthaus"),
                strukturen.rufe,
                "erst fragen, ob schon eine Datei da ist, dann schreiben");
    }

    @Test
    @DisplayName("Eine vorhandene Datei wird OHNE Bestaetigung nicht ueberschrieben")
    void vorhandeneDateiBleibt() {
        // DER EINZIGE SCHRITT, DEN NICHTS HEILT: Ein gerechnetes Haus kann jederzeit neu
        // gerechnet werden; eine von Hand gebaute Datei ist nach dem Ueberschreiben weg.
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = new int[]{7, 14, 11};

        Altfurtaufbau.Sicherung raus = hand().sichere(zweiBauten(), strukturen, null,
                false);

        assertEquals(List.of(), raus.gesichert());
        assertEquals(List.of("buergeramt", "zunfthaus"), raus.schonDa());
        assertFalse(strukturen.rufe.contains("sichere buergeramt"),
                "geschrieben werden darf nichts: " + strukturen.rufe);
        assertEquals(List.of("groesse buergeramt", "groesse zunfthaus"), strukturen.rufe);
    }

    @Test
    @DisplayName("Mit Bestaetigung wird ueberschrieben - und nicht erst gefragt")
    void bestaetigtUeberschreibt() {
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = new int[]{7, 14, 11};

        Altfurtaufbau.Sicherung raus = hand().sichere(zweiBauten(), strukturen,
                "buergeramt", true);

        assertEquals(List.of("buergeramt"), raus.gesichert(), "nur der genannte Bau");
        assertEquals(List.of(), raus.schonDa());
        assertEquals(List.of("sichere buergeramt"), strukturen.rufe,
                "wer bestaetigt hat, braucht die Frage nach der Datei nicht mehr");
    }

    @Test
    @DisplayName("Ein unbekannter Name tut NICHTS und sagt es")
    void unbekannterNameSagtEs() {
        // Ein Tippfehler, der nichts tut und nichts sagt, sieht aus wie ein stummer
        // Fehlschlag - und der Betreiber sucht den Fehler bei seiner Welt.
        Strukturmitschrift strukturen = new Strukturmitschrift();

        Altfurtaufbau.Sicherung raus = hand().sichere(zweiBauten(), strukturen,
                "zunfhaus", false);

        assertEquals("zunfhaus", raus.unbekannt());
        assertEquals(List.of(), raus.gesichert());
        assertEquals(List.of(), strukturen.rufe, "angefasst wird nichts");
    }

    @Test
    @DisplayName("Ein Name mit Grossbuchstaben und Leerzeichen findet seinen Bau")
    void nameWirdGeputzt() {
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = null;

        Altfurtaufbau.Sicherung raus = hand().sichere(zweiBauten(), strukturen,
                "  Zunfthaus ", false);

        assertEquals(List.of("zunfthaus"), raus.gesichert());
        assertNull(raus.unbekannt());
    }

    @Test
    @DisplayName("Was sich nicht schreiben laesst, kommt als Klage zurueck")
    void klageKommtDurch() {
        Strukturmitschrift strukturen = new Strukturmitschrift();
        strukturen.masse = null;
        strukturen.klagt = "kein Platz auf der Platte";

        Altfurtaufbau.Sicherung raus = hand().sichere(zweiBauten(), strukturen, null,
                false);

        assertEquals(List.of(), raus.gesichert(), "gesichert ist nur, was auch ankam");
        assertEquals(List.of("kein Platz auf der Platte", "kein Platz auf der Platte"),
                raus.klagen());
    }

    @Test
    @DisplayName("Sichern ohne Verzeichnis oder ohne Naht ist ein Programmfehler")
    void sichernWirft() {
        assertThrows(IllegalArgumentException.class,
                () -> hand().sichere(null, new Strukturmitschrift(), null, false));
        assertThrows(IllegalArgumentException.class,
                () -> hand().sichere(zweiBauten(), null, null, false));
    }





















}
