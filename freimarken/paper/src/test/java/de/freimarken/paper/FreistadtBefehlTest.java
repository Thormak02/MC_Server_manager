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
     * die das Auszahlen werfen lassen will, setzt einen Stellvertreter davor [R2].
     */
    private de.freimarken.kern.Kasse kasseImBuch;

    /**
     * Das Lager, das das Freistadtbuch bekommt - ab Werk {@link #lager} selbst. Eine Probe,
     * die das Entfernen werfen lassen will, setzt einen Stellvertreter davor [R3].
     */
    private de.freimarken.kern.BesitzLager lagerImBuch;

    /** Die Grundstuecke, die das Freistadtbuch bekommt - ab Werk keine [R3]. */
    private de.freimarken.kern.Grundstuecksablage grundstueckeImBuch;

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
        grundstueckeImBuch = null;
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
                kosmetik);
        if (grundstueckeImBuch != null) {
            buch.gibGrundstuecke(grundstueckeImBuch);
        }
        // Das Grundstuecksbuch und die Absteckung kommen mit [Teil C2]. Beide hier
        // aus derselben Geometrie wie das Freistadtbuch - zwei waeren zwei Rechnungen
        // darueber, wo ein Feld liegt.
        var befehle = new FreistadtBefehle(buch, kasseImBuch,
                Sprachprobe.spracheAusDemJar(),
                weltschluessel, () -> stand.werte().freistaedte().hoechstzahl(),
                () -> stand.werte().rangWerbung(),
                new Grundstuecksbuch(Feldgrenze.freistaedte(), lager, grundstuecke,
                        kasse, stadtkasse, stand),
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
        assertEquals(0L, gebucht(Buchungsgrund.FREISTADT_ERSTATTET),
                "erstattet wurde nichts - es ist ja nichts schiefgegangen");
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

    @Test
    @DisplayName("Haengt das Geld einer beendeten Stadt, sagt eine SEVERE-Zeile, was ankam, wo das Kassengeld liegt und was von Hand gutzuschreiben ist - der Spieler liest nur das Ausstehende; beim Aufgeben UND beim Raeumen")
    void geldHaengtImProtokoll() throws CommandSyntaxException {
        // [R2, R1-G1] Der Satz an den Spieler sagt "der Betrag steht im Serverprotokoll" -
        // bis R2 stand dort nichts, weder Betrag noch Besitzer noch Fehler. Beide Wege zum
        // Ende muessen die Zeile schreiben. Ein NoClassDefFoundError ist die ausgetauschte
        // Jar und darf nicht wie eine Netzstoerung aussehen.
        //
        // [R3, R2-Fund 1] Seit "Erstattung zuerst" ist jeder Fehler der Kassenseite ein
        // Teilfall. Der Spieler liest nur, was AUSSTEHT, und die Zeile sagt, wo das
        // Kassengeld liegt. EIGENE Werte - 300.000 Mark Gruendung, 40 Prozent Erstattung,
        // also 120.000 -, damit die Betraege Literale sind. Die letzte Runde ist die
        // Gegenrichtung: Kommt das Geld an, gibt es keine SEVERE-Zeile.
        Wirtschaftsstand eigen = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitFreistaedten(
                Freistadtwerte.VORGABE.mitGruendungspreis(300_000L).mitErstattung(40)));
        String[][] wege = {
                {"freistadt aufgeben bestaetigen", "erstattung-wirft"},
                {"freistadt raeumen annastadt bestaetigen", "erstattung-wirft"},
                {"freistadt aufgeben bestaetigen", "kasse-sagt-nein"},
                {"freistadt aufgeben bestaetigen", "gutschrift-wirft"},
                {"freistadt aufgeben bestaetigen", "still"}};
        for (String[] weg : wege) {
            vorher();
            anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                    FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                    FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_RAEUMEN)
                    .inWelt(Serverprobe.welt(WELT));
            boolean[] scharf = {false};
            SpeicherKasse echte = kasse;
            kasseImBuch = (de.freimarken.kern.Kasse) java.lang.reflect.Proxy.newProxyInstance(
                    de.freimarken.kern.Kasse.class.getClassLoader(),
                    new Class<?>[] {de.freimarken.kern.Kasse.class},
                    (stellvertreter, methode, werte) -> {
                        if (scharf[0] && methode.getName().equals("gutschreiben")
                                && ((weg[1].equals("erstattung-wirft")
                                && werte[2] == Buchungsgrund.FREISTADT_AUFGEGEBEN)
                                || (weg[1].equals("gutschrift-wirft")
                                && werte[2] == Buchungsgrund.STADTKASSE_AUSGEZAHLT))) {
                            throw new NoClassDefFoundError("Probe");
                        }
                        try {
                            return methode.invoke(echte, werte);
                        } catch (java.lang.reflect.InvocationTargetException fehler) {
                            throw fehler.getCause();
                        }
                    });
            SpeicherKasse staedte = staedtekasse;
            stadtkasse = new Stadtkasse((de.freimarken.kern.Kasse)
                    java.lang.reflect.Proxy.newProxyInstance(
                            de.freimarken.kern.Kasse.class.getClassLoader(),
                            new Class<?>[] {de.freimarken.kern.Kasse.class},
                            (stellvertreter, methode, werte) -> {
                                if (scharf[0] && weg[1].equals("kasse-sagt-nein")
                                        && methode.getName().equals("abbuchen")
                                        && werte[2] == Buchungsgrund.STADTKASSE_ABGEHOBEN) {
                                    return false;
                                }
                                try {
                                    return methode.invoke(staedte, werte);
                                } catch (java.lang.reflect.InvocationTargetException fehler) {
                                    throw fehler.getCause();
                                }
                            }));
            probe(eigen, WELT).tippe("freistadt gruenden annastadt bestaetigen", anna);
            anna.vergessen();
            Parzelle stadt = lager.besitzIn(WELT, Art.FREISTADT).get(0);
            stellDich(anna, stadt, 0, 0);
            stadtkasse.einzahlen(stadt, 7_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
            scharf[0] = true;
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
            try {
                probe(eigen, WELT).tippe(weg[0], anna);
            } finally {
                protokoll.removeHandler(faenger);
            }

            assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty(),
                    "die Stadt ist weg - sonst prueft diese Probe nichts: " + weg[0]);
            List<String> schwer = zeilen.stream()
                    .filter(satz -> satz.getLevel() == java.util.logging.Level.SEVERE)
                    .map(java.util.logging.LogRecord::getMessage).toList();
            // [R8, Gutachten R7] Ein gelungenes Ende schreibt GENAU EINE INFO-Zeile mit der
            // Kasse; haengt Geld, keine - dort traegt die SEVERE-Zeile die Kasse.
            List<String> ausgezahlt = zeilen.stream()
                    .filter(satz -> satz.getLevel() == java.util.logging.Level.INFO)
                    .map(java.util.logging.LogRecord::getMessage)
                    .filter(meldung -> meldung.contains(") ist beendet")).toList();
            if (weg[1].equals("still")) {
                assertEquals(List.of(), schwer, "ohne Wurf keine SEVERE-Zeile");
                assertEquals(List.of("Freistadt annastadt (Kasse " + stadt.kasse() + ") ist"
                        + " beendet und ausgezahlt - Erstattung 120000 Mark"
                        + " (FREISTADT_AUFGEGEBEN), Kassengeld 7000 Mark (STADTKASSE_AUSGEZAHLT)"
                        + " an den Besitzer " + anna.kennung() + "."), ausgezahlt);
                continue;
            }
            assertEquals(List.of(), ausgezahlt, "haengt Geld, ist nichts ausgezahlt: " + weg[1]);
            String besitzer = anna.kennung().toString();
            String konto = stadt.kasse().toString();
            // [R8, Gutachten R7 Fund 2] Der Kopf traegt die KASSE - an ihr erkennt eine
            // fruehere UNGEWISS-Zeile dieser Stadt, dass nur noch diese Zeile gilt.
            String kopf = "Freistadt annastadt (Kasse " + konto + ") ist beendet, aber die"
                    + " Auszahlung an ihren Besitzer " + besitzer + " ging nicht ganz durch - ";
            // [R9, Gutachten R8 Fund 1] Ein werfender Schritt ist NICHT bestaetigt: Die Zeile
            // fragt zuerst das Buch dieses Versuchs. Die Schluessel stehen dort als Text -
            // hier an die Gruende gebunden, damit eine Umbenennung die Zeile nicht stumm
            // falsch macht.
            assertEquals(List.of("freistadt_aufgegeben", "stadtkasse_abgehoben",
                    "stadtkasse_ausgezahlt"), List.of(
                    Buchungsgrund.FREISTADT_AUFGEGEBEN.schluessel(),
                    Buchungsgrund.STADTKASSE_ABGEHOBEN.schluessel(),
                    Buchungsgrund.STADTKASSE_AUSGEZAHLT.schluessel()));
            String gebuchtVor = " kurz vor dieser Zeile (Spalte zeitpunkt, in UTC) grund = '";
            String aufDemKonto = "Kassengeld 7000 Mark: nicht abgehoben - es zaehlt, was in der"
                    + " Tabelle kassen bei spieler = '" + konto + "' (Spalte mark) liegt: das"
                    + " dort abheben (STADTKASSE_ABGEHOBEN) und dem Besitzer gutschreiben"
                    + " (STADTKASSE_AUSGEZAHLT); fehlt es dort und steht in der Tabelle buchungen"
                    + " bei spieler = '" + konto + "'" + gebuchtVor + "stadtkasse_abgehoben' mit"
                    + " betrag = -7000, ist es doch abgehoben - dann nur gutschreiben. ";
            String[] erwartet = switch (weg[1]) {
                case "erstattung-wirft" -> new String[] {kopf + "NoClassDefFoundError: Probe."
                        + " Erstattung 120000 Mark (FREISTADT_AUFGEGEBEN): NICHT bestaetigt -"
                        + " steht in der Tabelle buchungen bei spieler = '" + besitzer + "'"
                        + gebuchtVor + "freistadt_aufgegeben' mit betrag = 120000, ist sie doch"
                        + " angekommen. " + aufDemKonto + "Von Hand gutzuschreiben: hoechstens"
                        + " 127000 Mark an " + besitzer + " - was nach diesen Pruefungen fehlt.",
                        "die Auszahlung von 127.000 Mark ging nicht durch"};
                case "kasse-sagt-nein" -> new String[] {kopf + "IllegalStateException: Die"
                        + " Stadtkasse gab 7000 Mark nicht her, obwohl sie eben so viel hatte -"
                        + " das Geld liegt weiter auf ihrem Konto " + konto + ". Erstattung"
                        + " 120000 Mark (FREISTADT_AUFGEGEBEN): angekommen. " + aufDemKonto
                        + "Von Hand gutzuschreiben: hoechstens 7000 Mark an " + besitzer
                        + " - was nach diesen Pruefungen fehlt.",
                        "die Auszahlung von 7.000 Mark ging nicht durch"};
                default -> new String[] {kopf + "NoClassDefFoundError: Probe. Erstattung"
                        + " 120000 Mark (FREISTADT_AUFGEGEBEN): angekommen. Kassengeld 7000"
                        + " Mark: vom Konto der Stadt " + konto + " abgehoben, die Gutschrift ist"
                        + " NICHT bestaetigt - steht in der Tabelle buchungen bei spieler = '"
                        + besitzer + "'" + gebuchtVor + "stadtkasse_ausgezahlt' mit betrag ="
                        + " 7000, ist sie doch angekommen; sonst dem Besitzer gutschreiben"
                        + " (STADTKASSE_AUSGEZAHLT). Von Hand gutzuschreiben: hoechstens 7000"
                        + " Mark an " + besitzer + " - was nach diesen Pruefungen fehlt.",
                        "die Auszahlung von 7.000 Mark ging nicht durch"};
            };
            assertEquals(List.of(erwartet[0]), schwer, weg[0] + " / " + weg[1]);
            assertTrue(gelesen().stream().anyMatch(zeile -> zeile.contains(erwartet[1])),
                    "der Spieler liest nur, was AUSSTEHT - " + weg[1] + ": " + gelesen());
            assertTrue(gelesen().stream().anyMatch(zeile -> zeile.contains(
                            "der Betrag steht im Serverprotokoll")),
                    "der Spieler liest das Versprechen: " + gelesen());
        }
    }

    @Test
    @DisplayName("Haelt eine Stoerung das Ende an, liest der Spieler den Satz seiner Folge und das Protokoll nennt Stadt, Schritt und Fehlertyp - beim Aufgeben UND beim Raeumen, mit beiden Rueckfragen samt ihren Betraegen; 'nichts geschehen' nur, wenn nur gelesen war, 'ungewiss', wenn die Stadtzeile warf")
    void endeGestoertImProtokoll() throws CommandSyntaxException {
        // [R3, R2-Fund 4] Bis R3 verwarf der Fang die Ausnahme, und der Spieler las den
        // Satz des GRUENDENS ("Das Gruenden hat nicht geklappt - dein Geld ist zurueck").
        // Warf erst das Entfernen der Stadtzeile, stand die Stadt ohne die Grundstuecke
        // ihres Besitzers da, und im Protokoll stand nichts. Die letzte Runde ist die
        // Gegenrichtung: Geht alles durch, gibt es keine Klage.
        //
        // [R4, Gutachten R3 Fund 2] ZWEI SAETZE: Den Teilsatz ("nicht vollstaendig
        // aufloesen") liest nur, wessen Stadt schon Grundstuecke verloren hat - beim
        // Aufgeben wie beim Raeumen. Wer nur fragte oder wessen Tat davor warf, liest "es
        // ist nichts geschehen". Darum hat jeder Weg die Gegenrichtung neben sich.
        //
        // [R5, Gutachten R4 Fund 1 und 2] DREI FOLGEN statt der Zahlweiche, und die
        // Rueckfragen lesen auch die BETRAEGE im Fang ("kasse-rueckfrage": bis R5 sah der
        // Spieler dort die Fehlermeldung des Servers, und im Protokoll stand nichts). Warf
        // die Stadtzeile, ist UNGEWISS, ob die Stadt weg ist - AUCH OHNE Grundstuecke
        // ("stadtzeile"): Bis R5 las der Spieler dort "es ist nichts geschehen", obwohl ein
        // festgeschriebenes DELETE die Stadt samt Erstattung und Kassengeld verschluckt haben
        // kann. Warf ein Grundstueck, steht die Stadt sicher: TEILWEISE. Nur Lesen ist NICHTS.
        String[][] wege = {
                {"freistadt aufgeben bestaetigen", "stadtzeile-mit-grundstueck"},
                {"freistadt raeumen annastadt bestaetigen", "stadtzeile-mit-grundstueck"},
                {"freistadt raeumen annastadt bestaetigen", "stadtzeile"},
                {"freistadt aufgeben bestaetigen", "stadtzeile"},
                {"freistadt aufgeben bestaetigen", "grundstueck"},
                {"freistadt raeumen annastadt bestaetigen", "grundstueck"},
                {"freistadt aufgeben bestaetigen", "lesen"},
                {"freistadt aufgeben", "lesen-rueckfrage"},
                {"freistadt raeumen annastadt", "lesen-rueckfrage"},
                {"freistadt aufgeben", "kasse-rueckfrage"},
                {"freistadt raeumen annastadt", "kasse-rueckfrage"},
                {"freistadt aufgeben bestaetigen", "still"}};
        List<String> ungewiss = List.of("&#d9564dOb die Stadt aufgeloest ist, liess sich"
                + " nicht feststellen - Geld ist keines geflossen.", "&#a5b4bfSteht sie noch,"
                + " versuch es noch einmal. Ist sie weg, sag es dem Betreiber: Dann stehen"
                + " Erstattung und Kassengeld aus, und die Betraege stehen im"
                + " Serverprotokoll.");
        List<String> teilweise = List.of("&#d9564dDie Stadt liess sich nicht vollstaendig"
                + " aufloesen - Geld ist dabei keines geflossen.", "&#a5b4bfVersuch es noch"
                + " einmal. Klappt es wieder nicht, sag es dem Betreiber - was geschah, steht"
                + " im Serverprotokoll.");
        List<String> nichts = List.of("&#d9564dDas ging gerade nicht - es ist nichts"
                + " geschehen. Versuch es noch einmal.");
        for (String[] weg : wege) {
            vorher();
            anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                    FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                    FreistadtBefehle.RECHT_AUFGEBEN, FreistadtBefehle.RECHT_RAEUMEN)
                    .inWelt(Serverprobe.welt(WELT));
            boolean[] scharf = {false};
            SpeicherLager echtesLager = lager;
            SpeicherGrundstuecke echteGrundstuecke = grundstuecke;
            SpeicherKasse echteStaedtekasse = staedtekasse;
            // Die Kasse der Staedte wirft nur beim LESEN des Stands - der Weg der
            // Rueckfragen, deren Betraege bis R5 ausserhalb des Fangs standen.
            stadtkasse = new Stadtkasse((de.freimarken.kern.Kasse)
                    java.lang.reflect.Proxy.newProxyInstance(
                            de.freimarken.kern.Kasse.class.getClassLoader(),
                            new Class<?>[] {de.freimarken.kern.Kasse.class},
                            (stellvertreter, methode, werte) -> {
                                if (scharf[0] && weg[1].equals("kasse-rueckfrage")
                                        && methode.getName().equals("guthaben")) {
                                    throw new IllegalStateException("Die Datenbank antwortet"
                                            + " nicht");
                                }
                                try {
                                    return methode.invoke(echteStaedtekasse, werte);
                                } catch (java.lang.reflect.InvocationTargetException fehler) {
                                    throw fehler.getCause();
                                }
                            }));
            lagerImBuch = (de.freimarken.kern.BesitzLager) java.lang.reflect.Proxy
                    .newProxyInstance(de.freimarken.kern.BesitzLager.class.getClassLoader(),
                            new Class<?>[] {de.freimarken.kern.BesitzLager.class},
                            (stellvertreter, methode, werte) -> {
                                if (scharf[0] && (weg[1].startsWith("lesen")
                                        || (weg[1].startsWith("stadtzeile")
                                        && methode.getName().equals("entfernen")))) {
                                    throw new IllegalStateException("Die Datenbank antwortet"
                                            + " nicht");
                                }
                                try {
                                    return methode.invoke(echtesLager, werte);
                                } catch (java.lang.reflect.InvocationTargetException fehler) {
                                    throw fehler.getCause();
                                }
                            });
            // [R5] Die Grundstuecke im Buch werfen nur beim ENTFERNEN - TEILWEISE.
            grundstueckeImBuch = (de.freimarken.kern.Grundstuecksablage) java.lang.reflect.Proxy
                    .newProxyInstance(
                            de.freimarken.kern.Grundstuecksablage.class.getClassLoader(),
                            new Class<?>[] {de.freimarken.kern.Grundstuecksablage.class},
                            (stellvertreter, methode, werte) -> {
                                if (scharf[0] && weg[1].equals("grundstueck")
                                        && methode.getName().equals("entfernen")) {
                                    throw new IllegalStateException("Die Datenbank antwortet"
                                            + " nicht");
                                }
                                try {
                                    return methode.invoke(echteGrundstuecke, werte);
                                } catch (java.lang.reflect.InvocationTargetException fehler) {
                                    throw fehler.getCause();
                                }
                            });
            Parzelle stadt = annastadtMitAnnaDarin();
            assertEquals(1L, stadt.id(), "die Vorbereitung: die erste Stadt der Probe");
            if (weg[1].equals("stadtzeile-mit-grundstueck") || weg[1].equals("grundstueck")) {
                Stadtfeldplan plan = Stadtfeldplan.freistaedte();
                assertEquals(1L, grundstuecke.anlegen(WELT, stadt.id(),
                        de.freimarken.kern.Zellquader.eineZelle(plan.ersteZelle(stadt.x()),
                                plan.ersteZelle(stadt.z())), anna.kennung(), 0L).id(),
                        "die Vorbereitung: das erste Grundstueck");
            }
            stadtkasse.einzahlen(stadt, 7_000L, Buchungsgrund.STADTKASSE_GEBUEHR);
            long vorher = kasse.guthaben(anna.kennung());
            scharf[0] = true;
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
            try {
                probe().tippe(weg[0], anna);
            } finally {
                protokoll.removeHandler(faenger);
            }

            List<String> klagen = zeilen.stream()
                    .filter(satz -> satz.getLevel().intValue()
                            >= java.util.logging.Level.WARNING.intValue())
                    .map(satz -> satz.getLevel() + " " + satz.getMessage()).toList();
            // [R9, Gutachten R8 Fund 3] Die INFO-Zeile "ist beendet" kommt NUR beim
            // gelungenen Ende - bei jeder Stoerung keine, sonst hielte eine fruehere
            // UNGEWISS-Zeile die Sache faelschlich fuer erledigt.
            List<String> beendet = zeilen.stream()
                    .filter(satz -> satz.getLevel() == java.util.logging.Level.INFO)
                    .map(java.util.logging.LogRecord::getMessage)
                    .filter(meldung -> meldung.contains(") ist beendet")).toList();
            if (weg[1].equals("still")) {
                assertEquals(List.of(), klagen, "ohne Wurf keine Klage");
                assertTrue(lager.besitzIn(WELT, Art.FREISTADT).isEmpty(), "beendet");
                assertEquals(1, beendet.size(), "gelungen: genau eine INFO-Zeile " + beendet);
                continue;
            }
            assertEquals(List.of(), beendet, weg[1] + ": gestoert, also keine INFO-Zeile");
            assertEquals(switch (weg[1]) {
                case "stadtzeile-mit-grundstueck", "stadtzeile" -> ungewiss;
                case "grundstueck" -> teilweise;
                default -> nichts;
            }, gelesen(), "der Satz des ENDES und nicht der des Gruendens - " + weg[0]
                    + " / " + weg[1]);
            assertEquals(vorher, kasse.guthaben(anna.kennung()), "kein Geld geflossen");
            assertEquals(7_000L, staedtekasse.guthaben(Stadtkasse.konto(stadt)),
                    "die Kasse der Stadt ist voll");
            assertTrue(lager.finde(WELT, stadt.x(), stadt.z()).isPresent(), "die Stadt steht");
            // Die Zeile fuer UNGEWISS nennt, was der Betreiber zum Ausgleichen braucht,
            // falls die Stadt doch weg ist: id, Besitzer, Konto und die VORHER gelesenen
            // Betraege - 200.000 Mark Erstattung (die Haelfte von 400.000) und die 7.000
            // Mark aus der Kasse. [R6, Gutachten R5 Fund 1] Und DAVOR, woran er sieht, dass
            // ein spaeterer Versuch sie schon beendet und bezahlt hat: [R8, Gutachten R7]
            // eine spaetere Zeile zur selben KASSE; fuers Kassengeld der Stand des
            // Stadtkontos [R7] - ungewissNenntDieKasse haelt die Faelle ohne Erstattung
            // oder ohne Kasse.
            String ungewissKopf = "SEVERE Freistadt annastadt (Kasse " + stadt.kasse()
                    + ") liess sich nicht beenden - Schritt \"Stadtzeile entfernen\":"
                    + " IllegalStateException: Die Datenbank antwortet nicht. Geld ist keines"
                    + " geflossen. OB DIE STADT WEG IST, IST UNGEWISS - nachsehen, ob in der"
                    + " Tabelle parzellen noch eine Zeile mit kasse = '" + stadt.kasse() + "'"
                    + " steht (nicht nach der id 1 - sie kann nach einem Neustart der Datenbank"
                    + " neu vergeben sein). Steht sie, beendet ein neuer Versuch sie"
                    + " ganz und zahlt. Ist sie weg, gilt zuerst: Steht spaeter im Protokoll"
                    + " eine Zeile mit '(Kasse " + stadt.kasse() + ") ist beendet' - ausgezahlt"
                    + " oder mit eigener Anweisung -, gilt nur jene; steht dort zur Kasse "
                    + stadt.kasse() + " noch eine Zeile mit 'OB DIE STADT WEG IST, IST"
                    + " UNGEWISS', gilt nur die letzte - hier ist dann nichts zu tun."
                    + " Massgeblich ist die Kasse, nicht Name oder Besitzer: Ein Name wird"
                    + " nach dem Ende frei, und eine neue Stadt desselben Besitzers hat"
                    + " dieselbe Erstattung. Sonst steht von Hand aus: Erstattung 200000 Mark"
                    + " (FREISTADT_AUFGEGEBEN) an den Besitzer " + anna.kennung() + "."
                    + " Kassengeld: Es zaehlt der Stand des Kontos der Stadt (Tabelle kassen,"
                    + " spieler = '" + stadt.kasse() + "', Spalte mark) - was dort noch liegt;"
                    + " vor dem Entfernen waren es 7000 Mark. Das dort abheben"
                    + " (STADTKASSE_ABGEHOBEN) und dem Besitzer gutschreiben"
                    + " (STADTKASSE_AUSGEZAHLT). Schon entfernt: ";
            String erwartet = switch (weg[1]) {
                case "stadtzeile-mit-grundstueck" -> ungewissKopf
                        + "1 Grundstueck(e) des Besitzers.";
                case "stadtzeile" -> ungewissKopf + "0 Grundstueck(e) des Besitzers.";
                case "grundstueck" -> "SEVERE Freistadt annastadt (Kasse " + stadt.kasse()
                        + ") liess sich nicht beenden - Schritt \"Grundstueck 1 entfernen\":"
                        + " IllegalStateException: Die Datenbank antwortet nicht. Geld ist"
                        + " keines geflossen. Entfernt sind mindestens 0 Grundstueck(e) des"
                        + " Besitzers; ob auch das werfende weg ist, ist ungewiss. Die"
                        + " Stadtzeile ist unberuehrt, die Stadt steht - ein neuer Versuch, der"
                        + " durchgeht, beendet sie ganz und zahlt.";
                // [R5, Gutachten R4 Fund 1] Die Betraege der Rueckfrage: Die Stadt ist schon
                // gefunden, also nennt die Zeile sie samt Kasse - bei beiden Rueckfragen.
                case "kasse-rueckfrage" -> "WARNING Freistadt annastadt (Kasse "
                        + stadt.kasse() + ") liess sich nicht beenden - Schritt \"Rueckfrage:"
                        + " Erstattung und Kassenstand lesen\": IllegalStateException: Die"
                        + " Datenbank antwortet nicht. Geld ist keines geflossen. Entfernt ist"
                        + " nichts.";
                case "lesen" -> "WARNING Freistadt ? (Kasse ?) liess sich nicht beenden -"
                        + " Schritt \"Stadt am Standort suchen\": IllegalStateException: Die"
                        + " Datenbank antwortet nicht. Geld ist keines geflossen. Entfernt"
                        + " ist nichts.";
                // Auch die RUECKFRAGEN gehen durch dieselbe Antwort und dieselbe Zeile -
                // die des Teams nennt den getippten Namen.
                default -> weg[0].startsWith("freistadt raeumen")
                        ? "WARNING Freistadt annastadt (Kasse ?) liess sich nicht beenden -"
                                + " Schritt \"Rueckfrage: Stadt nach Namen suchen\":"
                                + " IllegalStateException: Die Datenbank antwortet nicht."
                                + " Geld ist keines geflossen. Entfernt ist nichts."
                        : "WARNING Freistadt ? (Kasse ?) liess sich nicht beenden - Schritt"
                                + " \"Rueckfrage: Stadt am Standort suchen\":"
                                + " IllegalStateException: Die Datenbank antwortet nicht."
                                + " Geld ist keines geflossen. Entfernt ist nichts.";
            };
            assertEquals(List.of(erwartet), klagen, weg[0] + " / " + weg[1]);
            if (weg[1].equals("grundstueck")) {
                assertEquals(1, grundstuecke.inStadt(stadt.id()).size(),
                        "die Vorbereitung: das Grundstueck warf, bevor es wegging");
            }
        }
    }

    @Test
    @DisplayName("R8 - ist die Stadt nach UNGEWISS weg, entscheiden spaetere Zeilen zur KASSE der Stadt, fuers Kassengeld ihr Kontostand: die Zeile nennt Erstattung und Kassengeld nur, wo sie nicht 0 sind, und ohne beides gibt es nichts zu zahlen")
    void ungewissNenntDieKasse() throws CommandSyntaxException {
        // [R6, Gutachten R5 Fund 1] Bis R6 hiess es "ist sie weg, steht von Hand aus" - am
        // BESTAND der Stadt. Weg ist sie aber auch, wenn ein spaeterer Versuch sie beendet
        // und bezahlt hat (die Stadt stand, oder der Zwischenspeicher zeigte sie nach dem
        // festgeschriebenen DELETE noch). [R8, Gutachten R7] Das Merkmal dafuer ist die
        // KASSE der Stadt: Ein gelungenes Ende schreibt seither eine INFO-Zeile mit ihr. Ein
        // Buchungsgrund beim Besitzer taugt nicht (R6/R7) - eine neue Stadt desselben
        // Besitzers hat dieselbe Erstattung.
        //
        // VIER Faelle, weil die Zeile nur nennt, was nicht 0 ist: Erstattung und Kasse,
        // nur Erstattung, nur Kasse, nichts. EIGENE Werte - 300.000 Mark Gruendung, 40
        // Prozent Erstattung, also 120.000 -, gegruendet mit demselben Stand, damit die
        // Betraege an keiner Vorgabe haengen.
        record Fall(String name, int prozent, long kassengeld, String schluss) {
        }
        String vorrangTeil = "Ist sie weg, gilt zuerst: Steht spaeter im Protokoll eine Zeile mit"
                + " '(Kasse <konto>) ist beendet' - ausgezahlt oder mit eigener Anweisung -,"
                + " gilt nur jene; steht dort zur Kasse <konto> noch eine Zeile mit 'OB DIE"
                + " STADT WEG IST, IST UNGEWISS', gilt nur die letzte - hier ist dann nichts"
                + " zu tun. Massgeblich ist die Kasse, nicht Name oder Besitzer: Ein Name wird"
                + " nach dem Ende frei, und eine neue Stadt desselben Besitzers hat dieselbe"
                + " Erstattung. Sonst steht von Hand aus:";
        String erstattungTeil = " Erstattung 120000 Mark (FREISTADT_AUFGEGEBEN) an den"
                + " Besitzer <besitzer>.";
        String kassengeldTeil = " Kassengeld: Es zaehlt der Stand des Kontos der Stadt (Tabelle"
                + " kassen, spieler = '<konto>', Spalte mark) - was dort noch liegt; vor dem"
                + " Entfernen waren es 7000 Mark. Das dort abheben (STADTKASSE_ABGEHOBEN) und"
                + " dem Besitzer gutschreiben (STADTKASSE_AUSGEZAHLT).";
        List<Fall> faelle = List.of(
                new Fall("erstattung", 40, 7_000L, vorrangTeil + erstattungTeil
                        + kassengeldTeil),
                new Fall("nur-erstattung", 40, 0L, vorrangTeil + erstattungTeil),
                new Fall("nur-kassengeld", 0, 7_000L, vorrangTeil + kassengeldTeil),
                new Fall("nichts", 0, 0L, "Ist sie weg, ist nichts zu zahlen: Erstattung und"
                        + " Kassengeld waren beide 0."));
        for (Fall fall : faelle) {
            vorher();
            anna = new Spielerprobe("Anna", Spielerprobe.kennungAus(1),
                    FreistadtBefehle.RECHT, FreistadtBefehle.RECHT_GRUENDEN,
                    FreistadtBefehle.RECHT_AUFGEBEN)
                    .inWelt(Serverprobe.welt(WELT));
            Wirtschaftsstand eigen = new Wirtschaftsstand(Wirtschaftswerte.VORGABE
                    .mitFreistaedten(Freistadtwerte.VORGABE.mitGruendungspreis(300_000L)
                            .mitErstattung(fall.prozent())));
            boolean[] scharf = {false};
            SpeicherLager echtesLager = lager;
            // Nur das Entfernen der Stadtzeile wirft - UNGEWISS, ohne Grundstuecke.
            lagerImBuch = (de.freimarken.kern.BesitzLager) java.lang.reflect.Proxy
                    .newProxyInstance(de.freimarken.kern.BesitzLager.class.getClassLoader(),
                            new Class<?>[] {de.freimarken.kern.BesitzLager.class},
                            (stellvertreter, methode, werte) -> {
                                if (scharf[0] && methode.getName().equals("entfernen")) {
                                    throw new IllegalStateException("Die Datenbank antwortet"
                                            + " nicht");
                                }
                                try {
                                    return methode.invoke(echtesLager, werte);
                                } catch (java.lang.reflect.InvocationTargetException fehler) {
                                    throw fehler.getCause();
                                }
                            });
            probe(eigen, WELT).tippe("freistadt gruenden annastadt bestaetigen", anna);
            anna.vergessen();
            Parzelle stadt = lager.besitzIn(WELT, Art.FREISTADT).get(0);
            assertEquals(300_000L, stadt.preis(), "die Vorbereitung: der eigene Preis");
            stellDich(anna, stadt, 0, 0);
            if (fall.kassengeld() > 0L) {
                stadtkasse.einzahlen(stadt, fall.kassengeld(), Buchungsgrund.STADTKASSE_GEBUEHR);
            }
            scharf[0] = true;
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
            try {
                probe(eigen, WELT).tippe("freistadt aufgeben bestaetigen", anna);
            } finally {
                protokoll.removeHandler(faenger);
            }

            List<String> klagen = zeilen.stream()
                    .filter(satz -> satz.getLevel().intValue()
                            >= java.util.logging.Level.WARNING.intValue())
                    .map(satz -> satz.getLevel() + " " + satz.getMessage()).toList();
            assertEquals(1, klagen.size(), fall.name() + ": " + klagen);
            String zeile = klagen.get(0);
            String kopf = "SEVERE Freistadt annastadt (Kasse " + stadt.kasse() + ") liess sich"
                    + " nicht beenden - Schritt \"Stadtzeile entfernen\": IllegalStateException:"
                    + " Die Datenbank antwortet nicht. Geld ist keines geflossen. OB DIE STADT"
                    + " WEG IST, IST UNGEWISS - nachsehen, ob in der Tabelle parzellen noch eine"
                    + " Zeile mit kasse = '" + stadt.kasse() + "' steht (nicht nach der id 1 -"
                    + " sie kann nach einem Neustart der Datenbank neu vergeben sein). Steht"
                    + " sie, beendet ein neuer Versuch sie ganz und zahlt. ";
            assertEquals(kopf + fall.schluss()
                            .replace("<besitzer>", String.valueOf(anna.kennung()))
                            .replace("<konto>", String.valueOf(stadt.kasse()))
                            + " Schon entfernt: 0 Grundstueck(e) des Besitzers.", zeile,
                    fall.name());
            // Dieselbe Zusage noch einmal als REGEL und nicht als Wortlaut - sie soll eine
            // neue Formulierung ueberstehen: Den alten Schluss "ist sie weg, steht von Hand
            // aus" gibt es nicht mehr, und wo etwas zu zahlen war, nennt die Zeile die Kasse
            // als Merkmal [R8] und nur die Teile, die nicht 0 sind.
            assertFalse(zeile.contains("Ist sie weg, steht von Hand aus"), fall.name());
            if (fall.name().equals("nichts")) {
                assertFalse(zeile.contains("buchungen"), "nichts gebucht, nichts zu suchen");
                assertFalse(zeile.contains("von Hand"), "nichts zu zahlen");
                continue;
            }
            // [R8, Gutachten R7] Das Merkmal ist die KASSE - spaetere Zeilen zu ihr gehen
            // vor, mit dem Anker, den INFO- und GELD_HAENGT-Zeile tragen. Kein Buchungsgrund
            // mehr (eine neue Stadt desselben Besitzers bucht denselben). Erstattung und
            // Kassengeld stehen genau dann darin, wenn sie nicht 0 sind.
            assertTrue(zeile.contains("eine Zeile mit '(Kasse " + stadt.kasse()
                    + ") ist beendet'") && zeile.contains("steht dort zur Kasse "
                    + stadt.kasse() + " noch eine Zeile"), fall.name());
            assertFalse(zeile.contains("buchungen") || zeile.contains("grund = '"),
                    fall.name());
            assertEquals(fall.prozent() > 0, zeile.contains("Erstattung 120000 Mark"
                    + " (FREISTADT_AUFGEGEBEN) an den Besitzer " + anna.kennung()), fall.name());
            assertEquals(fall.kassengeld() > 0L, zeile.contains("(Tabelle kassen, spieler = '"
                    + stadt.kasse() + "', Spalte mark)"), fall.name());
        }
    }

    @Test
    @DisplayName("GESTOERT ohne Stoerung - ein Weg, den es heute nicht gibt - liest sich vorsichtig: der Teilsatz, nicht 'nichts geschehen'")
    void gestoertOhneStoerungIstVorsichtig() {
        // [R4, Gutachten R3 Fund 2; R5] Die Weiche fragt die Folge der Stoerung.
        // Fehlt die Stoerung, ist unbekannt, was geschah - dann verspricht der Satz nicht
        // "es ist nichts geschehen". Die Gegenrichtung: mit Stoerung beim Lesen.
        var sprache = Sprachprobe.spracheAusDemJar();
        var ohne = new Freistadtbuch.Endeentscheid(Freistadtbuch.Endebescheid.GESTOERT,
                java.util.Optional.empty(), 0L, 0L);
        assertEquals(List.of("&#d9564dDie Stadt liess sich nicht vollstaendig aufloesen -"
                        + " Geld ist dabei keines geflossen.", "&#a5b4bfVersuch es noch"
                        + " einmal. Klappt es wieder nicht, sag es dem Betreiber - was"
                        + " geschah, steht im Serverprotokoll."),
                Freistadttext.endeZeilen(sprache, ohne, "").stream().map(Sprachprobe::bild)
                        .toList());
        var nichtsEntfernt = new Freistadtbuch.Endeentscheid(
                Freistadtbuch.Endebescheid.GESTOERT, java.util.Optional.empty(), 0L, 0L,
                java.util.Optional.empty(), java.util.Optional.empty(),
                java.util.Optional.of(Freistadtbuch.Stoerung.beimLesen("Probe",
                        new IllegalStateException("Probe"))));
        assertEquals(List.of("&#d9564dDas ging gerade nicht - es ist nichts geschehen."
                        + " Versuch es noch einmal."),
                Freistadttext.endeZeilen(sprache, nichtsEntfernt, "").stream()
                        .map(Sprachprobe::bild).toList());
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

}
