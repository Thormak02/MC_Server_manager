package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.freimarken.kern.Absteckbuch;
import de.freimarken.kern.Art;
import de.freimarken.kern.Buchungsgrund;
import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Freistadtwerte;
import de.freimarken.kern.Grundstuecksbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtfeldplan;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import java.time.Instant;
import de.freimarken.kern.Tat;
import java.util.List;
import java.util.Set;
import java.util.logging.Logger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@code /freistadt} GETIPPT - vom Wort bis zur Buchung.
 *
 * <p>Dieselbe Bauart wie {@link LadenBefehlTest}: ein echter Brigadier-Baum, ein
 * Spielerstellvertreter, und geprueft wird, was der Spieler liest und was im Buch steht.
 *
 * <p><b>Die tragende Probe ist {@link #ohneBestaetigenWirdNichtGegruendet()}:</b> Die
 * Rueckfrage steht allein im Befehlsbaum und in keiner Naht - nur ein getippter Befehl
 * kann sehen, dass die erste Stufe wirklich nichts tut.
 */
@DisplayName("/freistadt getippt")
class FreistadtBefehlTest {

    private static final String WELT = "freimarken:freistaedte";

    private static final long PREIS = Freistadtwerte.VORGABE_GRUENDUNGSPREIS;

    private static final java.time.Clock UHR = java.time.Clock.fixed(
            Instant.parse("2026-11-11T12:00:00Z"), java.time.ZoneOffset.UTC);

    private SpeicherKasse kasse;
    private SpeicherLager lager;
    private SpeicherGrundstuecke grundstuecke;
    private Absteckbuch absteckbuch;
    private Spielerprobe anna;

    /** Die Kasse der STAEDTE - ohne Startguthaben, siehe {@code vorher()}. */
    private SpeicherKasse staedtekasse;

    private Stadtkasse stadtkasse;

    /**
     * Die Kosmetik der Staedte - je Probe frisch, und wie die Staedtekasse EINMAL je Probe:
     * Jeder probe()-Aufruf baut das Buch neu, der Schmuck muss dazwischen liegen bleiben.
     */
    private de.freimarken.kern.Kosmetikablage kosmetik;

    /**
     * Die Kasse, die Buch und Befehle bekommen - ab Werk {@link #kasse} selbst. Eine Probe,
     * die das Auszahlen werfen lassen will, setzt einen Stellvertreter davor.
     */
    private de.freimarken.kern.Kasse kasseImBuch;

    /**
     * Das Lager, das das Freistadtbuch bekommt - ab Werk {@link #lager} selbst. Eine Probe,
     * die das Entfernen werfen lassen will, setzt einen Stellvertreter davor.
     */
    private de.freimarken.kern.BesitzLager lagerImBuch;

    /** Der Zug, den das Freistadtbuch bekommt. */
    private de.freimarken.kern.Zug zugImBuch;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.keineWeltenMehr();
        // Die Anwesenden auch [Teil C3]: Der Kauf schickt dem VERKAEUFER etwas,
        // und dafuer fragt der Zweig den Server, wer online ist. Blieben sie
        // stehen, haenge eine Probe am Erfolg der Probe vor ihr.
        Serverprobe.niemandMehrDa();
        kasse = new SpeicherKasse(1_000_000L, UHR);
        kasseImBuch = kasse;
        // DIE STAEDTEKASSE EINMAL JE PROBE und nicht je probe()-Aufruf [Teil E1]:
        // Jeder Aufruf baut Buch und Befehle neu, aber das GELD muss dazwischen
        // liegen bleiben. Mit einer Kasse im Aufruf waere jede Kassenprobe gruen,
        // solange sie "leer" erwartet - und blind gegen alles andere.
        //
        // Ohne Startguthaben, sonst wirft Stadtkasse schon im Konstruktor.
        staedtekasse = new SpeicherKasse(0L, UHR);
        stadtkasse = new Stadtkasse(staedtekasse);
        kosmetik = new SpeicherKosmetik();
        lager = new SpeicherLager();
        lagerImBuch = lager;
        grundstuecke = new SpeicherGrundstuecke();
        zugImBuch = new Speicherzug();
        absteckbuch = new Absteckbuch();
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_GRUNDSTUECK,
                FreistadtBefehle.RECHT_KAUFEN,
                FreistadtBefehle.RECHT_RECHTE,
                FreistadtBefehle.RECHT_KASSE)
                .inWelt(Serverprobe.welt(WELT));
    }

    private Befehlsprobe probe() {
        return probe(new Wirtschaftsstand(Wirtschaftswerte.VORGABE), WELT);
    }

    private Befehlsprobe probe(Wirtschaftsstand stand, String weltschluessel) {
        Freistadtbuch buch = new Freistadtbuch(Feldgrenze.freistaedte(), lagerImBuch,
                kasseImBuch, stadtkasse,
                Warpverzeichnis.ausWelten(List.of("kornmark", "freistaedte")), stand,
                kosmetik, zugImBuch);
        // Das Grundstuecksbuch und die Absteckung kommen mit [Teil C2]. Beide hier
        // aus derselben Geometrie wie das Freistadtbuch - zwei waeren zwei Rechnungen
        // darueber, wo ein Feld liegt.
        var befehle = new FreistadtBefehle(buch, kasseImBuch,
                Sprachprobe.spracheAusDemJar(),
                weltschluessel, () -> stand.werte().freistaedte().hoechstzahl(),
                () -> stand.werte().rangWerbung(),
                new Grundstuecksbuch(Feldgrenze.freistaedte(), lager, grundstuecke,
                        kasse, stadtkasse, stand, zugImBuch),
                absteckbuch, () -> java.time.ZoneId.of("Europe/Berlin"),
                Logger.getLogger("FreistadtBefehlTest"));
        return new Befehlsprobe(List.of(befehle.freistadt()));
    }

    /** Was Anna gelesen hat, als Bild. */
    private List<String> gelesen() {
        return anna.chatBild();
    }

    private long gebucht(Buchungsgrund grund) {
        return gebuchtFuer(anna, grund);
    }

    /**
     * Dieselbe Summe fuer einen ANDEREN Spieler [Teil C3].
     *
     * <p>Gebraucht, seit zwei Spieler miteinander handeln: Derselbe Vorgang steht bei
     * beiden im Buch, und bei jedem mit einem anderen Grund und einem anderen
     * Vorzeichen.
     */
    private long gebuchtFuer(Spielerprobe wer, Buchungsgrund grund) {
        return kasse.summeSeit(wer.kennung(), Instant.EPOCH, grund);
    }

    // --------------------------------------------------------------------- Liste

    @Test
    @DisplayName("/freistadt zeigt ab Werk, dass es noch keine Stadt gibt")
    void leereListe() throws CommandSyntaxException {
        probe().tippe("freistadt", anna);

        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("Freistaedte"), gelesen().get(0));
        assertTrue(gelesen().get(1).contains("noch keine Freistadt"), gelesen().get(1));
    }

    @Test
    @DisplayName("/freistadt und /freistadt liste tun DASSELBE")
    void nackterBefehlUndListeSindGleich() throws CommandSyntaxException {
        probe().tippe("freistadt", anna);
        List<String> ohne = List.copyOf(gelesen());

        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT).inWelt(Serverprobe.welt(WELT));
        probe().tippe("freistadt liste", bert);

        assertEquals(ohne, bert.chatBild());
    }

    @Test
    @DisplayName("Eine gegruendete Stadt steht in der Liste, mit Besitzer und Feld")
    void gegruendeteStadtStehtInDerListe() throws CommandSyntaxException {
        probe().tippe("freistadt gruenden neustadt bestaetigen", anna);
        anna.vergessen();

        probe().tippe("freistadt", anna);

        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(1).contains("neustadt"), gelesen().get(1));
        // Die FELDNUMMER, nicht der Name: Ein Stellvertreter ist kein OfflinePlayer des
        // Servers, also nennt Spielername hier die ersten acht Zeichen der Kennung.
        assertTrue(gelesen().get(1).contains("Feld "), gelesen().get(1));
    }

    // ------------------------------------------------------------------ Gruenden

    @Test
    @DisplayName("DIE HOECHSTZAHL KOMMT AUS DEM RECHT - nicht aus der config.yml allein")
    void hoechstzahlKommtAusDemRecht() throws CommandSyntaxException {
        // DER RIEGEL VON TEIL H [20.11.2026]. Die config.yml erlaubt eine Stadt, und die
        // Absage sagte schon immer "so viele, wie dein RANG erlaubt" - gelesen wurde
        // aber allein die Zahl aus der Datei. Eine Zusage ohne Bau, und zwar eine, die
        // niemandem auffaellt: Solange jeder dieselbe Zahl hat, sieht sie richtig aus.
        //
        // Im Buch ist davon nichts zu sehen: Dort kommt die Zahl von aussen herein. Nur
        // ein getippter Befehl zeigt, ob der Zweig sie aus den Rechten holt.
        probe().tippe("freistadt gruenden eins bestaetigen", anna);
        anna.vergessen();
        probe().tippe("freistadt gruenden zwei bestaetigen", anna);

        assertEquals(1, lager.besitzIn(WELT, Art.FREISTADT).size(),
                "ohne Recht bleibt es bei der einen: " + gelesen());
        assertTrue(gelesen().get(0).contains("wie dein Rang erlaubt"), gelesen().get(0));
        // UND DARUNTER DIE WERBEZEILE aus hinweise.rang-werbung [Teil H]: Die Absage ist
        // die Nachricht, diese Zeile ist das Angebot. Geprueft wird die REIHENFOLGE -
        // ein Angebot vor der Absage liest sich wie eine Zusage.
        assertEquals(2, gelesen().size(),
                "Absage und Werbezeile, keine mehr und keine weniger: " + gelesen());
        assertEquals("&#e3c57e" + Wirtschaftswerte.VORGABE_RANG_WERBUNG, gelesen().get(1),
                "unter der Absage gehoert hinweise.rang-werbung: " + gelesen());

        Spielerprobe reich = new Spielerprobe("Reich", Spielerprobe.kennungAus(7),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                "freimarken.freistaedte.2").inWelt(Serverprobe.welt(WELT));
        probe().tippe("freistadt gruenden drei bestaetigen", reich);
        probe().tippe("freistadt gruenden vier bestaetigen", reich);

        assertEquals(3, lager.besitzIn(WELT, Art.FREISTADT).size(),
                "mit freimarken.freistaedte.2 geht die zweite durch: "
                        + reich.chatBild());
    }

    @Test
    @DisplayName("Ohne bestaetigen wird NICHT gegruendet - nur gefragt")
    void ohneBestaetigenWirdNichtGegruendet() throws CommandSyntaxException {
        probe().tippe("freistadt gruenden neustadt", anna);

        // ZWEI Zeilen: die Zahl und der Weg zum Bestaetigen. Eine Rueckfrage ohne den
        // Befehl, der sie beantwortet, waere eine Sackgasse.
        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("400.000"), gelesen().get(0));
        assertTrue(gelesen().get(1).contains("bestaetigen"), gelesen().get(1));
        assertEquals(1_000_000L, kasse.guthaben(anna.kennung()),
                "die Rueckfrage kostet nichts");
        assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty(), "und gegruendet ist nichts");
    }

    @Test
    @DisplayName("Mit bestaetigen entsteht die Stadt, und das Geld ist gebucht")
    void mitBestaetigenEntstehtDieStadt() throws CommandSyntaxException {
        probe().tippe("freistadt gruenden neustadt bestaetigen", anna);

        // DREI Zeilen seit Teil E3: die Meldung, der Warp und der Hinweis auf die
        // Auflage. Ohne die zweite stuende der frischgebackene Besitzer vor seiner
        // Stadt und wuesste nicht, wie er hineinkommt; ohne die dritte wartet er auf
        // Besucher, die abgewiesen werden, und sucht den Fehler im Programm.
        assertEquals(3, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("neustadt"), gelesen().get(0));
        assertTrue(gelesen().get(1).contains("/warp freistadt neustadt"), gelesen().get(1));
        // BEIDE WIRKUNGEN, seit Teil E3b: Die dritte Zeile nennt den Teleporter UND
        // das Ladenrecht. Stuende dort nur eine, baute die Gruenderin ihren ersten
        // Shop und suchte den Fehler im Programm.
        assertTrue(gelesen().get(2).contains("kommen keine Fremden"),
                gelesen().get(2));
        assertTrue(gelesen().get(2).contains("keine Laeden"),
                "und die ZUSAGE bleibt dabei wahr: Der Besitzer darf immer hinein -"
                        + " nur Fremde brauchen die erfuellte Auflage: "
                        + gelesen().get(2));

        assertEquals(1, lager.besitzIn(WELT, Art.FREISTADT).size());
        assertEquals(1_000_000L - PREIS, kasse.guthaben(anna.kennung()));
        // Negativ im Buch, weil es eine AUSGABE ist - darum auf die Summe gefragt und
        // nicht auf ein Vorzeichen.
        assertEquals(-PREIS, gebucht(Buchungsgrund.FREISTADT_GEGRUENDET));
    }

    @Test
    @DisplayName("Ein vertippter Name kostet nichts - die Absage kommt erst beim Bestaetigen")
    void vertippterNameKostetNichts() throws CommandSyntaxException {
        probe().tippe("freistadt gruenden neu-stadt-mit-einem-sehr-viel-zu-langen-namen"
                + " bestaetigen", anna);

        assertEquals(1, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("3 bis 32"), gelesen().get(0));
        assertEquals(1_000_000L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("Die Absage nennt die Hoechstzahl, die WIRKLICH gilt")
    void absageNenntDieGeltendeZahl() throws CommandSyntaxException {
        // Beim GEBRAUCH gefragt und nicht kopiert: Ein Neuladen muss die Zahl erreichen.
        // Darum traegt die Absage die Zahl aus dem Stand und nicht die der Vorgabe.
        Wirtschaftsstand stand = new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                .mitFreistaedten(Freistadtwerte.VORGABE.mitHoechstzahl(2)));
        probe(stand, WELT).tippe("freistadt gruenden eins bestaetigen", anna);
        probe(stand, WELT).tippe("freistadt gruenden zwei bestaetigen", anna);
        anna.vergessen();

        probe(stand, WELT).tippe("freistadt gruenden drei bestaetigen", anna);

        assertTrue(gelesen().get(0).contains("(2)"), gelesen().get(0));
        assertEquals(2, lager.besitzIn(WELT, Art.FREISTADT).size());
    }

    @Test
    @DisplayName("Ohne Recht zum Gruenden gibt es den Zweig nicht")
    void ohneRechtKeinZweig() {
        Spielerprobe gast = new Spielerprobe("Gast", Spielerprobe.kennungAus(9),
                FreistadtBefehle.RECHT).inWelt(Serverprobe.welt(WELT));

        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("freistadt gruenden neustadt bestaetigen", gast));
        assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty());
    }

    @Test
    @DisplayName("Die Konsole gruendet nicht - sie hat kein Konto")
    void konsoleGruendetNicht() throws CommandSyntaxException {
        probe().tippeAufDerKonsole("freistadt gruenden neustadt bestaetigen");

        assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty());
        assertTrue(gelesen().isEmpty());
    }

    @Test
    @DisplayName("Ohne Freistaedtewelt sagt JEDER Zweig es - statt nichts zu tun")
    void ohneWeltSagtJederZweigEs() throws CommandSyntaxException {
        Befehlsprobe ohneWelt = probe(new Wirtschaftsstand(Wirtschaftswerte.VORGABE), "");

        ohneWelt.tippe("freistadt", anna);
        assertEquals(1, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("Welt der Freistaedte fehlt"),
                gelesen().get(0));

        anna.vergessen();
        ohneWelt.tippe("freistadt gruenden neustadt", anna);
        assertTrue(gelesen().get(0).contains("Welt der Freistaedte fehlt"),
                gelesen().get(0));

        anna.vergessen();
        ohneWelt.tippe("freistadt gruenden neustadt bestaetigen", anna);
        assertTrue(gelesen().get(0).contains("Welt der Freistaedte fehlt"),
                gelesen().get(0));
        assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty());
        assertEquals(1_000_000L, kasse.guthaben(anna.kennung()));
    }

    @Test
    @DisplayName("Laesst sich der Schmuck einer beendeten Stadt nicht raeumen, steht der FEHLERTYP im Protokoll - beim Aufgeben UND beim Raeumen")
    void schmuckfehlerImProtokoll() throws CommandSyntaxException {
        // Der Kern faengt den Fehler, damit das Geld danach ankommt, und gibt ihn im
        // Entscheid heraus - geschrieben wird er hier. Beide Wege zum Ende muessen es tun.
        // Ein NoClassDefFoundError ist die ausgetauschte Jar und darf nicht wie eine
        // Netzstoerung aussehen. Die letzte Runde ist die Gegenrichtung: ohne Wurf keine
        // Warnung.
        String[][] wege = {
                {"freistadt aufgeben bestaetigen", "wirft"},
                {"freistadt raeumen annastadt bestaetigen", "wirft"},
                {"freistadt aufgeben bestaetigen", "still"}};
        for (String[] weg : wege) {
            vorher();
            anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                    FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                    FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_RAEUMEN)
                    .inWelt(Serverprobe.welt(WELT));
            de.freimarken.kern.Kosmetikattrappe attrappe =
                    new de.freimarken.kern.Kosmetikattrappe();
            kosmetik = attrappe;
            Parzelle stadt = annastadtMitAnnaDarin();
            if (weg[1].equals("wirft")) {
                attrappe.wirft(de.freimarken.kern.Kosmetikattrappe.Methode.BEENDE_STADT,
                        new NoClassDefFoundError("Probe"));
            }
            List<java.util.logging.LogRecord> zeilen = new java.util.ArrayList<>();
            java.util.logging.Handler faenger = new java.util.logging.Handler() {
                @Override
                public void publish(java.util.logging.LogRecord satz) {
                    zeilen.add(satz);
                }

                @Override
                public void flush() {
                }

                @Override
                public void close() {
                }
            };
            Logger protokoll = Logger.getLogger("FreistadtBefehlTest");
            protokoll.addHandler(faenger);
            long guthabenVorher = kasse.guthaben(anna.kennung());
            try {
                probe().tippe(weg[0], anna);
            } finally {
                protokoll.removeHandler(faenger);
            }

            assertEquals(List.of("beendeStadt " + stadt.kasse()), attrappe.schreibzugriffe(),
                    "geraeumt werden sollte - sonst prueft diese Probe nichts: " + weg[0]);
            assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty(), "die Stadt ist weg");
            assertEquals(guthabenVorher + PREIS / 2, kasse.guthaben(anna.kennung()),
                    "und die Erstattung kam an - " + weg[0]);
            List<String> warnungen = zeilen.stream()
                    .filter(satz -> satz.getLevel() == java.util.logging.Level.WARNING)
                    .map(java.util.logging.LogRecord::getMessage).toList();
            if (weg[1].equals("still")) {
                assertEquals(List.of(), warnungen, "ohne Wurf keine Warnung");
                continue;
            }
            assertEquals(1, warnungen.size(), weg[0] + ": " + warnungen);
            assertTrue(warnungen.get(0).contains("NoClassDefFoundError: Probe"),
                    "der Fehlertyp: " + warnungen.get(0));
            assertTrue(warnungen.get(0).contains("annastadt"), warnungen.get(0));
            assertTrue(warnungen.get(0).contains(stadt.kasse().toString()),
                    "die Kasse, damit es von Hand zu raeumen ist: " + warnungen.get(0));
        }
    }

    /** Diese Ablage antwortet nicht mehr, sobald die Probe scharf ist. */
    private static <T> T stummWenn(boolean[] scharf, Class<T> vertrag, T echte) {
        return vertrag.cast(java.lang.reflect.Proxy.newProxyInstance(vertrag.getClassLoader(),
                new Class<?>[] {vertrag}, (sicht, methode, werte) -> {
                    if (scharf[0]) {
                        throw new IllegalStateException("Die Datenbank antwortet nicht");
                    }
                    try {
                        return methode.invoke(echte, werte);
                    } catch (java.lang.reflect.InvocationTargetException fehler) {
                        throw fehler.getCause();
                    }
                }));
    }

    /** Tippt den Befehl und gibt zurueck, was dabei ins Serverprotokoll ging. */
    private List<String> protokollVon(String befehl) throws CommandSyntaxException {
        List<String> zeilen = new java.util.ArrayList<>();
        java.util.logging.Handler faenger = new java.util.logging.Handler() {
            @Override
            public void publish(java.util.logging.LogRecord satz) {
                zeilen.add(satz.getLevel() + " " + satz.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        Logger protokoll = Logger.getLogger("FreistadtBefehlTest");
        protokoll.addHandler(faenger);
        try {
            probe().tippe(befehl, anna);
        } finally {
            protokoll.removeHandler(faenger);
        }
        return zeilen;
    }

    /**
     * Eine Tat, die nicht durchging.
     *
     * @param lage  "stumm" (die Besitzablage antwortet nicht), "kasse" (die Stadtkasse
     *              antwortet nicht), "schritt" (der erste Schreibschritt wirft) oder
     *              "ungewiss" (das Festschreiben)
     * @param satz  was der Spieler liest
     * @param zeile die eine Zeile im Protokoll; {@code <kasse>} und {@code <anna>} werden ersetzt
     */
    private record Panne(String befehl, String lage, FreistadtSatz satz, String zeile) {
    }

    @Test
    @DisplayName("Geht Gruenden, Ende oder Abheben nicht durch, liest der Spieler den Satz dazu, und EINE Protokollzeile sagt, was gilt - WARNING: nichts geschehen, SEVERE: ungewiss und wo man nachsieht")
    void panneImProtokoll() throws CommandSyntaxException {
        String aufgeben = "freistadt aufgeben";
        String raeumen = "freistadt raeumen annastadt";
        String gruenden = "freistadt gruenden neustadt bestaetigen";
        String abheben = "freistadt kasse abheben 7000";
        String stumm = "IllegalStateException: Die Datenbank antwortet nicht.";
        String schritt = "NoClassDefFoundError: Probe.";
        String nicht = " ist nicht beendet, es ist nichts geschehen - ";
        String stadt = "WARNING Freistadt annastadt (Kasse <kasse>)" + nicht;
        String endeUngewiss = "SEVERE Freistadt annastadt (Kasse <kasse>): Ungewiss, ob sie"
                + " beendet ist - IllegalStateException: Probe. Steht in der Tabelle parzellen"
                + " noch eine Zeile mit kasse = '<kasse>', ist nichts geschehen; sonst ist sie"
                + " beendet und ausgezahlt, und hoechstens ihr Schmuck liegt noch in"
                + " kosmetik_besitz. Von Hand ist nichts auszugleichen.";
        for (Panne panne : List.of(
                new Panne(aufgeben + " bestaetigen", "schritt", FreistadtSatz.AUFGABE_GING_NICHT,
                        stadt + schritt),
                new Panne(raeumen + " bestaetigen", "schritt", FreistadtSatz.AUFGABE_GING_NICHT,
                        stadt + schritt),
                new Panne(aufgeben + " bestaetigen", "ungewiss", FreistadtSatz.AUFGABE_UNGEWISS,
                        endeUngewiss),
                new Panne(raeumen + " bestaetigen", "ungewiss", FreistadtSatz.AUFGABE_UNGEWISS,
                        endeUngewiss),
                // Die zwei Rueckfragen lesen nur - derselbe Satz und dieselbe Zeile. Das Team
                // hat den Namen getippt, der Besitzer steht in der Stadt.
                new Panne(aufgeben, "stumm", FreistadtSatz.AUFGABE_GING_NICHT,
                        "WARNING Freistadt ? (Kasse ?)" + nicht + stumm),
                new Panne(raeumen, "stumm", FreistadtSatz.AUFGABE_GING_NICHT,
                        "WARNING Freistadt annastadt (Kasse ?)" + nicht + stumm),
                new Panne(aufgeben, "kasse", FreistadtSatz.AUFGABE_GING_NICHT, stadt + stumm),
                new Panne(raeumen, "kasse", FreistadtSatz.AUFGABE_GING_NICHT, stadt + stumm),
                new Panne(gruenden, "stumm", FreistadtSatz.GESTOERT, "WARNING Freistadt neustadt"
                        + " (Gruender <anna>) ist nicht gegruendet, es ist nichts geschehen - "
                        + stumm),
                new Panne(gruenden, "schritt", FreistadtSatz.GESTOERT, "WARNING Freistadt"
                        + " neustadt (Gruender <anna>) ist nicht gegruendet, es ist nichts"
                        + " geschehen - " + schritt),
                new Panne(gruenden, "ungewiss", FreistadtSatz.UNGEWISS, "SEVERE Freistadt"
                        + " neustadt (Gruender <anna>): Ungewiss, ob sie gegruendet ist -"
                        + " IllegalStateException: Probe. Steht in der Tabelle parzellen eine"
                        + " Zeile mit name = 'neustadt', ist sie gegruendet und bezahlt; sonst"
                        + " ist nichts geschehen. Von Hand ist nichts auszugleichen."),
                new Panne(abheben, "schritt", FreistadtSatz.GRUNDSTUECK_GESTOERT, "WARNING 7000"
                        + " Mark aus der Stadtkasse <kasse>: nicht abgehoben, es ist nichts"
                        + " geschehen - " + schritt),
                new Panne(abheben, "ungewiss", FreistadtSatz.KASSE_UNGEWISS, "SEVERE 7000 Mark"
                        + " aus der Stadtkasse <kasse>: Ungewiss, ob abgehoben wurde -"
                        + " IllegalStateException: Probe. Steht in der Tabelle buchungen bei"
                        + " spieler = '<kasse>' die Zeile stadtkasse_abgehoben von diesem"
                        + " Zeitpunkt, hat der Besitzer das Geld; sonst ist nichts geschehen. Von Hand ist nichts"
                        + " auszugleichen."),
                // Zu diesen zwei Befehlen schicken die Saetze nach einem ungewissen Ausgang.
                new Panne("freistadt", "stumm", FreistadtSatz.GRUNDSTUECK_GESTOERT,
                        "WARNING Die Liste der Freistaedte liess sich nicht lesen - " + stumm),
                new Panne("freistadt kasse", "kasse", FreistadtSatz.GRUNDSTUECK_GESTOERT,
                        "WARNING Eine Stadtkasse liess sich nicht lesen - " + stumm))) {
            vorher();
            anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                    FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                    FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_RAEUMEN,
                    FreistadtBefehle.RECHT_KASSE, "freimarken.freistaedte.2")
                    .inWelt(Serverprobe.welt(WELT));
            boolean[] ablageStumm = {false};
            boolean[] kasseStumm = {false};
            de.freimarken.kern.Zugattrappe zug =
                    new de.freimarken.kern.Zugattrappe(new Speicherzug());
            zugImBuch = zug;
            lagerImBuch = zug.um(de.freimarken.kern.BesitzLager.class, "lager", stummWenn(
                    ablageStumm, de.freimarken.kern.BesitzLager.class, lager));
            kasseImBuch = zug.um(de.freimarken.kern.Kasse.class, "kasse", kasse);
            stadtkasse = new Stadtkasse(zug.um(de.freimarken.kern.Kasse.class, "stadtkasse",
                    stummWenn(kasseStumm, de.freimarken.kern.Kasse.class, staedtekasse)));
            Parzelle annastadt = annastadtMitAnnaDarin();
            stadtkasse.einzahlen(annastadt, 7_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
            kasse.gutschreiben(anna.kennung(), PREIS, Buchungsgrund.TAGESBONUS);
            zug.neu();
            switch (panne.lage()) {
                case "stumm" -> ablageStumm[0] = true;
                case "kasse" -> kasseStumm[0] = true;
                case "schritt" -> zug.wirftNach(1, new NoClassDefFoundError("Probe"));
                default -> zug.wirdUngewiss();
            }

            List<String> zeilen = protokollVon(panne.befehl());

            String wo = panne.befehl() + " / " + panne.lage();
            assertEquals(List.of(panne.zeile()
                    .replace("<kasse>", annastadt.kasse().toString())
                    .replace("<anna>", anna.kennung().toString())), zeilen, wo);
            assertEquals(Sprachprobe.spracheAusDemJar().bau(panne.satz(), 1L, Einsatz.keine())
                    .stream().map(Sprachprobe::bild).toList(), gelesen(), wo);
        }
    }

    @Test
    @DisplayName("Ein gelungenes Ende schreibt EINE INFO-Zeile mit Kasse, Besitzer und beiden Betraegen")
    void endeImProtokoll() throws CommandSyntaxException {
        anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1), FreistadtBefehle.RECHT,
                FreistadtBefehle.RECHT_GRUENDEN, FreistadtBefehle.RECHT_AUFGEBEN)
                .inWelt(Serverprobe.welt(WELT));
        Parzelle stadt = annastadtMitAnnaDarin();
        stadtkasse.einzahlen(stadt, 7_000L, Buchungsgrund.STADTKASSE_GEBUEHR);

        assertEquals(List.of("INFO Freistadt annastadt (Kasse " + stadt.kasse() + ") ist beendet"
                        + " und ausgezahlt - Erstattung " + PREIS / 2 + " Mark"
                        + " (FREISTADT_AUFGEGEBEN), Kassengeld 7000 Mark (STADTKASSE_AUSGEZAHLT)"
                        + " an den Besitzer " + anna.kennung() + "."),
                protokollVon("freistadt aufgeben bestaetigen"));
    }

    // ------------------------------------------- Die Grundstuecke [Teil C2]

    /**
     * Anna in ihre eigene Stadt setzen und das Feld merken.
     *
     * <p>Gegruendet wird ueber den BEFEHL, nicht am Lager vorbei: Nur so laeuft
     * dieselbe Kette wie im Spiel, und ein Grundstueck haengt wirklich an der Stadt,
     * die der Befehl angelegt hat.
     */
    private Parzelle annastadtMitAnnaDarin() throws CommandSyntaxException {
        probe().tippe("freistadt gruenden annastadt bestaetigen", anna);
        anna.vergessen();
        Parzelle stadt = lager.besitzIn(WELT, Art.FREISTADT).get(0);
        stellDich(anna, stadt, 0, 0);
        return stadt;
    }

    /** Den Spieler auf die Zelle (zx|zz) INNERHALB dieses Feldes stellen. */
    private void stellDich(Spielerprobe wer, Parzelle stadt, int zelleImFeldX,
                           int zelleImFeldZ) {
        Stadtfeldplan plan = Stadtfeldplan.freistaedte();
        wer.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT),
                plan.zellenAnfang(plan.ersteZelle(stadt.x()) + zelleImFeldX) + 3, 64,
                plan.zellenAnfang(plan.ersteZelle(stadt.z()) + zelleImFeldZ) + 3));
    }

    @Test
    @DisplayName("Zwei Ecken, anlegen - und das Grundstueck steht")
    void zweiEckenUndAnlegen() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();

        probe().tippe("freistadt grundstueck ecke", anna);
        assertEquals(1, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("Ecke 1"), gelesen().get(0));
        anna.vergessen();

        stellDich(anna, stadt, 2, 1);
        probe().tippe("freistadt grundstueck ecke", anna);
        // ZWEI Zeilen: die Ecke und die Vorschau. Die Groesse SCHON JETZT - wer sieht,
        // dass sein Zuschnitt zu gross ist, legt ihn nicht erst an.
        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(1).contains("6 Zellen"), gelesen().get(1));
        anna.vergessen();

        probe().tippe("freistadt grundstueck anlegen", anna);
        assertTrue(gelesen().get(0).contains("zugeschnitten"), gelesen().get(0));
        assertEquals(1, grundstuecke.inStadt(stadt.id()).size());
        assertEquals(6, grundstuecke.inStadt(stadt.id()).get(0).flaeche().zellen());
    }

    @Test
    @DisplayName("Anlegen ohne Ecken sagt, wie es geht")
    void anlegenOhneEcken() throws CommandSyntaxException {
        annastadtMitAnnaDarin();

        probe().tippe("freistadt grundstueck anlegen", anna);

        // ZWEI Zeilen: die Absage und der Weg. Eine Absage ohne Ausweg ist eine
        // Sackgasse.
        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("nichts abgesteckt"), gelesen().get(0));
        assertTrue(gelesen().get(1).contains("grundstueck ecke"), gelesen().get(1));
    }

    @Test
    @DisplayName("Anlegen mit EINER Ecke sagt, dass die zweite fehlt")
    void anlegenMitEinerEcke() throws CommandSyntaxException {
        annastadtMitAnnaDarin();
        probe().tippe("freistadt grundstueck ecke", anna);
        anna.vergessen();

        probe().tippe("freistadt grundstueck anlegen", anna);

        assertTrue(gelesen().get(0).contains("zweite Ecke"), gelesen().get(0));
    }

    @Test
    @DisplayName("Nach dem Anlegen sind die Ecken WEG")
    void eckenSindDanachWeg() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        probe().tippe("freistadt grundstueck ecke", anna);
        stellDich(anna, stadt, 1, 1);
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck anlegen", anna);
        anna.vergessen();

        // Blieben die Ecken stehen, versuchte dieses anlegen DASSELBE Grundstueck noch
        // einmal - und die Absage "hier liegt schon ein Grundstueck" waere die eigene.
        probe().tippe("freistadt grundstueck anlegen", anna);

        assertTrue(gelesen().get(0).contains("nichts abgesteckt"), gelesen().get(0));
        assertEquals(1, grundstuecke.inStadt(stadt.id()).size());
    }

    @Test
    @DisplayName("Die DRITTE Ecke beginnt neu - und sagt es")
    void dritteEckeBeginntNeu() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        probe().tippe("freistadt grundstueck ecke", anna);
        stellDich(anna, stadt, 1, 1);
        probe().tippe("freistadt grundstueck ecke", anna);
        anna.vergessen();

        stellDich(anna, stadt, 5, 5);
        probe().tippe("freistadt grundstueck ecke", anna);

        assertTrue(gelesen().get(0).contains("Neue Absteckung"), gelesen().get(0));
        assertTrue(gelesen().get(0).contains("vorige ist weg"), gelesen().get(0));
        // Und jetzt fehlt wieder die zweite.
        anna.vergessen();
        probe().tippe("freistadt grundstueck anlegen", anna);
        assertTrue(gelesen().get(0).contains("zweite Ecke"), gelesen().get(0));
    }

    @Test
    @DisplayName("In einer FREMDEN Stadt wird nicht zugeschnitten")
    void nichtInFremderStadt() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUNDSTUECK)
                .inWelt(Serverprobe.welt(WELT));
        stellDich(bert, stadt, 0, 0);
        probe().tippe("freistadt grundstueck ecke", bert);
        stellDich(bert, stadt, 1, 1);
        probe().tippe("freistadt grundstueck ecke", bert);
        bert.vergessen();

        probe().tippe("freistadt grundstueck anlegen", bert);

        assertTrue(bert.chatBild().get(0).contains("nicht deine Stadt"),
                bert.chatBild().get(0));
        assertTrue(grundstuecke.inStadt(stadt.id()).isEmpty());
    }

    @Test
    @DisplayName("Aufloesen geht nur dem Besitzer - und gibt die Flaeche zurueck")
    void aufloesenNurDemBesitzer() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck anlegen", anna);
        anna.vergessen();

        probe().tippe("freistadt grundstueck aufloesen", anna);

        assertTrue(gelesen().get(0).contains("aufgeloest"), gelesen().get(0));
        assertTrue(gelesen().get(0).contains("wieder der Stadt"), gelesen().get(0));
        assertTrue(grundstuecke.inStadt(stadt.id()).isEmpty());
    }

    @Test
    @DisplayName("Wo nichts liegt, ist nichts aufzuloesen")
    void nichtsAufzuloesen() throws CommandSyntaxException {
        annastadtMitAnnaDarin();

        probe().tippe("freistadt grundstueck aufloesen", anna);

        assertTrue(gelesen().get(0).contains("kein Grundstueck"), gelesen().get(0));
    }

    @Test
    @DisplayName("Die Liste nennt die Grundstuecke der Stadt, in der man STEHT")
    void listeNenntDieStadtUnterDenFuessen() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck anlegen", anna);
        anna.vergessen();

        probe().tippe("freistadt grundstueck", anna);

        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("annastadt"), gelesen().get(0));
        assertTrue(gelesen().get(1).contains("1 Zelle"), gelesen().get(1));
        assertEquals(1, grundstuecke.inStadt(stadt.id()).size());
    }

    @Test
    @DisplayName("Die Liste auf einem FREIEN Feld sagt, dass dort keine Stadt steht")
    void listeOhneStadt() throws CommandSyntaxException {
        anna.inWelt(Serverprobe.welt(WELT));
        Stadtfeldplan plan = Stadtfeldplan.freistaedte();
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT),
                plan.feldMitte(5), 64, plan.feldMitte(5)));

        probe().tippe("freistadt grundstueck", anna);

        assertTrue(gelesen().get(0).contains("keine Stadt"), gelesen().get(0));
    }

    @Test
    @DisplayName("Ohne das Recht gibt es den ganzen Grundstueckszweig nicht")
    void ohneGrundstuecksrechtKeinZweig() throws CommandSyntaxException {
        annastadtMitAnnaDarin();
        Spielerprobe ohne = new Spielerprobe("Ohne", Spielerprobe.kennungAus(8),
                FreistadtBefehle.RECHT).inWelt(Serverprobe.welt(WELT));

        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("freistadt grundstueck", ohne));
        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("freistadt grundstueck ecke", ohne));
    }

    @Test
    @DisplayName("Die Konsole steckt nichts ab - sie steht nirgends")
    void konsoleStecktNichtsAb() throws CommandSyntaxException {
        annastadtMitAnnaDarin();

        probe().tippeAufDerKonsole("freistadt grundstueck ecke");
        probe().tippeAufDerKonsole("freistadt grundstueck anlegen");

        assertEquals(0, absteckbuch.absteckende(),
                "eine Absteckung ohne Ort waere eine Marke im Nichts");
    }

    // ------------------------------------- Angebot und Verkauf [Teil C3]

    /** Der Preis, zu dem in diesen Proben gehandelt wird. */
    private static final long ANGEBOTSPREIS = 1_500L;

    /**
     * Annastadt, ein Grundstueck darin, und Anna steht darauf.
     *
     * <p>Angelegt ueber die BEFEHLE und nicht an der Ablage vorbei - wie
     * {@link #annastadtMitAnnaDarin}: Nur so haengt das Grundstueck wirklich an der
     * Stadt, die der Befehl angelegt hat, und nur so ist der Zuschnitt derselbe, den
     * ein Spieler bekaeme.
     *
     * @return die Stadt, damit die Probe Mitspieler hineinstellen kann
     */
    private Parzelle annastadtMitEinemGrundstueck() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck anlegen", anna);
        anna.vergessen();
        return stadt;
    }

    /**
     * Bert - angemeldet, mit Namen und mit dem Recht zu kaufen.
     *
     * <p><b>Angemeldet und nicht nur gebaut:</b> Der Kauf schickt dem Verkaeufer eine
     * Zeile, und der Zweig findet ihn nur ueber {@code Server.getPlayer}. Ohne die
     * Anmeldung blieben die Namen in beiden Saetzen acht Zeichen einer Kennung - und
     * die Probe prueefte den Platzhalter statt der Zusage.
     */
    private Spielerprobe bert() {
        // RECHT_KASSE AUCH FUER BERT, und das ist die Lehre aus Teil D: Das Recht
        // steht in der plugin.yml auf default: true, im Spiel hat es also jeder. Ohne
        // es hier pruefte die Probe "aus fremder Kasse nehmen" das RECHTEGATTER statt
        // der Besitzfrage - und sie waere gruen, auch wenn jeder aus jeder Kasse
        // nehmen duerfte.
        Spielerprobe bert = new Spielerprobe("Bert", Spielerprobe.kennungAus(2),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUNDSTUECK,
                FreistadtBefehle.RECHT_KAUFEN, FreistadtBefehle.RECHT_RECHTE,
                FreistadtBefehle.RECHT_KASSE)
                .inWelt(Serverprobe.welt(WELT));
        Serverprobe.anmelden(bert, "Bert");
        Serverprobe.anmelden(anna, "Anna");
        return bert;
    }

    /** Derselbe Stand mit einer Verkaufsgebuehr - fuer die Gebuehrprobe. */
    private Wirtschaftsstand mitGebuehr(int prozent) {
        Freistadtwerte werte = Wirtschaftswerte.VORGABE.freistaedte();
        return new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitFreistaedten(
                werte.mitVerkaufsgebuehr(prozent)));
    }

    /**
     * DAS ABNAHMEKRITERIUM aus Plan 15 - ein Spieler verkauft einem anderen Land.
     *
     * <p>Der erste Handel dieses Projekts, bei dem das Geld nicht beim Bund landet.
     * Darum prueft diese Probe ALLE FUENF Folgen und nicht nur den Satz im Chat:
     * beide Meldungen, den Besitzerwechsel, beide Kontostaende, beide Buchungsgruende
     * und das verschwundene Angebot. Jede einzelne davon kann allein falsch sein -
     * ein Kauf, der bucht, aber nicht uebertraegt, sieht im Chat genauso aus.
     */
    @Test
    @DisplayName("Anna bietet, Bert kauft - Geld und Grundstueck wechseln die Seite")
    void einSpielerVerkauftEinemAnderen() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        assertTrue(gelesen().get(0).contains("Zum Verkauf gestellt"), gelesen().get(0));
        assertTrue(gelesen().get(0).contains("1.500 Mark"), gelesen().get(0));
        // Der Weg zum Kauf steht dabei: Sonst muesste Anna ihren Kunden erklaeren, wie
        // es geht.
        assertTrue(gelesen().get(1).contains("grundstueck kaufen"), gelesen().get(1));
        anna.vergessen();

        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        long annaVorher = kasse.guthaben(anna.kennung());

        probe().tippe("freistadt grundstueck kaufen", bert);

        // 1. Was BERT liest - mit Annas Namen.
        assertTrue(bert.chatBild().get(0).contains("Gekauft!"),
                bert.chatBild().toString());
        assertTrue(bert.chatBild().get(0).contains("Anna"), bert.chatBild().get(0));
        assertTrue(bert.chatBild().get(0).contains("1.500 Mark"),
                bert.chatBild().get(0));
        // 2. Was ANNA liest - mit Berts Namen. Ohne diese Zeile erfuehre ein
        // Verkaeufer nur aus /mark verlauf, dass sein Land weg ist.
        assertEquals(1, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("Verkauft!"), gelesen().get(0));
        assertTrue(gelesen().get(0).contains("Bert"), gelesen().get(0));
        // 3. Der BESITZERWECHSEL - das Zweite, was dieses Projekt noch nie hatte.
        assertEquals(bert.kennung(),
                grundstuecke.inStadt(stadt.id()).get(0).eigentuemer());
        // 4. Beide Kontostaende. Ohne Gebuehr bekommt Anna genau, was Bert zahlt.
        assertEquals(1_000_000L - ANGEBOTSPREIS, kasse.guthaben(bert.kennung()));
        assertEquals(annaVorher + ANGEBOTSPREIS, kasse.guthaben(anna.kennung()));
        // 5. Beide Buchungsgruende, und jeder mit seinem Vorzeichen: Eine Ausgabe
        // steht negativ im Buch. Mit demselben Grund auf beiden Seiten koennte
        // keiner von beiden seinen Stand nachrechnen.
        assertEquals(-ANGEBOTSPREIS,
                gebuchtFuer(bert, Buchungsgrund.GRUNDSTUECK_GEKAUFT));
        assertEquals(ANGEBOTSPREIS, gebucht(Buchungsgrund.GRUNDSTUECK_VERKAUFT));
        // 6. Und es liegt nicht mehr aus - ein zweiter Kaeufer findet nichts.
        assertTrue(grundstuecke.angebote(WELT).isEmpty());
    }

    @Test
    @DisplayName("Ist ungewiss, ob der Kauf gilt, liest der Kaeufer, wo er nachsieht - und der Verkaeufer nichts")
    void kaufUngewiss() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        anna.vergessen();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        de.freimarken.kern.Zugattrappe zug =
                new de.freimarken.kern.Zugattrappe(new Speicherzug());
        zug.wirdUngewiss();
        zugImBuch = zug;

        probe().tippe("freistadt grundstueck kaufen", bert);

        assertTrue(bert.chatBild().getFirst().contains("/mark verlauf"),
                bert.chatBild().toString());
        assertEquals(List.of(), gelesen());
    }

    /**
     * Die Gebuehr trifft den, der das Geld BEKOMMT.
     *
     * <p>Wie bei den Kistenshops und nie als Aufschlag auf den Preis: Was im Angebot
     * steht, ist was der Kaeufer zahlt. Bert zahlt darum dieselben 1.500, und Anna
     * bekommt 1.425.
     */
    @Test
    @DisplayName("Die Marktgebuehr nimmt dem VERKAEUFER, nicht dem Kaeufer")
    void gebuehrTrifftDenVerkaeufer() throws CommandSyntaxException {
        Wirtschaftsstand mitFuenf = mitGebuehr(5);
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe(mitFuenf, WELT).tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS,
                anna);
        anna.vergessen();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        long annaVorher = kasse.guthaben(anna.kennung());

        probe(mitFuenf, WELT).tippe("freistadt grundstueck kaufen", bert);

        long gebuehr = de.freimarken.kern.Shopregel.gebuehrAuf(ANGEBOTSPREIS, 5);
        assertEquals(1_000_000L - ANGEBOTSPREIS, kasse.guthaben(bert.kennung()),
                "der Kaeufer zahlt den Preis aus dem Angebot und keinen Aufschlag");
        assertEquals(annaVorher + ANGEBOTSPREIS - gebuehr,
                kasse.guthaben(anna.kennung()));
        assertEquals(-gebuehr, gebucht(Buchungsgrund.GRUNDSTUECK_GEBUEHR));
        // ZWEI Zeilen fuer Anna: der Erloes und die Gebuehr darunter. Die zweite
        // nennt BEIDES - den Betrag und den Satz, aus dem er kommt.
        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(1).contains("75 Mark"), gelesen().get(1));
        assertTrue(gelesen().get(1).contains("5 Prozent"), gelesen().get(1));
    }

    /**
     * Bei 0 Prozent faellt die Gebuehrzeile ganz weg.
     *
     * <p>Nicht dasselbe wie die Probe darueber: Dort steht ein Satz ueber 0, hier
     * steht die VORGABE. Eine Zeile "Abzueglich 0 Mark Marktgebuehr" waere eine
     * Zeile ueber eine Geldbewegung, die nicht stattgefunden hat.
     */
    @Test
    @DisplayName("Ohne Gebuehrsatz liest der Verkaeufer KEINE Gebuehrzeile")
    void ohneGebuehrKeineZeile() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        anna.vergessen();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);

        probe().tippe("freistadt grundstueck kaufen", bert);

        assertEquals(1, gelesen().size(), gelesen().toString());
        assertEquals(0L, gebucht(Buchungsgrund.GRUNDSTUECK_GEBUEHR),
                "wo keine Gebuehr faellt, steht auch keine Zeile im Buch");
    }

    /**
     * Ein GESCHENK liest sich wie ein Geschenk und nicht wie ein Kauf fuer null.
     *
     * <p>Der Fall des Stadtbesitzers, der Buerger anwirbt. Die Sprache unterscheidet
     * ihn, weil "fuer 0 Mark gekauft" sich wie ein Fehler liest - und weil ein
     * Geschenk etwas anderes IST.
     */
    @Test
    @DisplayName("Preis 0 ist ein Geschenk - eigene Saetze, kein Geld im Buch")
    void preisNullIstEinGeschenk() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten 0", anna);
        assertTrue(gelesen().get(0).contains("Zu verschenken"), gelesen().get(0));
        anna.vergessen();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        long annaVorher = kasse.guthaben(anna.kennung());

        probe().tippe("freistadt grundstueck kaufen", bert);

        assertTrue(bert.chatBild().get(0).contains("Bekommen!"),
                bert.chatBild().toString());
        assertTrue(bert.chatBild().get(0).contains("geschenkt von"),
                bert.chatBild().get(0));
        assertTrue(gelesen().get(0).contains("Uebergeben!"), gelesen().get(0));
        assertEquals(bert.kennung(),
                grundstuecke.inStadt(stadt.id()).get(0).eigentuemer());
        // KEIN Geld - und darum auch keine Zeile im Buch. Eine Buchung ueber 0 waere
        // ein Eintrag ohne Vorgang.
        assertEquals(1_000_000L, kasse.guthaben(bert.kennung()));
        assertEquals(annaVorher, kasse.guthaben(anna.kennung()));
        assertEquals(0L, gebucht(Buchungsgrund.GRUNDSTUECK_VERKAUFT));
    }

    @Test
    @DisplayName("Ein zurueckgezogenes Angebot ist nicht mehr zu kaufen")
    void zurueckgezogenIstNichtZuKaufen() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        anna.vergessen();

        probe().tippe("freistadt grundstueck zurueckziehen", anna);
        assertTrue(gelesen().get(0).contains("zurueckgezogen"), gelesen().get(0));
        assertTrue(grundstuecke.angebote(WELT).isEmpty());

        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        probe().tippe("freistadt grundstueck kaufen", bert);

        assertTrue(bert.chatBild().get(0).contains("nicht zum Verkauf"),
                bert.chatBild().toString());
        assertEquals(anna.kennung(),
                grundstuecke.inStadt(stadt.id()).get(0).eigentuemer());
        assertEquals(1_000_000L, kasse.guthaben(bert.kennung()));
    }

    @Test
    @DisplayName("Am eigenen Grundstueck kauft niemand - und es bleibt im Angebot")
    void amEigenenWirdNichtGekauft() throws CommandSyntaxException {
        annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        anna.vergessen();

        probe().tippe("freistadt grundstueck kaufen", anna);

        assertTrue(gelesen().get(0).contains("dein eigenes Grundstueck"),
                gelesen().get(0));
        // Der Ausweg steht dabei, und er ist der richtige: zurueckziehen, nicht kaufen.
        assertTrue(gelesen().get(1).contains("zurueckziehen"), gelesen().get(1));
        assertEquals(1, grundstuecke.angebote(WELT).size(),
                "eine Absage darf das Angebot nicht abraeumen");
        assertEquals(1_000_000L - PREIS, kasse.guthaben(anna.kennung()));
    }

    /**
     * Zu wenig Geld - und die Absage nennt BEIDE Zahlen.
     *
     * <p>Ohne den Fehlbetrag muesste der Spieler rechnen. Beide tragen die Einheit,
     * seit jeder Betrag dieses Zweigs aus {@code waehrung.betrag} kommt.
     */
    @Test
    @DisplayName("Wem das Geld fehlt, dem sagt die Absage wie viel")
    void zuWenigGeldNenntBeideZahlen() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        // Der Preis liegt UEBER dem Startguthaben - so braucht die Probe keinen
        // Buchungsgrund, um einen Stand herzustellen. Ein Konto kleiner zu buchen
        // verlangte einen Grund, der eine Ausgabe ist, und keiner davon heisst
        // "die Probe stellt etwas her".
        probe().tippe("freistadt grundstueck anbieten 2000000", anna);
        anna.vergessen();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);

        probe().tippe("freistadt grundstueck kaufen", bert);

        assertTrue(bert.chatBild().get(0).contains("2.000.000 Mark"),
                bert.chatBild().toString());
        assertTrue(bert.chatBild().get(0).contains("1.000.000 Mark"),
                bert.chatBild().get(0));
        assertEquals(1_000_000L, kasse.guthaben(bert.kennung()),
                "eine Absage kostet nichts");
        assertEquals(anna.kennung(),
                grundstuecke.inStadt(stadt.id()).get(0).eigentuemer());
    }

    @Test
    @DisplayName("Wo kein Grundstueck liegt, ist keines anzubieten")
    void nichtsAnzubieten() throws CommandSyntaxException {
        annastadtMitAnnaDarin();

        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);

        assertTrue(gelesen().get(0).contains("kein Grundstueck"), gelesen().get(0));
    }

    @Test
    @DisplayName("Ein FREMDES Grundstueck bietet niemand an")
    void fremdesWirdNichtAngeboten() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);

        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, bert);

        assertTrue(bert.chatBild().get(0).contains("gehoert jemand anderem"),
                bert.chatBild().toString());
        assertTrue(grundstuecke.angebote(WELT).isEmpty());
    }

    /**
     * Ohne Preis gibt es den Zweig nicht.
     *
     * <p>Dieselbe Sicherung wie bei {@code /parzelle aufgeben bestaetigen} ohne
     * Nummer: Brigadier verlangt das Argument, und ein halber Befehl darf nichts tun.
     * Ein negativer Preis scheitert schon am Argument - PREIS_UNGUELTIG im Kern ist
     * der zweite Riegel fuer jeden anderen Weg ins Buch.
     */
    @Test
    @DisplayName("anbieten braucht einen Preis, und keinen negativen")
    void anbietenBrauchtEinenPreis() throws CommandSyntaxException {
        annastadtMitEinemGrundstueck();

        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("freistadt grundstueck anbieten", anna));
        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("freistadt grundstueck anbieten -1", anna));
        assertEquals(List.of(), gelesen(),
                "ein unvollstaendiger Befehl loest keinen Zweig aus");
        assertTrue(grundstuecke.angebote(WELT).isEmpty());
    }

    /**
     * Die Angebotsliste geht ueber ALLE Staedte der Welt.
     *
     * <p>Darum steht sie neben dem Grundstueckszweig und nicht darin: Sie ist eine
     * Auskunft fuer jeden, der etwas sucht - und dafuer soll niemand das Recht
     * brauchen, das dem Stadtbesitzer gehoert.
     */
    @Test
    @DisplayName("/freistadt angebote zeigt die Angebote aller Staedte - auch ohne Recht")
    void angeboteUeberAlleStaedte() throws CommandSyntaxException {
        annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        anna.vergessen();
        Serverprobe.anmelden(anna, "Anna");
        Spielerprobe nurGast = new Spielerprobe("Gast", Spielerprobe.kennungAus(9),
                FreistadtBefehle.RECHT).inWelt(Serverprobe.welt(WELT));

        probe().tippe("freistadt angebote", nurGast);

        assertEquals(2, nurGast.chatBild().size(), nurGast.chatBild().toString());
        assertTrue(nurGast.chatBild().get(1).contains("1.500 Mark"),
                nurGast.chatBild().get(1));
        assertTrue(nurGast.chatBild().get(1).contains("Anna"),
                nurGast.chatBild().get(1));
    }

    @Test
    @DisplayName("Ohne ein einziges Angebot sagt die Liste es - statt leer zu bleiben")
    void keineAngebote() throws CommandSyntaxException {
        annastadtMitEinemGrundstueck();

        probe().tippe("freistadt angebote", anna);

        // ZWEI Zeilen: Wer nur die Ueberschrift sieht, haelt es fuer einen Fehler.
        assertEquals(2, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(1).contains("keines"), gelesen().get(1));
    }

    @Test
    @DisplayName("Ohne das Recht zu kaufen gibt es den Kaufzweig nicht")
    void ohneKaufrechtKeinZweig() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        Spielerprobe ohne = new Spielerprobe("Ohne", Spielerprobe.kennungAus(7),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUNDSTUECK)
                .inWelt(Serverprobe.welt(WELT));
        stellDich(ohne, stadt, 0, 0);

        assertThrows(CommandSyntaxException.class,
                () -> probe().tippe("freistadt grundstueck kaufen", ohne));
        // Anbieten darf er trotzdem - es ist dasselbe Literal daneben, und ein Recht,
        // das das Nachbarwort mitsperrt, waere eine Sperre, die niemand gewollt hat.
        assertEquals(anna.kennung(),
                grundstuecke.inStadt(stadt.id()).get(0).eigentuemer());
    }

    @Test
    @DisplayName("Die Konsole kauft nicht - sie steht nirgends und hat kein Konto")
    void konsoleKauftNicht() throws CommandSyntaxException {
        annastadtMitEinemGrundstueck();
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);

        probe().tippeAufDerKonsole("freistadt grundstueck kaufen");
        probe().tippeAufDerKonsole("freistadt grundstueck anbieten 1");
        probe().tippeAufDerKonsole("freistadt angebote");

        assertEquals(1, grundstuecke.angebote(WELT).size(),
                "die Konsole hat den Preis nicht angetastet");
        assertEquals(ANGEBOTSPREIS,
                grundstuecke.angebote(WELT).get(0).angebotspreis());
    }

    // ------------------------------------- Die Buergerrechte [Teil D3]

    @Test
    @DisplayName("Die Rechteliste nennt ALLE drei - und jedes mit seinem Wort aus der"
            + " Vorlage")
    void rechtelisteNenntAlleDrei() throws CommandSyntaxException {
        // DIE DECKUNG DER FAMILIE. Die drei Rechteworte werden ueber
        // FreistadtSatz.rechtewort gewaehlt und nirgends namentlich getippt -
        // Sprachschluessel.familienDeckung laesst sie darum als selbstbescheinigend
        // durch. Was sie wirklich deckt, ist DIESE Probe: Hier geht jedes Wort durch die
        // echte Zeile der ausgelieferten Vorlage.
        annastadtMitAnnaDarin();
        anna.vergessen();

        probe().tippe("freistadt rechte", anna);

        List<String> zeilen = gelesen();
        assertEquals(5, zeilen.size(),
                "Kopf, drei Rechte, Fusszeile - und zwar JEDES Recht, auch das"
                        + " gesperrte: " + zeilen);
        // KLEIN geschrieben, und das ist nicht hier zu beheben: Der Name ist der, den
        // der Spieler getippt hat - /freistadt gruenden annastadt. Abgeschrieben aus dem
        // roten Lauf dieser Probe.
        assertTrue(zeilen.get(0).contains("annastadt"), zeilen.get(0));
        // Die drei Worte aus der Vorlage, in der Reihenfolge von Tat.values().
        assertTrue(zeilen.get(1).contains("bauen"), zeilen.get(1));
        assertTrue(zeilen.get(2).contains("Tueren und Knoepfe benutzen"), zeilen.get(2));
        assertTrue(zeilen.get(3).contains("Truhen und Oefen oeffnen"), zeilen.get(3));
        // Ab Werk ist KEINES erlaubt - die sichere Richtung, und die Probe sagt es
        // ausdruecklich: Eine Vorgabe, die etwas hergibt, waere hier gruen, wenn die
        // Probe nur die Worte zaehlte.
        for (int i = 1; i <= 3; i++) {
            assertTrue(zeilen.get(i).contains("gesperrt"),
                    "eine frische Stadt gibt nichts her: " + zeilen.get(i));
        }
    }

    @Test
    @DisplayName("an und aus wirken - und zwar in der Zeile der Stadt")
    void rechtAnUndAus() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        anna.vergessen();

        probe().tippe("freistadt rechte an benutzen", anna);

        assertEquals(Set.of(Tat.BENUTZEN),
                lager.finde(WELT, stadt.x(), stadt.z()).orElseThrow().buergerrechte(),
                "die Zeile der Stadt traegt es jetzt - nicht nur der Satz sagt es");
        assertEquals(1, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("duerfen jetzt"), gelesen().get(0));
        assertTrue(gelesen().get(0).contains("Tueren und Knoepfe benutzen"),
                gelesen().get(0));

        anna.vergessen();
        probe().tippe("freistadt rechte aus benutzen", anna);

        assertEquals(Parzelle.KEINE_RECHTE,
                lager.finde(WELT, stadt.x(), stadt.z()).orElseThrow().buergerrechte(),
                "und wieder weg");
        assertTrue(gelesen().get(0).contains("nicht mehr"), gelesen().get(0));
    }

    @Test
    @DisplayName("Zweimal dasselbe: der zweite Zug sagt, dass nichts zu tun war")
    void zweimalDasselbe() throws CommandSyntaxException {
        annastadtMitAnnaDarin();
        probe().tippe("freistadt rechte an bauen", anna);
        anna.vergessen();

        probe().tippe("freistadt rechte an bauen", anna);

        // Kein stilles Nichts und kein zweites "duerfen jetzt": Ein Stadtbesitzer, der
        // zweimal tippt, soll lesen, dass nichts zu tun war - sonst glaubt er, er habe
        // gerade etwas umgestellt.
        assertEquals(1, gelesen().size(), gelesen().toString());
        assertTrue(gelesen().get(0).contains("war schon eingestellt"),
                gelesen().get(0));
    }

    @Test
    @DisplayName("In einer FREMDEN Stadt stellt niemand die Rechte ein")
    void fremdeStadtBleibtUnberuehrt() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        Spielerprobe fremder = bert();
        stellDich(fremder, stadt, 0, 0);

        probe().tippe("freistadt rechte an bauen", fremder);

        assertEquals(Parzelle.KEINE_RECHTE,
                lager.finde(WELT, stadt.x(), stadt.z()).orElseThrow().buergerrechte(),
                "nichts geaendert - sonst koennte jeder Besucher die Regeln einer"
                        + " fremden Stadt umstellen");
        List<String> seine = fremder.chatBild();
        assertTrue(seine.get(0).contains("annastadt"), seine.get(0));
        assertTrue(seine.get(0).contains("Anna"),
                "der Satz nennt den Besitzer, damit der Fremde weiss, wen er fragen"
                        + " muss: " + seine.get(0));

        // LESEN darf er trotzdem: Was in einer Stadt gilt, ist eine Auskunft fuer jeden,
        // der dort steht - ein Buerger muss wissen, was er darf.
        fremder.vergessen();
        probe().tippe("freistadt rechte", fremder);
        assertEquals(5, fremder.chatBild().size(), fremder.chatBild().toString());
    }

    @Test
    @DisplayName("Ein Wort, das kein Recht ist, wird benannt und nicht verschluckt")
    void unbekanntesWort() throws CommandSyntaxException {
        annastadtMitAnnaDarin();
        anna.vergessen();

        probe().tippe("freistadt rechte an fliegen", anna);

        assertTrue(gelesen().get(0).contains("fliegen"),
                "das Wort steht im Satz - sonst sucht der Spieler seinen Vertipper"
                        + " nicht: " + gelesen());
        assertTrue(gelesen().get(0).contains("kein Buergerrecht"), gelesen().get(0));
    }

    @Test
    @DisplayName("Ausserhalb einer Stadt gibt es keine Rechte zu stellen")
    void ohneStadtKeineRechte() throws CommandSyntaxException {
        // Anna steht auf einem FREIEN Feld - dort gibt es keine Stadt, und der Satz
        // ist derselbe wie beim Zuschneiden. Gegruendet wird in dieser Probe nichts.
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), 3, 64, 3));
        anna.vergessen();

        probe().tippe("freistadt rechte", anna);

        assertTrue(gelesen().get(0).contains("keine Stadt"), gelesen().toString());
    }


    // ------------------------------------- Die Stadtbuergerliste [Teil D5]

    @Test
    @DisplayName("DAS ABNAHMEKRITERIUM VON TEIL D - Bert kauft und steht in der"
            + " Buergerliste")
    void werKauftIstStadtbuerger() throws CommandSyntaxException {
        // DER GANZE WEG ueber die BEFEHLE und nicht an der Ablage vorbei: Anna gruendet,
        // schneidet zu, bietet an - Bert kauft. Danach steht er in der Liste, und das
        // ist die Zusage, die Teil D ueberhaupt erst zu etwas macht: Stadtbuerger ist
        // eine ABLEITUNG. Niemand traegt ihn ein, es gibt keine Tabelle stadt_buerger,
        // und trotzdem steht er da.
        Parzelle stadt = annastadtMitEinemGrundstueck();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        probe().tippe("freistadt grundstueck kaufen", bert);
        bert.vergessen();

        probe().tippe("freistadt stadtbuerger", bert);

        List<String> zeilen = bert.chatBild();
        assertEquals(3, zeilen.size(),
                "Kopf, der Stadtbesitzer, EIN Buerger: " + zeilen);
        assertTrue(zeilen.get(0).contains("annastadt"), zeilen.get(0));
        assertTrue(zeilen.get(1).contains("Anna"),
                "die Stadtbesitzerin in ihrer EIGENEN Zeile - sie ist keine Buergerin"
                        + " ihrer Stadt: " + zeilen.get(1));
        assertTrue(zeilen.get(2).contains("Bert"), zeilen.get(2));
        assertTrue(zeilen.get(2).contains("1 Grundstueck"),
                "die EINZAHLform, und sie kommt aus der gezaehlten Zeile: "
                        + zeilen.get(2));
    }

    @Test
    @DisplayName("Eine frische Stadt hat KEINE Buerger - und sagt es")
    void frischeStadtOhneBuerger() throws CommandSyntaxException {
        // Der Normalfall einer gegruendeten Stadt, und genau der Fall, von dem Teil E
        // abhaengt: Anna hat ein Grundstueck zugeschnitten und noch nicht verkauft - es
        // gehoert ihr selbst. Stuende sie darum in ihrer eigenen Buergerliste, haette
        // jede Stadt nach dem ersten Schnitt fuer immer einen Buerger, und die
        // Verfallsregel aus Plan 16 koennte nie greifen.
        annastadtMitEinemGrundstueck();
        anna.vergessen();

        probe().tippe("freistadt stadtbuerger", anna);

        List<String> zeilen = gelesen();
        assertEquals(3, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(1).contains("Stadtbesitzer"), zeilen.get(1));
        assertTrue(zeilen.get(2).contains("noch keine"),
                "der leere Fall MUSS einen Satz haben - wer nur Kopf und Besitzer"
                        + " sieht, haelt es fuer einen Fehler: " + zeilen.get(2));
    }

    @Test
    @DisplayName("Zwei Grundstuecke, EINE Zeile - mit der Mehrzahlform")
    void zweiGrundstueckeEineZeile() throws CommandSyntaxException {
        // Entdoppelt: Wer zwei Grundstuecke hat, ist EIN Buerger. Eine Liste, die ihn
        // zweimal nennt, laesst den Stadtbesitzer seine Einwohner falsch zaehlen - und
        // die Verfallsregel aus Teil E rechnet mit derselben Zahl.
        Parzelle stadt = annastadtMitEinemGrundstueck();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        probe().tippe("freistadt grundstueck kaufen", bert);

        // Ein ZWEITES Grundstueck, eine Zelle weiter - angelegt und verkauft wie das
        // erste, also ueber die Befehle.
        stellDich(anna, stadt, 1, 0);
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck ecke", anna);
        probe().tippe("freistadt grundstueck anlegen", anna);
        probe().tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS, anna);
        stellDich(bert, stadt, 1, 0);
        probe().tippe("freistadt grundstueck kaufen", bert);
        bert.vergessen();

        probe().tippe("freistadt stadtbuerger", bert);

        List<String> zeilen = bert.chatBild();
        assertEquals(3, zeilen.size(),
                "EINE Buergerzeile und nicht zwei: " + zeilen);
        assertTrue(zeilen.get(2).contains("2 Grundstuecke"),
                "die MEHRZAHLform - sie steht als zweite Zeile in der Vorlage, und"
                        + " ohne diese Probe waere sie ungelesen: " + zeilen.get(2));
    }


    // ================================================== Teil E1: die Stadtkasse

    @Test
    @DisplayName("Eine frische Kasse ist LEER - und sagt es")
    void frischeKasseIstLeer() throws CommandSyntaxException {
        // DER NORMALFALL und nicht die Ausnahme: Ab Werk steht
        // freistaedte.verkaufsgebuehr-prozent auf 0, eine Stadt nimmt also nie etwas
        // ein. Wer nur die Ueberschrift saehe, haelt das fuer einen Fehler.
        annastadtMitEinemGrundstueck();
        anna.vergessen();

        probe().tippe("freistadt kasse", anna);

        List<String> zeilen = gelesen();
        assertEquals(2, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("Die Kasse von annastadt"), zeilen.get(0));
        assertTrue(zeilen.get(1).contains("noch nichts eingenommen"),
                "der leere Fall MUSS einen Satz haben: " + zeilen.get(1));
    }

    @Test
    @DisplayName("Die Marktgebuehr landet in der Kasse - und steht in ihrem Verlauf")
    void gebuehrLandetInDerKasse() throws CommandSyntaxException {
        // DIE GANZE STRECKE VON TEIL E1 IN EINER PROBE, durch die echten Befehle: Anna
        // schneidet zu und bietet an, Bert kauft, und die Gebuehr erscheint im Verlauf
        // der STADT. Was dazwischen liegt - Konto, Kontonummer, Buchungsgrund, die
        // Umleitung im Grundstuecksbuch -, ist von hier aus nicht zu sehen, und genau
        // darum ist diese Probe die, die den Nutzen prueft.
        Wirtschaftsstand mitFuenf = mitGebuehr(5);
        Parzelle stadt = annastadtMitEinemGrundstueck();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        probe(mitFuenf, WELT).tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS,
                anna);
        probe(mitFuenf, WELT).tippe("freistadt grundstueck kaufen", bert);
        stellDich(anna, stadt, 0, 0);
        anna.vergessen();

        probe(mitFuenf, WELT).tippe("freistadt kasse", anna);

        List<String> zeilen = gelesen();
        assertTrue(zeilen.size() >= 2, "Kopf und mindestens eine Buchung: " + zeilen);
        assertFalse(zeilen.get(0).contains("- 0 Mark"),
                "die Kasse ist NICHT leer: " + zeilen.get(0));
        assertTrue(zeilen.stream().anyMatch(z -> z.contains("Marktgebuehr einer Stadt")),
                "und die Gebuehr steht mit ihrem EIGENEN Wort im Verlauf der Stadt -"
                        + " nicht mit dem des Verkaeufers, denn hier ist sie eine"
                        + " Einnahme: " + zeilen);
    }

    @Test
    @DisplayName("Abheben: das Geld wechselt vom Stadtkonto auf das eigene")
    void abhebenBewegtGeld() throws CommandSyntaxException {
        Wirtschaftsstand mitFuenf = mitGebuehr(5);
        Parzelle stadt = annastadtMitEinemGrundstueck();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        probe(mitFuenf, WELT).tippe("freistadt grundstueck anbieten " + ANGEBOTSPREIS,
                anna);
        probe(mitFuenf, WELT).tippe("freistadt grundstueck kaufen", bert);
        stellDich(anna, stadt, 0, 0);
        long annaVorher = kasse.guthaben(anna.kennung());
        anna.vergessen();

        // DIE GEBUEHR GERECHNET und nicht geraten: 5 Prozent von ANGEBOTSPREIS, mit
        // derselben Rechnung wie das Programm. Eine feste Zahl hier waere bei jeder
        // Preisaenderung rot, ohne dass an der Kasse etwas falsch waere.
        long inDerKasse = de.freimarken.kern.Shopregel.gebuehrAuf(ANGEBOTSPREIS, 5);

        probe(mitFuenf, WELT).tippe("freistadt kasse abheben " + inDerKasse, anna);

        List<String> zeilen = gelesen();
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("aus der Stadtkasse genommen"), zeilen.get(0));
        assertEquals(annaVorher + inDerKasse, kasse.guthaben(anna.kennung()),
                "und das Geld ist WIRKLICH bei ihr - der Satz allein waere eine Zusage"
                        + " ohne Buchung");
        assertEquals(0L, staedtekasse.guthaben(stadt.kasse()),
                "und die Kasse ist LEER - geprueft an der Kontonummer aus der"
                        + " Stadtzeile, also an der Stelle, an der das Geld wirklich"
                        + " liegt");
    }

    @Test
    @DisplayName("Mehr abheben als drin liegt: Absage mit der ZAHL")
    void abhebenZuViel() throws CommandSyntaxException {
        annastadtMitEinemGrundstueck();
        anna.vergessen();

        probe().tippe("freistadt kasse abheben 1000", anna);

        List<String> zeilen = gelesen();
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("So viel liegt nicht in der Kasse"),
                zeilen.get(0));
        assertTrue(zeilen.get(0).contains("0 Mark"),
                "die ZAHL kommt mit, damit man ausrechnen kann, was fehlt: "
                        + zeilen.get(0));
    }

    @Test
    @DisplayName("Aus einer FREMDEN Kasse nimmt niemand - lesen darf er aber")
    void fremdeKasseNurLesen() throws CommandSyntaxException {
        // DIE ZWEI SEITEN DERSELBEN STADT, und sie sind der Grund, warum das Ansehen an
        // keinem Recht haengt: Was eine Freistadt einnimmt, ist dort keine Privatsache -
        // ein Buerger, der eine Marktgebuehr gezahlt hat, soll sehen, wo sie geblieben
        // ist. Nehmen darf er nichts.
        Parzelle stadt = annastadtMitEinemGrundstueck();
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        bert.vergessen();

        probe().tippe("freistadt kasse", bert);
        assertTrue(bert.chatBild().get(0).contains("Die Kasse von annastadt"),
                "LESEN darf er: " + bert.chatBild());

        bert.vergessen();
        probe().tippe("freistadt kasse abheben 1", bert);

        List<String> zeilen = bert.chatBild();
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("gehoert"),
                "und der Satz nennt, WEM sie gehoert - ein Spieler soll nicht raten"
                        + " muessen, wen er fragen kann: " + zeilen.get(0));
    }

    @Test
    @DisplayName("Ausserhalb jeder Stadt gibt es keine Kasse")
    void ohneStadtKeineKasse() throws CommandSyntaxException {
        // AUF DEM ANKUNFTSFELD 0/0, und der Ort muss gesetzt sein: Eine
        // Spielerprobe ohne anOrt() hat keinen, und getLocation wirft dann - die
        // Probe sah GESTOERT und pruefte damit den Fangzweig statt dieser Lage.
        anna.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), 3, 64, 3));
        anna.vergessen();

        probe().tippe("freistadt kasse", anna);

        List<String> zeilen = gelesen();
        assertEquals(2, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("steht keine Stadt"),
                "der vorhandene Satz des Grundstueckszweigs und kein zweiter fuer"
                        + " dieselbe Lage: " + zeilen.get(0));
    }

    @Test
    @DisplayName("abheben OHNE Zahl zeigt die Kasse - und keine englische Meldung")
    void abhebenOhneZahlZeigtDieKasse() throws CommandSyntaxException {
        // DIE LEHRE AUS TEIL C3: Ein Literal ohne eigenes .executes faellt in Brigadiers
        // englische Fehlermeldung. Und es zeigt die KASSE und nicht einen Hinweis - wer
        // abheben will, braucht als erstes die Zahl, die darin liegt.
        annastadtMitEinemGrundstueck();
        anna.vergessen();

        probe().tippe("freistadt kasse abheben", anna);

        List<String> zeilen = gelesen();
        assertTrue(zeilen.get(0).contains("Die Kasse von annastadt"),
                "deutscher Satz und nicht Brigadiers Meldung: " + zeilen);
    }


    // ================================================== Teil E2: der Regeltext

    @Test
    @DisplayName("Eine frische Stadt hat KEINE Regeln - und sagt, wie man sie setzt")
    void frischeStadtOhneRegeln() throws CommandSyntaxException {
        annastadtMitAnnaDarin();
        anna.vergessen();

        probe().tippe("freistadt regeln", anna);

        List<String> zeilen = gelesen();
        assertEquals(2, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("Die Regeln von annastadt"), zeilen.get(0));
        assertTrue(zeilen.get(1).contains("noch keine Regeln"), zeilen.get(1));
        assertTrue(zeilen.get(1).contains("/freistadt regeln"),
                "und der Satz nennt den Befehl - genau hier sucht ihn ein"
                        + " Stadtbesitzer: " + zeilen.get(1));
    }

    @Test
    @DisplayName("Regeln setzen, lesen, loeschen - durch die echten Befehle")
    void regelnSetzenUndLesen() throws CommandSyntaxException {
        annastadtMitAnnaDarin();

        probe().tippe("freistadt regeln Kein PvP und keine Fallen", anna);
        anna.vergessen();
        probe().tippe("freistadt regeln", anna);

        List<String> zeilen = gelesen();
        assertEquals(2, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(1).contains("Kein PvP und keine Fallen"),
                "der GANZE Rest der Zeile ist der Text - ein Argument, das beim ersten"
                        + " Leerzeichen endet, haette hier nur 'Kein' gespeichert: "
                        + zeilen.get(1));

        anna.vergessen();
        probe().tippe("freistadt regeln loeschen", anna);
        assertTrue(gelesen().get(0).contains("sind weg"), gelesen().toString());
    }

    @Test
    @DisplayName("Ein Tag im Regeltext bleibt TEXT - keine Serverdurchsage")
    void tagImRegeltextBleibtText() throws CommandSyntaxException {
        // DIE SICHERHEITSZUSAGE DIESES ZWEIGES, und sie ist die einzige Stelle, an der
        // Spielereingabe in einen Satz kommt: Die Sprache parst erst und ersetzt dann,
        // also wird der eingesetzte Wert von keinem MiniMessage-Lauf mehr angesehen.
        //
        // Wuerde der Text in den Wortlaut gespleisst, waere er wirklich rot - und mit
        // einem click-Tag koennte ein Stadtbesitzer Besuchern einen Befehl unterschieben.
        // Dass click im Tagvorrat ohnehin fehlt, ist der zweite Riegel; dieser hier
        // prueft den ersten.
        annastadtMitAnnaDarin();

        probe().tippe("freistadt regeln <red>ACHTUNG</red> lies das", anna);
        anna.vergessen();
        probe().tippe("freistadt regeln", anna);

        List<String> zeilen = gelesen();
        assertTrue(zeilen.get(1).contains("<red>ACHTUNG</red>"),
                "das Tag steht ZEICHENGLEICH da und ist keine Farbe geworden: "
                        + zeilen.get(1));
    }

    @Test
    @DisplayName("Aus einer FREMDEN Stadt setzt niemand Regeln - lesen darf er")
    void fremdeRegelnNurLesen() throws CommandSyntaxException {
        Parzelle stadt = annastadtMitAnnaDarin();
        probe().tippe("freistadt regeln Kein PvP", anna);
        Spielerprobe bert = bert();
        stellDich(bert, stadt, 0, 0);
        bert.vergessen();

        probe().tippe("freistadt regeln", bert);
        assertTrue(bert.chatBild().get(1).contains("Kein PvP"),
                "LESEN darf er - das ist der ganze Zweck der Regeln: "
                        + bert.chatBild());

        bert.vergessen();
        probe().tippe("freistadt regeln Meine Regel", bert);

        List<String> zeilen = bert.chatBild();
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("setzt"), zeilen.get(0));
    }

    @Test
    @DisplayName("Ein zu langer Regeltext: Absage mit BEIDEN Zahlen")
    void zuLangerRegeltext() throws CommandSyntaxException {
        annastadtMitAnnaDarin();
        anna.vergessen();

        probe().tippe("freistadt regeln "
                + "x".repeat(Parzelle.REGELN_GROESSTENS + 1), anna);

        List<String> zeilen = gelesen();
        assertEquals(1, zeilen.size(), zeilen.toString());
        assertTrue(zeilen.get(0).contains("256"), zeilen.get(0));
        assertTrue(zeilen.get(0).contains("257"),
                "BEIDE Zahlen - sonst weiss niemand, wie viel zu kuerzen ist: "
                        + zeilen.get(0));
    }

    /**
     * /freistadt ausbau, gebuehr, raeumen, stadtrecht, umbenennen
     *
     * <p>Echter Dispatch (39f): jeder Zweig, den bisher keine Probe durch den Baum
     * getippt hatte, wird getippt - und es wird der Pfad geprueft, den Brigadier
     * gewaehlt hat. Zugesichert ist nur: Zweig erreichbar und wirft nicht.
     */
    @Test
    @DisplayName("39f-stadt - /freistadt ausbau, gebuehr, raeumen, stadtrecht, umbenennen")
    void zweige39fstadt() throws Exception {
        Spielerprobe wer = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                FreistadtBefehle.RECHT_GRUNDSTUECK, FreistadtBefehle.RECHT_KAUFEN,
                FreistadtBefehle.RECHT_RECHTE, FreistadtBefehle.RECHT_KASSE,
                FreistadtBefehle.RECHT_RAEUMEN).inWelt(Serverprobe.welt(WELT));
        wer.anOrt(new org.bukkit.Location(Serverprobe.welt(WELT), 3, 64, 3));
        Befehlsdeckung.jederZweig(b -> probe().tippe(b, wer),
                "freistadt ausbau", "freistadt ausbau",
                "freistadt ausbau bestaetigen", "freistadt ausbau bestaetigen",
                "freistadt ausbau bestaetigen <stufe>", "freistadt ausbau bestaetigen 2",
                "freistadt gebuehr", "freistadt gebuehr",
                "freistadt gebuehr <prozent>", "freistadt gebuehr 5",
                "freistadt raeumen", "freistadt raeumen",
                "freistadt stadtrecht", "freistadt stadtrecht",
                "freistadt umbenennen", "freistadt umbenennen",
                "freistadt umbenennen <neuer>", "freistadt umbenennen Neu",
                "freistadt umbenennen <neuer> bestaetigen",
                "freistadt umbenennen Neu bestaetigen");
    }
}
