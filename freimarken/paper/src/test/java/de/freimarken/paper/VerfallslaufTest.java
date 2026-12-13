package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.freimarken.kern.Feldgrenze;
import de.freimarken.kern.Freistadtbuch;
import de.freimarken.kern.Parzelle;
import de.freimarken.kern.SpeicherGrundstuecke;
import de.freimarken.kern.SpeicherKasse;
import de.freimarken.kern.SpeicherKosmetik;
import de.freimarken.kern.SpeicherLager;
import de.freimarken.kern.Speicherzug;
import de.freimarken.kern.Stadtkasse;
import de.freimarken.kern.Verfallswerte;
import de.freimarken.kern.Warpverzeichnis;
import de.freimarken.kern.Wirtschaftsstand;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zeitwerte;
import de.freimarken.kern.Zellquader;
import de.freimarken.kern.Zustand;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Der taegliche Verfall und die zwei Warnungen - ohne Server [Plan 16, Teil E5].
 *
 * <p>Die Uhr steht auf einem festen Tag; was sich bewegt, ist der BESUCHSTAG der Stadt.
 * Das ist der kuerzere Weg zu derselben Aussage: Eine Stadt, die vor 400 Tagen besucht
 * wurde, ist heute faellig - und eine Probe muss dafuer nicht 400 Tage warten.
 */
@DisplayName("Der Verfall der Geisterstaedte")
class VerfallslaufTest {

    private static final String STADTWELT = "freimarken:freistaedte";
    private static final Instant JETZT = Instant.parse("2026-11-17T12:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final UUID ANNA = Spielerprobe.kennungAus(1);
    private static final UUID BERT = Spielerprobe.kennungAus(2);

    private StellUhr uhr;
    private Wirtschaftsstand wirtschaft;
    private SpeicherLager lager;
    private SpeicherGrundstuecke grundstuecke;
    private Freistadtbuch buch;
    private Verfallslauf lauf;

    @BeforeAll
    static void serverStellen() {
        Serverprobe.einmalSetzen();
    }

    @BeforeEach
    void vorher() {
        Serverprobe.niemandMehrDa();
        uhr = new StellUhr(JETZT);
        wirtschaft = new Wirtschaftsstand(Wirtschaftswerte.VORGABE.mitZeit(
                new Zeitwerte(ZONE, Zeitwerte.VORGABE.takt(),
                        Zeitwerte.VORGABE.untaetigNach())));
        lager = new SpeicherLager();
        grundstuecke = new SpeicherGrundstuecke();
        buch = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                wirtschaft, new SpeicherKosmetik(), new Speicherzug());
        buch.gibGrundstuecke(grundstuecke);
        lauf = new Verfallslauf(buch, STADTWELT, uhr, wirtschaft,
                Sprachprobe.spracheAusDemJar(), java.util.logging.Logger
                        .getAnonymousLogger());
    }

    @Test
    @DisplayName("Eine laengst unbesuchte Stadt ohne Buerger VERFAELLT")
    void faelligeStadtVerfaellt() {
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2025, 1, 1));

        assertEquals(1, lauf.imTakt());

        assertEquals(Zustand.VERFALLEN,
                lager.finde(STADTWELT, stadt.x(), stadt.z()).orElseThrow().zustand());
    }

    @Test
    @DisplayName("Zweimal am selben Tag laeuft NICHT zweimal")
    void nurEinmalJeTag() {
        // Der billige Vortest. Der Takt schlaegt 1.440 Mal am Tag, und der Lauf geht
        // ueber ALLE Staedte einer Welt - ohne ihn waere das 1.440 Mal eine Liste.
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2025, 1, 1));
        assertEquals(1, lauf.imTakt());

        // Zweite Stadt, derselbe Tag: Der Lauf sieht sie heute nicht mehr.
        Parzelle zweite = gegruendet("bertstadt", BERT);
        lager.besuchSetzen(zweite.id(), LocalDate.of(2025, 1, 1));

        assertEquals(0, lauf.imTakt(), "heute ist er durch");
        assertEquals(Zustand.AKTIV,
                lager.finde(STADTWELT, zweite.x(), zweite.z()).orElseThrow().zustand());

        // Und morgen holt er sie.
        uhr.weiter(java.time.Duration.ofDays(1));
        assertEquals(1, lauf.imTakt());
    }

    @Test
    @DisplayName("Eine Stadt MIT Stadtbuerger verfaellt nie - auch unbesucht")
    void stadtMitBuergerBleibt() {
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2020, 1, 1));
        // BERT und nicht ANNA: Der Zuschnitt der Besitzerin macht keinen Buerger.
        grundstuecke.anlegen(STADTWELT, stadt.id(), Zellquader.eineZelle(
                buch.plan().ersteZelle(stadt.x()), buch.plan().ersteZelle(stadt.z())),
                BERT, 5_000L);

        assertEquals(0, lauf.imTakt());
        assertEquals(Zustand.AKTIV,
                lager.finde(STADTWELT, stadt.x(), stadt.z()).orElseThrow().zustand());
    }

    @Test
    @DisplayName("Mit abgeschaltetem Verfall laeuft nichts - und zwar SOFORT")
    void abgeschalteterVerfall() {
        // Aus dem HALTER und nicht aus einem Schnappschuss: Hier wird umgelegt, nachdem
        // der Lauf schon steht - genau wie bei einem /freimarken neuladen.
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2020, 1, 1));
        wirtschaft.uebernimm(wirtschaft.werte().mitFreistaedten(
                wirtschaft.werte().freistaedte().mitVerfall(
                        Verfallswerte.VORGABE.mitAn(false))));

        assertEquals(0, lauf.imTakt());
        assertEquals(Zustand.AKTIV,
                lager.finde(STADTWELT, stadt.x(), stadt.z()).orElseThrow().zustand());
    }

    @Test
    @DisplayName("Eine schon verfallene Stadt wird nicht noch einmal geschrieben")
    void verfalleneStadtNichtErneut() {
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2020, 1, 1));
        assertEquals(1, lauf.imTakt());

        uhr.weiter(java.time.Duration.ofDays(1));

        assertEquals(0, lauf.imTakt(),
                "VERFALLEN ist ein eigener Stand und nicht wieder FAELLIG - sonst"
                        + " leerte der Lauf taeglich den Zwischenspeicher fuer nichts");
    }

    @Test
    @DisplayName("Der Besitzer liest beim Beitritt die Warnung - und nur fuer SEINE Stadt")
    void warnungBeimBeitritt() {
        Parzelle meine = gegruendet("annastadt", ANNA);
        Parzelle fremde = gegruendet("bertstadt", BERT);
        // 310 Tage ohne Besuch: 55 bis zum Verfall, also in der ersten Warnstufe (60).
        lager.besuchSetzen(meine.id(), heute().minusDays(310));
        lager.besuchSetzen(fremde.id(), heute().minusDays(310));
        Spielerprobe anna = new Spielerprobe("Anna", ANNA);

        lauf.beimBeitritt(new org.bukkit.event.player.PlayerJoinEvent(anna.spieler(),
                net.kyori.adventure.text.Component.empty()));

        assertEquals(1, anna.chatBild().size(), anna.chatBild().toString());
        assertTrue(anna.chatBild().get(0).contains("annastadt"),
                anna.chatBild().get(0));
        assertTrue(anna.chatBild().get(0).contains("55"),
                "und die Resttage stehen drin: " + anna.chatBild().get(0));
        assertTrue(!anna.chatBild().get(0).contains("bertstadt"),
                "die Stadt eines anderen nicht");
    }

    @Test
    @DisplayName("Die zweite Stufe klingt ANDERS als die erste")
    void zweiteStufeKlingtAnders() {
        // Dass es zwei sind, ist der ganze Sinn von zwei Stufen: Wer zwei Wochen vorher
        // denselben Ton liest wie zwei Monate davor, liest ihn nicht mehr.
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), heute().minusDays(310));
        Spielerprobe frueh = new Spielerprobe("Anna", ANNA);
        lauf.beimBeitritt(beitritt(frueh));

        lager.besuchSetzen(stadt.id(), heute().minusDays(360));
        Spielerprobe spaet = new Spielerprobe("Anna", ANNA);
        lauf.beimBeitritt(beitritt(spaet));

        assertEquals(1, frueh.chatBild().size());
        assertEquals(2, spaet.chatBild().size(),
                "die dringende Stufe traegt eine zweite, graue Zeile mit dem Ausweg: "
                        + spaet.chatBild());
        assertTrue(!frueh.chatBild().get(0).equals(spaet.chatBild().get(0)),
                "und die erste Zeile ist eine andere");
    }

    @Test
    @DisplayName("Eine FAELLIGE Stadt warnt - auch bevor der erste Takt lief")
    void faelligeStadtWarntVorDemErstenTakt() {
        // GEMESSEN am 23.11.2026, und vorher ein Wurf: Der erste Spielzeittakt kommt
        // eine ganze Taktlaenge nach dem Start (ab Werk 60 s, einstellbar bis 600 s).
        // In diesem Fenster ist imTakt nie gelaufen, die Stadt steht also noch auf
        // FAELLIG - und beimBeitritt filtert nur AKTIV.
        //
        // KEIN lauf.imTakt() hier, und das ist der ganze Satz: Die Nachbarprobe
        // verfalleneStadtMeldetSich ruft es ausdruecklich und prueft damit den Zustand
        // DANACH. Genau dieser Aufruf hat den Fehler zweiundzwanzig Tage verdeckt.
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), heute().minusDays(400));
        Spielerprobe anna = new Spielerprobe("Anna", ANNA);

        lauf.beimBeitritt(beitritt(anna));

        assertEquals(2, anna.chatBild().size(),
                "die dringende Stufe mit ihren zwei Zeilen - vorher war es ein Wurf und"
                        + " der Spieler las gar nichts: " + anna.chatBild());
        assertTrue(anna.chatBild().get(0).contains("annastadt"),
                anna.chatBild().get(0));
        assertTrue(anna.chatBild().get(1).contains("Grundstueck"),
                "und der Ausweg: " + anna.chatBild().get(1));

        // DER WORTLAUT, NICHT NUR DER NAME [23.11.2026]: Bis hierher las FAELLIG die
        // dringende Stufe mit resttage = 0 - und ein gezaehlter Satz nimmt bei 0 die
        // MEHRZAHLform. Der Besitzer las "Deine Freistadt annastadt verfaellt in 0
        // Tagen!", und die drei Zusicherungen oben waren dabei alle erfuellt. Keine der
        // zwei ausgelieferten Formen von warnung-spaet meint diesen Fall; die Datei sagt
        // selbst, die Einzahlform stehe fuer den LETZTEN Tag.
        assertFalse(anna.chatBild().get(0).contains("0 Tagen"),
                "FAELLIG hat keine Resttage - eine Zahl im Satz ist hier immer falsch: "
                        + anna.chatBild().get(0));
        // Und der eigene Satz kommt wirklich an. Ohne diese Haelfte waere die Zeile
        // darueber auch erfuellt, wenn gar nichts mehr gesendet wuerde.
        assertTrue(anna.chatBild().get(0).contains("JETZT"),
                "der eigene Satz fuer FAELLIG kommt nicht an: " + anna.chatBild().get(0));

        // DIE GEGENRICHTUNG, auf derselben Stadt: Die dringende Stufe behaelt ihre Zahl.
        // Ohne sie waere die Probe auch gruen, wenn jemand {tage} ganz aus warnung-spaet
        // herausnimmt - dann waere "0 Tagen" nirgends mehr zu finden.
        lager.besuchSetzen(stadt.id(), heute().minusDays(360));
        Spielerprobe spaeter = new Spielerprobe("Anna", ANNA);
        lauf.beimBeitritt(beitritt(spaeter));

        assertTrue(spaeter.chatBild().get(0).contains("5 Tagen"),
                "die dringende Stufe muss ihre Resttage weiter nennen: "
                        + spaeter.chatBild().get(0));
    }

    @Test
    @DisplayName("Eine faellige Stadt verschluckt die Warnung der NAECHSTEN nicht")
    void eineFaelligeStadtVerschlucktDieNaechsteNicht() {
        // DIE GROESSERE HAELFTE DES SCHADENS, und eine Ein-Stadt-Probe findet sie nie:
        // Der Wurf verliess die Schleife ueber ALLE Staedte des Spielers. Wer drei
        // besass und eine faellige, verlor alle drei Warnungen - und im Protokoll stand
        // "liess sich nicht bauen", also suchte der Betreiber in der Sprachdatei.
        //
        // Die Namen sind mit Absicht so gewaehlt, dass die FAELLIGE zuerst kommt:
        // buch.staedte gibt nach Namen, und "aastadt" steht vor "bestadt". Mit der
        // umgekehrten Reihenfolge waere diese Probe auch vor der Behebung gruen gewesen.
        Parzelle faellig = gegruendet("aastadt", ANNA);
        Parzelle gewarnt = gegruendet("bestadt", ANNA);
        lager.besuchSetzen(faellig.id(), heute().minusDays(400));
        lager.besuchSetzen(gewarnt.id(), heute().minusDays(350));
        Spielerprobe anna = new Spielerprobe("Anna", ANNA);

        lauf.beimBeitritt(beitritt(anna));

        assertTrue(anna.chatBild().stream().anyMatch(z -> z.contains("aastadt")),
                "die faellige Stadt warnt: " + anna.chatBild());
        assertTrue(anna.chatBild().stream().anyMatch(z -> z.contains("bestadt")),
                "UND die naechste auch - vorher nahm der Wurf der ersten sie mit: "
                        + anna.chatBild());
    }

    @Test
    @DisplayName("Eine VERFALLENE Stadt meldet sich beim Beitritt - mit dem Ausweg")
    void verfalleneStadtMeldetSich() {
        // Ohne diese Zeile hielte ein Besitzer seine 400.000 Mark fuer verbrannt und
        // suchte den Betreiber.
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2020, 1, 1));
        lauf.imTakt();
        Spielerprobe anna = new Spielerprobe("Anna", ANNA);

        lauf.beimBeitritt(beitritt(anna));

        assertEquals(2, anna.chatBild().size(), anna.chatBild().toString());
        assertTrue(anna.chatBild().get(0).contains("verfallen"),
                anna.chatBild().get(0));
        assertTrue(anna.chatBild().get(1).contains("Guthaben"),
                "und dass nichts verloren ist: " + anna.chatBild().get(1));
    }

    @Test
    @DisplayName("Eine gesunde Stadt bekommt KEINE Zeile")
    void gesundeStadtSchweigt() {
        gegruendet("annastadt", ANNA);
        Spielerprobe anna = new Spielerprobe("Anna", ANNA);

        lauf.beimBeitritt(beitritt(anna));

        assertEquals(List.of(), anna.chatBild());
    }

    @Test
    @DisplayName("Laesst sich der Schmuck beim Verfall nicht raeumen, steht der FEHLERTYP im Protokoll")
    void schmuckfehlerImProtokoll() {
        // Der Kern faengt den Fehler, damit der Verfall steht, und gibt ihn heraus. Ohne
        // diese Zeile behielte die Stadt still ihren Schmuck - auch nach dem Wecken. Ein
        // NoClassDefFoundError ist die ausgetauschte Jar: Er darf nicht wie eine
        // Netzstoerung aussehen. Die Gegenrichtung: ohne Wurf keine Warnung.
        for (boolean wirft : List.of(true, false)) {
            vorher();
            de.freimarken.kern.Kosmetikattrappe kosmetik =
                    new de.freimarken.kern.Kosmetikattrappe();
            NoClassDefFoundError wurf = new NoClassDefFoundError("Probe");
            if (wirft) {
                kosmetik.wirft(de.freimarken.kern.Kosmetikattrappe.Methode.BEENDE_STADT, wurf);
            }
            Freistadtbuch eigenes = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                    new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                    Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                    wirtschaft, kosmetik, new Speicherzug());
            eigenes.gibGrundstuecke(grundstuecke);
            List<java.util.logging.LogRecord> zeilen = new java.util.ArrayList<>();
            java.util.logging.Logger protokoll = java.util.logging.Logger.getAnonymousLogger();
            protokoll.setUseParentHandlers(false);
            protokoll.addHandler(new java.util.logging.Handler() {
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
            });
            Verfallslauf eigener = new Verfallslauf(eigenes, STADTWELT, uhr, wirtschaft,
                    Sprachprobe.spracheAusDemJar(), protokoll);
            Parzelle stadt = gegruendet("annastadt", ANNA);
            lager.besuchSetzen(stadt.id(), LocalDate.of(2025, 1, 1));

            assertEquals(1, eigener.imTakt(), "verfallen ist sie so oder so");

            List<java.util.logging.LogRecord> warnungen = zeilen.stream()
                    .filter(satz -> satz.getLevel() == java.util.logging.Level.WARNING)
                    .toList();
            if (!wirft) {
                assertEquals(List.of(), warnungen, "ohne Wurf keine Warnung");
                continue;
            }
            assertEquals(1, warnungen.size(), zeilen.toString());
            String text = warnungen.get(0).getMessage();
            assertTrue(text.contains("NoClassDefFoundError: Probe"), "der Fehlertyp: " + text);
            assertTrue(text.contains("annastadt"), "die Stadt: " + text);
            assertTrue(text.contains(stadt.kasse().toString()),
                    "die Kasse, damit der Betreiber die Zeilen findet: " + text);
            assertTrue(text.contains("Bevor ihr Besitzer sie weckt, wird er noch einmal"
                    + " geraeumt"), "das Wecken holt es nach [37d]: " + text);
            assertEquals(wurf, warnungen.get(0).getThrown());
        }
    }

    @Test
    @DisplayName("43c-1 Warf das Raeumen des Schmucks beim Verfall, holt der Lauf es je Takt"
            + " nach, bis es gelingt - aber nie bei einer Stadt, die inzwischen wach ist")
    void schmuckWirdNachgeholt() {
        // Die Gegenrichtung ist die tragende: Eine geweckte Stadt hat ihren alten Schmuck
        // schon beim Wecken verloren [37d]; was sie jetzt traegt, ist neu gekauft.
        for (boolean wach : List.of(false, true)) {
            vorher();
            de.freimarken.kern.Kosmetikattrappe kosmetik =
                    new de.freimarken.kern.Kosmetikattrappe();
            kosmetik.wirft(de.freimarken.kern.Kosmetikattrappe.Methode.BEENDE_STADT,
                    new IllegalStateException("Probe"));
            Freistadtbuch eigenes = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                    new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                    Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                    wirtschaft, kosmetik, new Speicherzug());
            eigenes.gibGrundstuecke(grundstuecke);
            java.util.logging.Logger still = java.util.logging.Logger.getAnonymousLogger();
            still.setUseParentHandlers(false);
            Verfallslauf eigener = new Verfallslauf(eigenes, STADTWELT, uhr, wirtschaft,
                    Sprachprobe.spracheAusDemJar(), still);
            Parzelle stadt = gegruendet("annastadt", ANNA);
            lager.besuchSetzen(stadt.id(), LocalDate.of(2025, 1, 1));
            java.util.function.LongSupplier raeumen = () -> kosmetik.mitschrift().stream()
                    .filter(z -> z.equals("beendeStadt " + stadt.kasse())).count();

            assertEquals(1, eigener.imTakt(), "verfallen ist sie so oder so");
            assertEquals(1, raeumen.getAsLong(), "beim Verfall einmal versucht");
            assertEquals(0, eigener.imTakt(), "derselbe Tag");
            assertEquals(2, raeumen.getAsLong(), "der naechste Takt versucht es erneut");
            eigener.imTakt();
            assertEquals(2, raeumen.getAsLong(), "[43c-n] vergeblich: ein Takt Abstand");
            if (wach) {
                lager.zustandSetzen(stadt.id(), Zustand.AKTIV);
            }
            kosmetik.wirftNichtMehr(de.freimarken.kern.Kosmetikattrappe.Methode.BEENDE_STADT);
            eigener.imTakt();
            assertEquals(wach ? 2 : 3, raeumen.getAsLong(),
                    wach ? "eine wache Stadt raeumt kein Nachholen" : "jetzt gelingt es");
            eigener.imTakt();
            assertEquals(wach ? 2 : 3, raeumen.getAsLong(), "danach steht nichts mehr aus");
        }
    }

    @Test
    @DisplayName("47z-1 Bleibt das Nachholen des Schmucks vergeblich, steht beim Deckel des"
            + " Abstands genau EINE Warnung mit Fehlertyp - und der Wortlaut nennt den"
            + " wachsenden Abstand")
    void deckelzeileImVerfallslauf() {
        vorher();
        de.freimarken.kern.Kosmetikattrappe kosmetik = new de.freimarken.kern.Kosmetikattrappe();
        kosmetik.wirft(de.freimarken.kern.Kosmetikattrappe.Methode.BEENDE_STADT,
                new IllegalStateException("Probe"));
        Freistadtbuch eigenes = new Freistadtbuch(Feldgrenze.freistaedte(), lager,
                new SpeicherKasse(10_000_000L), new Stadtkasse(new SpeicherKasse(0L)),
                Warpverzeichnis.ausWelten(List.of("altfurt", "freistaedte")),
                wirtschaft, kosmetik, new Speicherzug());
        eigenes.gibGrundstuecke(grundstuecke);
        List<java.util.logging.LogRecord> zeilen = new java.util.ArrayList<>();
        java.util.logging.Logger protokoll = java.util.logging.Logger.getAnonymousLogger();
        protokoll.setUseParentHandlers(false);
        protokoll.addHandler(new java.util.logging.Handler() {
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
        });
        Verfallslauf eigener = new Verfallslauf(eigenes, STADTWELT, uhr, wirtschaft,
                Sprachprobe.spracheAusDemJar(), protokoll);
        Parzelle stadt = gegruendet("annastadt", ANNA);
        lager.besuchSetzen(stadt.id(), LocalDate.of(2025, 1, 1));
        for (int takt = 0; takt < 60; takt++) {
            eigener.imTakt();
        }
        List<String> warnungen = zeilen.stream()
                .filter(satz -> satz.getLevel() == java.util.logging.Level.WARNING)
                .map(java.util.logging.LogRecord::getMessage).toList();
        assertEquals(2, warnungen.size(), "die beim Verfall und die EINE am Deckel: "
                + warnungen);
        assertTrue(warnungen.get(0).contains("mit wachsendem Abstand erneut"), warnungen.get(0));
        assertFalse(warnungen.get(0).contains("jeden Takt"), warnungen.get(0));
        assertTrue(warnungen.get(1).contains("bleibt vergeblich"), warnungen.get(1));
        assertTrue(warnungen.get(1).contains("IllegalStateException"), warnungen.get(1));
        assertTrue(warnungen.get(1).contains("alle " + (Wachsabstand.HOECHSTENS + 1)
                + " Takte"), warnungen.get(1));
    }

    @Test
    @DisplayName("Die Zeile des Verfalls nennt die GEMESSENE Zeit ohne Besuch, nicht die Schwelle - am Tag der eingestellten Zone")
    void verfallszeileNenntDieGemesseneZeit() {
        // [R4, Messung M7] Bis R4 setzte die Zeile unbesucht-tage ein (ab Werk 365): Eine
        // Stadt, die seit dem 1.1.2025 niemand betrat, hiess am 17.11.2026 "seit 365 Tagen
        // unbesucht". Der zweite Fall liegt nach Mitternacht in Berlin und vor Mitternacht
        // in UTC - gezaehlt wird der Tag der eingestellten Zone, wie bei der Frist.
        Object[][] faelle = {
                {"2026-11-17T12:00:00Z", "seit 685 Tag(en)"},
                {"2026-11-17T23:30:00Z", "seit 686 Tag(en)"}};
        for (Object[] fall : faelle) {
            vorher();
            uhr = new StellUhr(Instant.parse((String) fall[0]));
            List<java.util.logging.LogRecord> zeilen = new java.util.ArrayList<>();
            java.util.logging.Logger protokoll = java.util.logging.Logger.getAnonymousLogger();
            protokoll.setUseParentHandlers(false);
            protokoll.addHandler(new java.util.logging.Handler() {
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
            });
            Verfallslauf eigener = new Verfallslauf(buch, STADTWELT, uhr, wirtschaft,
                    Sprachprobe.spracheAusDemJar(), protokoll);
            Parzelle stadt = gegruendet("annastadt", ANNA);
            lager.besuchSetzen(stadt.id(), LocalDate.of(2025, 1, 1));

            assertEquals(1, eigener.imTakt(), fall[0].toString());

            assertEquals(List.of("Freistadt annastadt ist VERFALLEN - " + fall[1]
                            + " unbesucht und ohne Stadtbuerger. Sie behaelt Feld, Name und"
                            + " Guthaben; ihr Besitzer weckt sie durch Betreten."),
                    zeilen.stream().map(java.util.logging.LogRecord::getMessage)
                            .filter(text -> text.contains("VERFALLEN")).toList(),
                    fall[0].toString());
        }
    }

    @Test
    @DisplayName("Ohne Buch und ohne Weltschluessel entsteht der Lauf nicht")
    void unbrauchbarerLaufWirft() {
        // Ein leerer Weltschluessel faende keine Staedte, und dann verfiele lautlos
        // nie eine - gebaut, gruen geprueft und im Spiel wirkungslos.
        assertThrows(IllegalArgumentException.class, () -> new Verfallslauf(null,
                STADTWELT, uhr, wirtschaft, Sprachprobe.spracheAusDemJar(),
                java.util.logging.Logger.getAnonymousLogger()));
        assertThrows(IllegalArgumentException.class, () -> new Verfallslauf(buch, "  ",
                uhr, wirtschaft, Sprachprobe.spracheAusDemJar(),
                java.util.logging.Logger.getAnonymousLogger()));
    }

    // --- Werkzeug -------------------------------------------------------------

    private org.bukkit.event.player.PlayerJoinEvent beitritt(Spielerprobe wer) {
        return new org.bukkit.event.player.PlayerJoinEvent(wer.spieler(),
                net.kyori.adventure.text.Component.empty());
    }

    private LocalDate heute() {
        return de.freimarken.kern.Tagesgrenze.tagVon(uhr.instant(), ZONE);
    }

    private Parzelle gegruendet(String name, UUID wer) {
        return buch.gruende(STADTWELT, wer, name, 99).stadt().orElseThrow();
    }

    /** Eine Uhr, die sich stellen laesst - dieselbe Bauart wie in {@code MietlaufTest}. */
    private static final class StellUhr extends Clock {

        private Instant jetzt;

        StellUhr(Instant anfang) {
            this.jetzt = anfang;
        }

        void weiter(java.time.Duration wie) {
            jetzt = jetzt.plus(wie);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException(
                    "Die Zone kommt aus den Zeitwerten");
        }

        @Override
        public Instant instant() {
            return jetzt;
        }
    }
}
