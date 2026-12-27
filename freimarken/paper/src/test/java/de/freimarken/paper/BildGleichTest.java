package de.freimarken.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import de.freimarken.kern.Besitzbuch;
import de.freimarken.kern.Richtung;
import de.freimarken.kern.Wirtschaftswerte;
import de.freimarken.kern.Zeitwerte;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Das Fundament, zeichengenau: Die ausgelieferte Vorlage erzeugt das HEUTIGE Bild.
 *
 * <p>Das ist der Preis fuer die Entscheidung des Betreibers, Farbe und Einzug mitten in den
 * Satz zu schreiben - und er wird hier bezahlt. Verglichen wird die ALT-Serialisierung und
 * nicht {@code Component.equals}: Die Baumform unterscheidet sich (ein Elternteil mit
 * Kindern gegen eine Kette von {@code append}), und nur das Bild zaehlt.
 *
 * <p><b>Das erwartete Bild entstand MASCHINELL und nicht aus einer zweiten Lesung.</b>
 * Jede Zeile wurde mit der Erwartung "ROT" geschrieben, der Probenlauf war rot, und der
 * tatsaechliche Wert kam aus der Fehlermeldung. Danach wurde jeder Wert gegen die vor dem
 * Umzug gemessene Tafel des Zweiges gegengelesen. Haette eine Hand das Bild aus der
 * Quellzeile abgeschrieben und daraus auch die Vorlagenzeile, verglichen zwei Kopien
 * desselben Irrtums - ein verlorenes fuehrendes Leerzeichen waere in beiden.
 *
 * <p>Sie faengt: ein verlorenes Leerzeichen, eine verschobene Spalte, eine falsche Farbe,
 * einen vertauschten Wert und zwei gegeneinander vertauschte Saetze - dann sind zwei
 * Zeilen rot.
 *
 * <p><b>Die Werte, die eingesetzt werden, kommen aus der Datei und nicht aus dieser
 * Probe</b>, wo es einen Schluessel dafuer gibt: {@code parzelle.gratis} und die beiden
 * Wortstuecke der Liste werden ueber {@link Sprache#wort} geholt. Damit haengen auch die
 * {@code Art.WORT}-Schluessel an einer Bildprobe, obwohl sie selbst keine Zeile haben
 * koennen.
 */
class BildGleichTest {

    /**
     * Eine Zeile der Tabelle.
     *
     * @param bild das {@code &}-Bild, wie es heute im Spiel ankommt
     */
    record Zeile(Satz schluessel, long anzahl, Einsatz werte, String bild) {

        /** Der Name, unter dem Probe 11b sie wiederfindet: Pfad und Anzahl. */
        String marke() {
            return schluessel.pfad() + "|" + anzahl;
        }

        @Override
        public String toString() {
            return marke();
        }
    }

    /** Die fuenf Werte einer Listenzeile - zwei davon duerfen LEER sein. */
    private static Einsatz listenzeile(Sprache sprache, String x, String z, String preis,
                                       String mitbauer, String gruppe) {
        return Einsatz.von("x", x)
                .mit("z", z)
                .mit("preis", preis)
                .mit("mitbauer", mitbauer)
                .mit("gruppe", gruppe);
    }

    /**
     * Die Zeit in den Zeilen des Blockbuchs.
     *
     * <p>Mit Uhrzeit, denn {@code blockbuch.zeit-muster} traegt Tag UND Stunde - anders
     * als {@code spielzeit.tag-muster}. Eine Protokollzeile ohne Uhrzeit beantwortet
     * "wann" nicht, und bei zwanzig Taten an einem Tag ist genau die Stunde die Angabe,
     * auf die es ankommt.
     */
    private static final LocalDateTime BLOCKBUCH_ZEIT =
            LocalDateTime.of(2026, 11, 9, 14, 30);

    private static List<Zeile> tabelle() {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        return List.of(
                // ParzellenBefehle:225-226 vor dem Umzug, gemessen am alten Zweig.
                new Zeile(MarkSatz.VERLAUF_ZEILE, 1L, Einsatz.keine()
                        .mit("zeit", "02.11. 14:37")
                        .mit("betrag", "-25.000 Mark")
                        .mit("grund", "Parzelle genommen")
                        .mit("stand", "25.000 Mark"),
                        "&#a5b4bf  02.11. 14:37  -25.000 Mark  Parzelle genommen"
                                + "  (Stand 25.000 Mark)"),

                // geteilt
                new Zeile(ParzellenSatz.BEZAHLT, 1L, Einsatz.von("betrag", sprache.betrag(25_000L)).mit("rest", sprache.betrag(75_000L)),
                        "&#a5b4bf  Bezahlt: 25.000 Mark · Rest: 75.000 Mark"),
                new Zeile(ParzellenSatz.RANG_WERBUNG, 1L, Einsatz.von("werbung", Wirtschaftswerte.VORGABE_RANG_WERBUNG),
                        "&#e3c57eMehr erlaubt ein hoeherer Rang."),

                // /parzelle info
                new Zeile(ParzellenSatz.INFO_GRUPPENBODEN, 1L, Einsatz.keine(),
                        "&#c6a15bGruppenboden - war einmal Weg"),
                new Zeile(ParzellenSatz.INFO_WEG, 1L, Einsatz.keine(),
                        "&#a5b4bfDu stehst auf einem Weg - der gehoert allen."),
                new Zeile(ParzellenSatz.INFO_MAUER, 1L, Einsatz.keine(),
                        "&#a5b4bfDu stehst auf einer Mauer - die gehoert zur Strasse."),
                new Zeile(ParzellenSatz.INFO_KOPF, 1L, Einsatz.von("x", "3").mit("z", "-4"),
                        "&#c6a15bParzelle 3/-4"),
                new Zeile(ParzellenSatz.INFO_AUSSERHALB, 1L, Einsatz.keine(),
                        "&#a5b4bf  ausserhalb der Markstadt - wird nicht vergeben"),
                new Zeile(ParzellenSatz.INFO_FREI, 1L, Einsatz.von("preis", sprache.betrag(25_000L)),
                        "&#a5b4bf  frei · &#73bf9625.000 Mark&#6e7a82 · /parzelle nehmen"),
                new Zeile(ParzellenSatz.INFO_FREI_AM_LIMIT, 1L, Einsatz.von("preis", sprache.betrag(25_000L)),
                        "&#a5b4bf  frei · 25.000 Mark"),
                new Zeile(ParzellenSatz.INFO_AM_LIMIT, 1L, Einsatz.von("anzahl", "1"),
                        "&#d9564d  Dein Rang erlaubt 1 Parzelle, und so viele hast du schon."),
                new Zeile(ParzellenSatz.INFO_AM_LIMIT, 2L, Einsatz.von("anzahl", "2"),
                        "&#d9564d  Dein Rang erlaubt 2 Parzellen, und so viele hast du schon."),
                new Zeile(ParzellenSatz.INFO_AM_LIMIT, 0L, Einsatz.von("anzahl", "0"),
                        "&#d9564d  Dein Rang erlaubt 0 Parzellen, und so viele hast du schon."),
                new Zeile(ParzellenSatz.INFO_EIGENTUEMER, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bf  Eigentuemer: &#edf1f3Anna"),
                new Zeile(ParzellenSatz.INFO_GEKAUFT_FUER, 1L, Einsatz.von("preis", sprache.betrag(25_000L)),
                        "&#a5b4bf  Gekauft fuer: &#edf1f325.000 Mark"),
                new Zeile(ParzellenSatz.INFO_MITBAUER, 1L, Einsatz.von("namen", "Bert, Cara"),
                        "&#a5b4bf  Mitbauer: &#edf1f3Bert, Cara"),
                new Zeile(ParzellenSatz.INFO_GRUPPE, 1L, Einsatz.von("anzahl", "3"),
                        "&#edf1f3  Teil einer Gruppe aus 3 Feldern"),
                new Zeile(ParzellenSatz.INFO_AUFTRENNEN_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82  /parzelle auftrennen        dieses Feld herausloesen"),
                new Zeile(ParzellenSatz.INFO_ZUSAMMENLEGEN_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82  /parzelle zusammenlegen <nord|ost|sued|west>"),

                // /parzelle nehmen
                new Zeile(ParzellenSatz.NEHMEN_ERTEILT, 1L, Einsatz.von("x", "3").mit("z", "-4"),
                        "&#73bf96Parzelle 3/-4 gehoert jetzt dir"),
                new Zeile(ParzellenSatz.NEHMEN_ERSTE_GRATIS, 1L, Einsatz.keine(),
                        "&#a5b4bf  Die erste ist gratis."),
                new Zeile(ParzellenSatz.NEHMEN_ANKUNFTSHAUS, 1L, Einsatz.keine(),
                        "&#e3c57eHier steht das Ankunftshaus - diese Parzelle ist nicht zu haben."),
                new Zeile(ParzellenSatz.NEHMEN_KEIN_BAULAND, 1L, Einsatz.keine(),
                        "&#d9564dHier ist kein Bauland - stell dich auf eine Parzelle."),
                new Zeile(ParzellenSatz.NEHMEN_SCHON_VERGEBEN, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dDie gehoert schon &#edf1f3Anna"),
                new Zeile(ParzellenSatz.NEHMEN_GRENZE, 1L, Einsatz.von("anzahl", "1"),
                        "&#d9564dDu hast schon 1 Parzelle - mehr erlaubt dein Rang nicht."),
                new Zeile(ParzellenSatz.NEHMEN_GRENZE, 2L, Einsatz.von("anzahl", "2"),
                        "&#d9564dDu hast schon 2 Parzellen - mehr erlaubt dein Rang nicht."),
                new Zeile(ParzellenSatz.NEHMEN_GRENZE, 0L, Einsatz.von("anzahl", "0"),
                        "&#d9564dDu hast schon 0 Parzellen - mehr erlaubt dein Rang nicht."),
                new Zeile(ParzellenSatz.NEHMEN_ZU_WENIG, 1L, Einsatz.von("betrag", sprache.betrag(25_000L)).mit("guthaben", sprache.betrag(1_000L)),
                        "&#d9564dDie kostet &#c6a15b25.000 Mark&#d9564d, du hast 1.000 Mark."),
                new Zeile(ParzellenSatz.NEHMEN_AUSSERHALB, 1L, Einsatz.von("von", "-8").mit("bis", "8").mit("vonz", "-6").mit("bisz", "6"),
                        "&#d9564dHier endet die Markstadt. Parzellen gibt es von -8/-6 bis 8"
                                + "/6."),
                new Zeile(ParzellenSatz.NEHMEN_SONST, 1L, Einsatz.von("bescheid", Besitzbuch.Bescheid.SCHON_IN_GRUPPE.name()),
                        "&#d9564dDas ging nicht: SCHON_IN_GRUPPE"),

                // /parzelle liste
                new Zeile(ParzellenSatz.LISTE_LEER, 1L, Einsatz.keine(),
                        "&#e3c57eDu hast noch keine Parzelle. Die erste ist gratis - /parzell"
                                + "e nehmen"),
                new Zeile(ParzellenSatz.LISTE_KOPF, 1L, Einsatz.von("anzahl", "1").mit("hoechstzahl", "4"),
                        "&#c6a15bDeine Parzellen (1 von 4)"),
                new Zeile(ParzellenSatz.LISTE_ZEILE, 1L, listenzeile(sprache, "0", "0", sprache.wort(ParzellenSatz.GRATIS, Einsatz.keine()), "", ""),
                        "&#a5b4bf  0/0 · gratis"),
                new Zeile(ParzellenSatz.LISTE_ZEILE, 1L, listenzeile(sprache, "1", "0", sprache.betrag(25_000L),
                        sprache.wort(ParzellenSatz.LISTE_MITBAUER,
                                Einsatz.von("anzahl", "1")), ""),
                        "&#a5b4bf  1/0 · 25.000 Mark · 1 Mitbauer"),
                new Zeile(ParzellenSatz.LISTE_ZEILE, 1L, listenzeile(sprache, "2", "0", sprache.betrag(50_000L), "",
                        sprache.wort(ParzellenSatz.LISTE_GRUPPE, Einsatz.keine())),
                        "&#a5b4bf  2/0 · 50.000 Mark · Gruppe"),
                new Zeile(ParzellenSatz.LISTE_NAECHSTE, 1L, Einsatz.von("betrag", sprache.betrag(25_000L)),
                        "&#6e7a82Die naechste kostet 25.000 Mark"),

                // Die neunzehn Bescheide
                new Zeile(ParzellenSatz.BESCHEID_ERTEILT, 1L, Einsatz.keine(),
                        "&#d9564dErledigt."),
                new Zeile(ParzellenSatz.BESCHEID_KEINE_PARZELLE, 1L, Einsatz.keine(),
                        "&#d9564dHier ist keine Parzelle."),
                new Zeile(ParzellenSatz.BESCHEID_NOCH_FREI, 1L, Einsatz.keine(),
                        "&#d9564dDiese Parzelle gehoert noch niemandem - nimm sie mit /parzel"
                                + "le nehmen."),
                new Zeile(ParzellenSatz.BESCHEID_NOCH_FREI_AM_LIMIT, 1L, Einsatz.von("anzahl", "1"),
                        "&#d9564dDiese Parzelle gehoert noch niemandem - aber dein Rang erlau"
                                + "bt 1 Parzelle, und so viele hast du schon."),
                new Zeile(ParzellenSatz.BESCHEID_NOCH_FREI_AM_LIMIT, 2L, Einsatz.von("anzahl", "2"),
                        "&#d9564dDiese Parzelle gehoert noch niemandem - aber dein Rang erlau"
                                + "bt 2 Parzellen, und so viele hast du schon."),
                new Zeile(ParzellenSatz.BESCHEID_NOCH_FREI_AM_LIMIT, 0L, Einsatz.von("anzahl", "0"),
                        "&#d9564dDiese Parzelle gehoert noch niemandem - aber dein Rang erlau"
                                + "bt 0 Parzellen, und so viele hast du schon."),
                new Zeile(ParzellenSatz.BESCHEID_SCHON_VERGEBEN, 1L, Einsatz.keine(),
                        "&#d9564dDie gehoert schon jemandem."),
                new Zeile(ParzellenSatz.BESCHEID_AUSSERHALB, 1L, Einsatz.keine(),
                        "&#d9564dDas liegt ausserhalb der Markstadt."),
                new Zeile(ParzellenSatz.BESCHEID_GRENZE_ERREICHT, 1L, Einsatz.von("anzahl", "1"),
                        "&#d9564dDein Rang erlaubt 1 Parzelle, und so viele hast du schon."),
                new Zeile(ParzellenSatz.BESCHEID_GRENZE_ERREICHT, 2L, Einsatz.von("anzahl", "2"),
                        "&#d9564dDein Rang erlaubt 2 Parzellen, und so viele hast du schon."),
                new Zeile(ParzellenSatz.BESCHEID_GRENZE_ERREICHT, 0L, Einsatz.von("anzahl", "0"),
                        "&#d9564dDein Rang erlaubt 0 Parzellen, und so viele hast du schon."),
                new Zeile(ParzellenSatz.BESCHEID_ZU_WENIG_MARK, 1L, Einsatz.keine(),
                        "&#d9564dDein Guthaben reicht nicht."),
                new Zeile(ParzellenSatz.BESCHEID_NICHT_EIGENTUEMER, 1L, Einsatz.keine(),
                        "&#d9564dDas darf nur der Eigentuemer."),
                new Zeile(ParzellenSatz.BESCHEID_SCHON_EINGETRAGEN, 1L, Einsatz.keine(),
                        "&#d9564dSteht schon auf der Liste."),
                new Zeile(ParzellenSatz.BESCHEID_NICHT_EINGETRAGEN, 1L, Einsatz.keine(),
                        "&#d9564dStand gar nicht auf der Liste."),
                new Zeile(ParzellenSatz.BESCHEID_TEIL_EINER_GRUPPE, 1L, Einsatz.keine(),
                        "&#d9564dDie Parzelle gehoert zu einer Gruppe - das geht nur ueber di"
                                + "e ganze Gruppe."),
                new Zeile(ParzellenSatz.BESCHEID_NACHBAR_FREI, 1L, Einsatz.keine(),
                        "&#d9564dDort drueben ist keine Parzelle vergeben."),
                new Zeile(ParzellenSatz.BESCHEID_NACHBAR_FREMD, 1L, Einsatz.keine(),
                        "&#d9564dDie Nachbarparzelle gehoert jemand anderem."),
                new Zeile(ParzellenSatz.BESCHEID_SCHON_IN_GRUPPE, 1L, Einsatz.keine(),
                        "&#d9564dDie beiden gehoeren zu zwei verschiedenen Grundstuecken. Tre"
                                + "nne eines auf und haenge die Felder einzeln an."),
                new Zeile(ParzellenSatz.BESCHEID_SCHON_ZUSAMMEN, 1L, Einsatz.keine(),
                        "&#d9564dDie beiden sind schon dasselbe Grundstueck."),
                new Zeile(ParzellenSatz.BESCHEID_GRUPPE_ZU_GROSS, 1L, Einsatz.von("anzahl", "1"),
                        "&#d9564dDein Rang erlaubt hoechstens 1 Feld je Gruppe."),
                new Zeile(ParzellenSatz.BESCHEID_GRUPPE_ZU_GROSS, 2L, Einsatz.von("anzahl", "2"),
                        "&#d9564dDein Rang erlaubt hoechstens 2 Felder je Gruppe."),
                new Zeile(ParzellenSatz.BESCHEID_GRUPPE_ZU_GROSS, 0L, Einsatz.von("anzahl", "0"),
                        "&#d9564dDein Rang erlaubt hoechstens 0 Felder je Gruppe."),
                new Zeile(ParzellenSatz.BESCHEID_KEINE_GRUPPE, 1L, Einsatz.keine(),
                        "&#d9564dHier ist keine Gruppe."),
                new Zeile(ParzellenSatz.BESCHEID_AUF_DEM_WEG, 1L, Einsatz.keine(),
                        "&#d9564dStell dich auf das Feld, das du meinst - nicht auf den Weg."),
                new Zeile(ParzellenSatz.BESCHEID_HAELT_ZUSAMMEN, 1L, Einsatz.keine(),
                        "&#d9564dDieses Feld haelt dein Grundstueck zusammen. Loese erst eine"
                                + "s am Rand heraus."),

                // Grundsteuer [06.12.2026, B1] - Neukaufsperre, Abhebesperre, Einloggen
                new Zeile(MarkSatz.STEUERSCHULD_BEITRITT, 1L, Einsatz.von("schuld", sprache.betrag(1_500L)),
                        "&#d9564dDu hast Grundsteuerschuld: 1.500 Mark. Bis sie bezahlt ist, kannst du nichts Neues kaufen.\n&#a5b4bfBegleichen: /steuer zahlen - sonst nimmt sie die naechste Erhebung aus deinem Guthaben."),
                new Zeile(MarkSatz.STEUERSCHULD_KAUF, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, kaufst du beim Bund nichts.\n&#a5b4bfSpenden und Reisen gehen weiter. Begleichen: /steuer zahlen"),
                new Zeile(MarkSatz.STEUERSCHULD_MIETE, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, laufen deine Mieten nicht weiter: Jede faellige Miete zaehlt wie ein Zahlungsausfall, nach der Frist wird geraeumt.\n&#a5b4bfAufgelaufene Mietschuld nachzahlen geht weiter. Begleichen: /steuer zahlen"),
                new Zeile(ParzellenSatz.BESCHEID_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, kannst du nichts Neues kaufen.\n&#a5b4bfBegleichen: /steuer zahlen"),
                new Zeile(WerderSatz.ABSAGE_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, kannst du nichts Neues kaufen.\n&#a5b4bfBegleichen: /steuer zahlen"),
                new Zeile(WolkeSatz.ABSAGE_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, kannst du nichts Neues kaufen.\n&#a5b4bfBegleichen: /steuer zahlen"),
                new Zeile(FreistadtSatz.STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, kannst du nichts Neues kaufen.\n&#a5b4bfBegleichen: /steuer zahlen"),
                new Zeile(FreistadtSatz.GRUNDSTUECK_STADT_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDeine Stadt hat Grundsteuerschuld - bis sie bezahlt ist, bietest du keine Grundstuecke an.\n&#a5b4bfZuruecknehmen geht weiter. Begleichen: /steuer zahlen, aus der Stadtkasse."),
                new Zeile(FreistadtSatz.GRUNDSTUECK_STADT_GESPERRT, 1L, Einsatz.keine(),
                        "&#d9564dDie Stadt dieses Grundstuecks hat Grundsteuerschuld - bis sie bezahlt ist, verkauft ihr Besitzer nichts."),
                new Zeile(FreistadtSatz.KASSE_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDeine Stadt hat Grundsteuerschuld - solange hebt niemand aus ihrer Kasse ab.\n&#a5b4bfEinzahlen geht weiter. Der Besitzer der Stadt begleicht sie mit /steuer zahlen, soweit die Kasse reicht."),
                new Zeile(FreistadtSatz.STADTRECHT_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDeine Stadt hat Grundsteuerschuld - bis sie bezahlt ist, kauft sie kein Stadtrecht.\n&#a5b4bfBegleichen: /steuer zahlen, aus der Stadtkasse."),

                // /steuer und /steuer zahlen [07.12.2026]
                new Zeile(MarkSatz.STEUER_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDeine Grundsteuer"),
                new Zeile(MarkSatz.STEUER_ABGESCHALTET, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Grundsteuer ist abgeschaltet - es wird nichts erhoben."),
                new Zeile(MarkSatz.STEUER_FELDER, 1L, Einsatz.von("anzahl", 3L).mit("satz", sprache.betrag(1_000L)).mit("betrag", sprache.betrag(2_000L)),
                        "&#a5b4bfParzellen und Felder: 3, das erste frei - je &#c6a15b1.000 Mark&#a5b4bf, zusammen &#c6a15b2.000 Mark"),
                new Zeile(MarkSatz.STEUER_INSELN, 1L, Einsatz.von("anzahl", 1L).mit("satz", sprache.betrag(1_500L)).mit("betrag", sprache.betrag(1_500L)),
                        "&#a5b4bfMeerinseln: 1 - je &#c6a15b1.500 Mark&#a5b4bf, zusammen &#c6a15b1.500 Mark"),
                new Zeile(MarkSatz.STEUER_WOLKEN, 1L, Einsatz.von("anzahl", 2L).mit("satz", sprache.betrag(0L)).mit("betrag", sprache.betrag(0L)),
                        "&#a5b4bfWolken: 2 - je &#c6a15b0 Mark&#a5b4bf, zusammen &#c6a15b0 Mark"),
                new Zeile(MarkSatz.STEUER_KEIN_BESITZ, 1L, Einsatz.keine(),
                        "&#a5b4bfDu besitzt nichts, was Grundsteuer kostet."),
                new Zeile(MarkSatz.STEUER_SUMME, 1L, Einsatz.von("betrag", sprache.betrag(3_500L)).mit("tag", sprache.muster(MarkSatz.STEUER_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-14"))),
                        "&#a5b4bfJe Woche: &#c6a15b3.500 Mark&#a5b4bf - naechste Erhebung am 14.12.2026."),
                new Zeile(MarkSatz.STEUER_SUMME_NULL, 1L, Einsatz.keine(),
                        "&#a5b4bfJe Woche zahlst du fuer deinen Besitz nichts."),
                new Zeile(MarkSatz.STEUER_SCHULD, 1L, Einsatz.von("schuld", sprache.betrag(1_500L)),
                        "&#d9564dOffene Schuld: 1.500 Mark - bis sie bezahlt ist, kaufst du nichts Neues.&#a5b4bf Begleichen: /steuer zahlen"),
                new Zeile(MarkSatz.STEUER_SCHULDFREI, 1L, Einsatz.keine(),
                        "&#a5b4bfKeine offene Schuld."),
                new Zeile(MarkSatz.STEUER_STADT, 1L, Einsatz.von("stadt", "Neustadt").mit("zellen", 10L).mit("betrag", sprache.betrag(500L)),
                        "&#a5b4bfFreistadt &#edf1f3Neustadt&#a5b4bf: 10 belegte Zellen - je Woche &#c6a15b500 Mark&#a5b4bf aus der Stadtkasse, keine Schuld."),
                new Zeile(MarkSatz.STEUER_STADT_SCHULD, 1L, Einsatz.von("stadt", "Neustadt").mit("zellen", 10L).mit("betrag", sprache.betrag(500L)).mit("schuld", sprache.betrag(500L)),
                        "&#a5b4bfFreistadt &#edf1f3Neustadt&#a5b4bf: 10 belegte Zellen - je Woche &#c6a15b500 Mark&#a5b4bf.\n&#d9564dOffene Schuld der Stadt: 500 Mark - kein Abheben, kein Stadtrecht.&#a5b4bf Begleichen: /steuer zahlen"),
                new Zeile(MarkSatz.STEUER_ZAHLEN_NICHTS, 1L, Einsatz.keine(),
                        "&#a5b4bfWeder du noch deine Staedte haben Grundsteuerschuld."),
                new Zeile(MarkSatz.STEUER_ZAHLEN_BEZAHLT, 1L, Einsatz.von("betrag", sprache.betrag(1_500L)),
                        "&#73bf96Grundsteuerschuld bezahlt: 1.500 Mark. Du kannst wieder kaufen."),
                new Zeile(MarkSatz.STEUER_ZAHLEN_REST, 1L, Einsatz.von("betrag", sprache.betrag(600L)).mit("rest", sprache.betrag(900L)),
                        "&#a5b4bfBezahlt: 600 Mark.&#d9564d Offen bleiben 900 Mark - dein Guthaben reicht nicht, bis dahin kaufst du nichts Neues."),
                new Zeile(MarkSatz.STEUER_ZAHLEN_LEER, 1L, Einsatz.von("rest", sprache.betrag(900L)),
                        "&#d9564dDein Guthaben ist leer - offen bleiben 900 Mark, bis dahin kaufst du nichts Neues."),
                new Zeile(MarkSatz.STEUER_ZAHLEN_STADT_BEZAHLT, 1L, Einsatz.von("stadt", "Neustadt").mit("betrag", sprache.betrag(500L)),
                        "&#73bf96Freistadt &#edf1f3Neustadt&#73bf96: 500 Mark aus der Stadtkasse bezahlt - Abheben und Stadtrecht gehen wieder."),
                new Zeile(MarkSatz.STEUER_ZAHLEN_STADT_REST, 1L, Einsatz.von("stadt", "Neustadt").mit("betrag", sprache.betrag(200L)).mit("rest", sprache.betrag(300L)),
                        "&#a5b4bfFreistadt &#edf1f3Neustadt&#a5b4bf: 200 Mark aus der Stadtkasse bezahlt.&#d9564d Offen bleiben 300 Mark - zahle in die Stadtkasse ein und versuche es noch einmal."),
                new Zeile(MarkSatz.STEUER_ZAHLEN_STADT_LEER, 1L, Einsatz.von("stadt", "Neustadt").mit("rest", sprache.betrag(500L)),
                        "&#d9564dFreistadt &#edf1f3Neustadt&#d9564d: Die Stadtkasse ist leer - offen bleiben 500 Mark. Zahle ein und versuche es noch einmal."),
                new Zeile(MarkSatz.STEUER_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/steuer zeigt die Grundsteuer eines Spielers - auf der Konsole gibt es keine."),
                new Zeile(MarkSatz.STEUER_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDie Grundsteuer ist gerade nicht erreichbar - versuche es gleich noch einmal."),

                // /mark - Stand und Verlauf
                new Zeile(MarkSatz.STAND, 1L, Einsatz.von("betrag", sprache.betrag(25_000L)),
                        "&#a5b4bfDu hast &#c6a15b25.000 Mark&#a5b4bf."),
                new Zeile(MarkSatz.VERLAUF_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82/mark verlauf zeigt die letzten Buchungen."),
                new Zeile(MarkSatz.VERLAUF_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfNoch keine Buchungen."),
                new Zeile(MarkSatz.VERLAUF_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDeine letzten Buchungen"),

                // Was mehrere Zweige von /parzelle teilen. Die vier Taten kommen
                // ueber Sprache.wort aus der Datei - damit haengen auch sie an
                // einer Bildprobe, obwohl ein Art.WORT selbst keine Zeile hat.
                new Zeile(ParzellenSatz.NICHT_IN_DER_MARKSTADT, 1L, Einsatz.keine(),
                        "&#d9564dParzellen gibt es nur in der Markstadt."),
                new Zeile(ParzellenSatz.STEHT_NICHT_AUF, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("tat",
                        sprache.wort(ParzellenSatz.TAT_NICHTS_AUFGEGEBEN, Einsatz.keine())),
                        "&#d9564dDu stehst nicht auf Parzelle 3/-4. Nichts aufgegeben."),
                new Zeile(ParzellenSatz.STEHT_NICHT_AUF, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("tat",
                        sprache.wort(ParzellenSatz.TAT_NICHTS_ZUSAMMENGELEGT, Einsatz.keine())),
                        "&#d9564dDu stehst nicht auf Parzelle 3/-4. Nichts zusammengelegt."),
                new Zeile(ParzellenSatz.STEHT_NICHT_AUF, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("tat",
                        sprache.wort(ParzellenSatz.TAT_NICHTS_HERAUSGELOEST, Einsatz.keine())),
                        "&#d9564dDu stehst nicht auf Parzelle 3/-4. Nichts herausgeloest."),
                new Zeile(ParzellenSatz.STEHT_NICHT_AUF, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("tat",
                        sprache.wort(ParzellenSatz.TAT_NICHTS_AUFGETRENNT, Einsatz.keine())),
                        "&#d9564dDu stehst nicht auf Parzelle 3/-4. Nichts aufgetrennt."),

                // /parzelle mitbauer
                new Zeile(ParzellenSatz.MITBAUER_KEINE_PARZELLE, 1L, Einsatz.keine(),
                        "&#d9564dHier ist keine vergebene Parzelle."),
                new Zeile(ParzellenSatz.MITBAUER_KOPF, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("namen",
                        sprache.wort(ParzellenSatz.MITBAUER_NIEMAND, Einsatz.keine())),
                        "&#c6a15bMitbauer auf 3/-4: &#edf1f3niemand"),
                new Zeile(ParzellenSatz.MITBAUER_BEFEHLE, 1L, Einsatz.keine(),
                        "&#6e7a82/parzelle mitbauer hinzu <name> · weg <name>"),
                new Zeile(ParzellenSatz.MITBAUER_UNBEKANNT, 1L, Einsatz.keine(),
                        "&#d9564dDen kenne ich nicht. Er muss einmal auf dem Server gewesen sein."),
                new Zeile(ParzellenSatz.MITBAUER_HINZU_ERTEILT, 1L, Einsatz.von("name", "Bert"),
                        "&#73bf96Bert darf hier jetzt bauen."),
                new Zeile(ParzellenSatz.MITBAUER_SCHON_DRIN, 1L, Einsatz.von("name", "Bert"),
                        "&#e3c57eBert darf hier ohnehin bauen."),
                new Zeile(ParzellenSatz.MITBAUER_NIEMAND_MIT_DEM_NAMEN, 1L, Einsatz.keine(),
                        "&#d9564dSteht hier niemand mit dem Namen - /parzelle mitbauer zeigt die Liste."),
                new Zeile(ParzellenSatz.MITBAUER_WEG_ERTEILT, 1L, Einsatz.von("name", "Bert"),
                        "&#73bf96Bert darf hier nicht mehr bauen."),
                new Zeile(ParzellenSatz.MITBAUER_NICHT_DRIN, 1L, Einsatz.von("name", "Bert"),
                        "&#e3c57eBert stand gar nicht auf der Liste."),

                // /parzelle aufgeben - die Warnung ist EIN Satz mit drei Zeilen
                new Zeile(ParzellenSatz.AUFGEBEN_NICHT_DEINE, 1L, Einsatz.keine(),
                        "&#d9564dDas ist nicht deine Parzelle."),
                new Zeile(ParzellenSatz.AUFGEBEN_GRUPPE, 1L, Einsatz.keine(),
                        "&#d9564dDie Parzelle gehoert zu einer Gruppe - erst /parzelle auftrennen."),
                new Zeile(ParzellenSatz.AUFGEBEN_WARNUNG, 1L, Einsatz.von("x", "3").mit("z", "-4"),
                        "&#e3c57eParzelle 3/-4 aufgeben?\n&#a5b4bf  Es gibt kein Geld zurueck, und gebaut blei"
                                + "bt stehen.\n&#d9564d  /parzelle aufgeben bestaetigen 3 -4"),
                new Zeile(ParzellenSatz.AUFGEBEN_ERTEILT, 1L, Einsatz.von("x", "3").mit("z", "-4"),
                        "&#73bf96Parzelle 3/-4 ist wieder frei."),

                // /parzelle zusammenlegen - die Warnung ist EIN Satz mit fuenf Zeilen
                new Zeile(ParzellenSatz.ZUSAMMENLEGEN_WARNUNG, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("nachbar-x", "3")
                        .mit("nachbar-z", "-5")
                        .mit("betrag", sprache.betrag(10_000L))
                        .mit("guthaben", sprache.betrag(25_000L)),
                        "&#e3c57eParzelle 3/-4 mit 3/-5 zusammenlegen?\n&#a5b4bf  Gebuehr: &#c6a15b10.000 Mark&#a5b4bf · d"
                                + "u hast 25.000 Mark\n"
                                        + "&#a5b4bf  Der Weg dazwischen wird dein Bauland.\n&#a5b4bf"
                                + "  Beim Auftrennen kommt er zurueck - und raeumt alles weg, was da"
                                + "nn\n&#a5b4bf  darauf steht."),
                new Zeile(ParzellenSatz.ZUSAMMENLEGEN_ZU_WENIG, 1L, Einsatz.keine(),
                        "&#d9564d  Dein Guthaben reicht nicht."),
                new Zeile(ParzellenSatz.ZUSAMMENLEGEN_BESTAETIGEN, 1L, Einsatz.von("richtung", Richtung.NORD.wort()).mit("x", "3")
                        .mit("z", "-4"),
                        "&#e3c57e  /parzelle zusammenlegen nord bestaetigen 3 -4"),
                new Zeile(ParzellenSatz.ZUSAMMENLEGEN_ERTEILT, 1L, Einsatz.von("anzahl", "2"),
                        "&#73bf96Ein Grundstueck aus 2 Feldern."),

                // /parzelle auftrennen - ganz und feldweise
                new Zeile(ParzellenSatz.AUFTRENNEN_ALLES_WARNUNG, 1L, Einsatz.von("anzahl", "3"),
                        "&#e3c57eGrundstueck aus 3 Feldern ganz auftrennen?\n&#a5b4bf  ALLE Wege zwischen den "
                                + "Feldern kommen zurueck. Geld gibt es keines zurueck.\n"
                                        + "&#a5b4bf  Fuer ei"
                                + "n einzelnes Feld: stell dich darauf und nimm /parzelle auftrennen"
                                + " ohne \"alles\"."),
                new Zeile(ParzellenSatz.AUFTRENNEN_ALLES_BESTAETIGEN, 1L, Einsatz.von("x", "3").mit("z", "-4"),
                        "&#d9564d  /parzelle auftrennen alles bestaetigen 3 -4"),
                new Zeile(ParzellenSatz.AUFTRENNEN_ALLES_ABSCHAETZEN, 1L, Einsatz.keine(),
                        "&#a5b4bf  Ein grosses Grundstueck - was dabei verschwindet, wird erst"
                                + " auf Wunsch gezaehlt:\n&#d9564d  /parzelle auftrennen alles"
                                + " abschaetzen"),
                new Zeile(ParzellenSatz.AUFTRENNEN_FELD_ABSCHAETZEN, 1L, Einsatz.keine(),
                        "&#a5b4bf  Ein grosses Stueck Weg - was dabei verschwindet, wird erst"
                                + " auf Wunsch gezaehlt:\n&#d9564d  /parzelle auftrennen"
                                + " abschaetzen"),
                new Zeile(ParzellenSatz.AUFWAND_FEHLER, 1L, Einsatz.keine(),
                        "&#d9564d  Die Abschaetzung liess sich nicht beenden. Es hat sich"
                                + " nichts geaendert - sag einem Operator Bescheid."),
                new Zeile(ParzellenSatz.AUFTRENNEN_ERTEILT, 1L, Einsatz.von("anzahl", "3"),
                        "&#73bf96Aufgetrennt - 3 eigenstaendige Parzellen."),
                new Zeile(ParzellenSatz.AUFTRENNEN_WEG_KOMMT_ZURUECK, 1L, Einsatz.keine(),
                        "&#a5b4bf  Der Weg dorthin kommt zurueck. Geld gibt es keines zurueck."),
                new Zeile(ParzellenSatz.AUFTRENNEN_FELD_WARNUNG_ZWEI, 1L, Einsatz.von("anzahl", "2"),
                        "&#e3c57eGrundstueck aus 2 Feldern auftrennen?\n&#a5b4bf  Es hat nur zwei Felder - ein"
                                + "es allein geht nicht heraus, also wird\n"
                                        + "&#a5b4bf  es ganz aufgetrennt."),
                new Zeile(ParzellenSatz.AUFTRENNEN_FELD_WARNUNG, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("anzahl", "3"),
                        "&#e3c57eDas Feld 3/-4 aus dem Grundstueck herausloesen?\n&#a5b4bf  Die anderen 3 Feld"
                                + "er bleiben ein Grundstueck."),
                new Zeile(ParzellenSatz.AUFTRENNEN_FELD_BESTAETIGEN, 1L, Einsatz.von("x", "3").mit("z", "-4"),
                        "&#d9564d  /parzelle auftrennen bestaetigen 3 -4"),
                new Zeile(ParzellenSatz.AUFTRENNEN_FELD_ERTEILT, 1L, Einsatz.von("x", "3").mit("z", "-4").mit("anzahl", "3"),
                        "&#73bf96Feld 3/-4 herausgeloest - das Grundstueck hat noch 3 Felder."),

                // Die Abschaetzung. Die drei gezaehlten Saetze brauchen je drei
                // Zeilen - eins, viele und die NULL. Bei 0 sendet der Sendeort gar
                // nichts; dass der Satz selbst dann die Mehrzahlform mit einer 0
                // ergaebe, haelt diese Zeile fest.
                new Zeile(ParzellenSatz.AUFWAND_VERSCHWINDET, 1L, Einsatz.von("anzahl", "1"),
                        "&#d9564d  Dabei verschwindet 1 Block von der Flaeche."),
                new Zeile(ParzellenSatz.AUFWAND_VERSCHWINDET, 2L, Einsatz.von("anzahl", "2"),
                        "&#d9564d  Dabei verschwinden 2 Bloecke von der Flaeche."),
                new Zeile(ParzellenSatz.AUFWAND_VERSCHWINDET, 0L, Einsatz.von("anzahl", "0"),
                        "&#d9564d  Dabei verschwinden 0 Bloecke von der Flaeche."),
                new Zeile(ParzellenSatz.AUFWAND_VERFUELLT, 1L, Einsatz.von("anzahl", "1"),
                        "&#a5b4bf  1 Fehlstelle wird wieder gefuellt."),
                new Zeile(ParzellenSatz.AUFWAND_VERFUELLT, 2L, Einsatz.von("anzahl", "2"),
                        "&#a5b4bf  2 Fehlstellen werden wieder gefuellt."),
                new Zeile(ParzellenSatz.AUFWAND_VERFUELLT, 0L, Einsatz.von("anzahl", "0"),
                        "&#a5b4bf  0 Fehlstellen werden wieder gefuellt."),
                new Zeile(ParzellenSatz.AUFWAND_NICHTS, 1L, Einsatz.keine(),
                        "&#a5b4bf  Auf der Wegflaeche steht nichts - es geht nichts verloren."),
                new Zeile(ParzellenSatz.ABKLINGZEIT, 1L, Einsatz.von("anzahl", "1"),
                        "&#a5b4bfEinen Augenblick - die Abschaetzung liest jeden Block ueber dem Weg. No"
                                + "ch 1 Sekunde."),
                new Zeile(ParzellenSatz.ABKLINGZEIT, 2L, Einsatz.von("anzahl", "2"),
                        "&#a5b4bfEinen Augenblick - die Abschaetzung liest jeden Block ueber dem Weg. No"
                                + "ch 2 Sekunden."),
                new Zeile(ParzellenSatz.ABKLINGZEIT, 0L, Einsatz.von("anzahl", "0"),
                        "&#a5b4bfEinen Augenblick - die Abschaetzung liest jeden Block ueber dem Weg. No"
                                + "ch 0 Sekunden."),

                // Die Bodenarbeit. Zwei Zeilen zu EINEM Schluessel, je eine fuer
                // eines der beiden Wortstuecke - sonst haengt eines von ihnen an
                // keiner Bildprobe.
                new Zeile(ParzellenSatz.BODEN_GELUNGEN, 1L, Einsatz.von("gelungen",
                        sprache.wort(ParzellenSatz.BODEN_WEG_IST_BAULAND, Einsatz.keine())).mit("anzahl", "623"),
                        "&#a5b4bf  Der Weg dazwischen ist Bauland (623 Bloecke geaendert)."),
                new Zeile(ParzellenSatz.BODEN_GELUNGEN, 1L, Einsatz.von("gelungen",
                        sprache.wort(ParzellenSatz.BODEN_WEG_IST_ZURUECK, Einsatz.keine())).mit("anzahl", "448"),
                        "&#a5b4bf  Der Weg ist zurueck (448 Bloecke geaendert)."),
                new Zeile(ParzellenSatz.BODEN_FEHLER, 1L, Einsatz.keine(),
                        "&#d9564d  Der Boden liess sich nicht aendern. Die Parzellen stimmen - sag einem"
                                + " Operator Bescheid."),

                // Bauschritt 3: /tpa, /tpahere, /tpaccept, /tpdeny. ANNA fragt, BERT
                // wird gefragt - zwei verschiedene Namen, weil jeder Satz dieses
                // Bereichs den des ANDEREN traegt.
                new Zeile(AnfragenSatz.NIEMAND, 1L, Einsatz.keine(),
                        "&#a5b4bfEs fragt niemand."),
                new Zeile(AnfragenSatz.FRAGE_NICHT_DA, 1L, Einsatz.von("name", "Bert"),
                        "&#d9564dBert ist nicht da."),
                new Zeile(AnfragenSatz.FRAGE_BEI_DIR, 1L, Einsatz.keine(),
                        "&#a5b4bfDu bist schon bei dir."),
                new Zeile(AnfragenSatz.FRAGE_GEBRAUCH_ZU_DIR, 1L, Einsatz.keine(),
                        "&#a5b4bfMit /tpa und dem Namen eines Spielers fragst du, ob du zu ihm kommen darfst."),
                new Zeile(AnfragenSatz.FRAGE_GEBRAUCH_HIERHER, 1L, Einsatz.keine(),
                        "&#a5b4bfMit /tpahere und dem Namen eines Spielers laedst du ihn zu dir ein."),
                new Zeile(AnfragenSatz.FRAGE_STEHT_NOCH, 1L, Einsatz.von("name", "Bert"),
                        "&#a5b4bfDiese Anfrage an Bert steht noch."),
                new Zeile(AnfragenSatz.FRAGE_GESTELLT, 1L, Einsatz.von("name", "Bert"),
                        "&#a5b4bfAngefragt bei Bert - er oder sie muss zustimmen."),
                new Zeile(AnfragenSatz.FRAGE_EINGELADEN, 1L, Einsatz.von("name", "Anna"),
                        "&#c6a15bAnna laedt dich ein zu kommen."),
                new Zeile(AnfragenSatz.FRAGE_MOECHTE_KOMMEN, 1L,
                        Einsatz.von("name", "Anna"),
                        "&#c6a15bAnna moechte zu dir kommen."),
                new Zeile(AnfragenSatz.FRAGE_HINWEIS, 1L, Einsatz.keine(),
                        "&#a5b4bf/tpaccept zum Annehmen, /tpdeny zum Ablehnen. Die Anfrage laeuft nach einer Minute ab."),
                new Zeile(AnfragenSatz.ANNEHMEN_FRAGENDER_WEG, 1L, Einsatz.keine(),
                        "&#d9564dWer gefragt hatte, ist nicht mehr da."),
                new Zeile(AnfragenSatz.ANNEHMEN_DU_KOMMST, 1L, Einsatz.von("name", "Anna"),
                        "&#73bf96Du kommst zu Anna."),
                new Zeile(AnfragenSatz.ANNEHMEN_ER_KOMMT, 1L, Einsatz.von("name", "Anna"),
                        "&#73bf96Anna kommt zu dir."),
                new Zeile(AnfragenSatz.ANNEHMEN_QUITTUNG_DU_KOMMST, 1L,
                        Einsatz.von("name", "Bert"),
                        "&#73bf96Bert hat angenommen - du kommst."),
                new Zeile(AnfragenSatz.ANNEHMEN_QUITTUNG_ER_KOMMT, 1L,
                        Einsatz.von("name", "Bert"),
                        "&#73bf96Bert hat angenommen und kommt zu dir."),
                // Die Zahlen sind NACKT, ohne Tausenderpunkt - darum steht in der
                // Mehrzahlform die 1000 und nicht noch eine 2.
                new Zeile(AnfragenSatz.ANNEHMEN_WEITERE, 1L, Einsatz.von("anzahl", "1"),
                        "&#a5b4bfEs warten noch 1 Anfrage."),
                new Zeile(AnfragenSatz.ANNEHMEN_WEITERE, 2L, Einsatz.von("anzahl", "1000"),
                        "&#a5b4bfEs warten noch 1000 Anfragen."),
                new Zeile(AnfragenSatz.ANNEHMEN_WEITERE, 0L, Einsatz.von("anzahl", "0"),
                        "&#a5b4bfEs warten noch 0 Anfragen."),
                new Zeile(AnfragenSatz.ABLEHNEN_ABGELEHNT, 1L, Einsatz.von("anzahl", "1"),
                        "&#a5b4bf1 Anfrage abgelehnt."),
                new Zeile(AnfragenSatz.ABLEHNEN_ABGELEHNT, 2L,
                        Einsatz.von("anzahl", "1000"),
                        "&#a5b4bf1000 Anfragen abgelehnt."),
                new Zeile(AnfragenSatz.ABLEHNEN_ABGELEHNT, 0L, Einsatz.von("anzahl", "0"),
                        "&#a5b4bf0 Anfragen abgelehnt."),
                // /freimarken spielzeit - Einzug, Spaltenbreite und Farbe stehen seit dem
                // 04.11.2026 IM Satz. Die erwarteten Bilder kommen aus dem ROTEN Lauf von
                // SpielzeitBefehleTest 33a-33h, der VOR dem Umzug gegen den committeten
                // Stand lief. Die eingesetzten Werte holt diese Tafel ueber Sprache#wort
                // und Sprache#muster aus derselben Datei - damit haengen auch die acht
                // Art.WORT und das Art.MUSTER dieses Bereichs an einer Bildprobe.,
                new Zeile(SpielzeitSatz.KOPF_SELBST, 1L,
                        Einsatz.keine(),
                        "&#c6a15bDeine Spielzeit"),
                new Zeile(SpielzeitSatz.KOPF_FREMD, 1L,
                        Einsatz.von("name", "Anna"),
                        "&#c6a15bSpielzeit von Anna"),
                new Zeile(SpielzeitSatz.HEUTE, 1L,
                        Einsatz.von("dauer", sprache.wort(SpielzeitSatz.DAUER_MINUTEN,
                                Einsatz.von("minuten", "10")))
                        .mit("tag", sprache.muster(SpielzeitSatz.TAG_MUSTER)
                                .format(LocalDate.of(2026, 11, 3)))
                        .mit("zone", Zeitwerte.VORGABE_ZONE.getId()),
                        "&#a5b4bf  heute   10 min   (03.11.2026, Tagesgrenze Europe/Berlin)"),
                new Zeile(SpielzeitSatz.GESAMT, 1L,
                        Einsatz.von("dauer", sprache.wort(SpielzeitSatz.DAUER_MINUTEN,
                                Einsatz.von("minuten", "10"))),
                        "&#a5b4bf  gesamt  10 min"),
                // Die Spalte: "taetig" ist wie "gesamt" sechs Zeichen lang, also ZWEI
                // Leerzeichen - die Dauer beginnt in allen drei Zeilen in Spalte 11.
                // Genau das haelt diese Zeile fest; eine Zaehlung der Zeilen wuerde ein
                // verrutschtes Leerzeichen nie sehen.
                new Zeile(SpielzeitSatz.TAETIG, 1L,
                        Einsatz.von("dauer", sprache.wort(SpielzeitSatz.DAUER_MINUTEN,
                                Einsatz.von("minuten", "6")))
                        .mit("heute", sprache.wort(SpielzeitSatz.DAUER_MINUTEN,
                                Einsatz.von("minuten", "4")))
                        .mit("prozent", "60"),
                        "&#a5b4bf  taetig  6 min   (4 min heute, 60 % der Zeit)"),
                new Zeile(SpielzeitSatz.ZUSTAND_UNTAETIG, 1L,
                        Einsatz.von("dauer", sprache.wort(SpielzeitSatz.DAUER_MINUTEN,
                                Einsatz.von("minuten", "12")))
                        .mit("grenze", "10"),
                        "&#a5b4bf  wird gerade NICHT gezaehlt - untaetig seit 12 min, gezaehlt wird bis 10 min. Ein Schritt oder ein Tastendruck zaehlt wieder."),
                new Zeile(SpielzeitSatz.ZUSTAND_GEZAEHLT, 1L,
                        Einsatz.von("menge", sprache.wort(SpielzeitSatz.DAUER_SEKUNDEN,
                                Einsatz.von("sekunden", "0")))
                        .mit("abstand", sprache.wort(
                                SpielzeitSatz.ZUSTAND_ABSTAND_TAKT,
                                Einsatz.von("takt", "60")))
                        .mit("abwesenheit", sprache.wort(
                                SpielzeitSatz.ZUSTAND_ABWESENHEIT,
                                Einsatz.von("pfad", Zeitwerte.PFAD_UNTAETIG))),
                        "&#a5b4bf  wird gezaehlt - die letzten 0 s sind noch nicht geschrieben, das geschieht alle 60 s. Abwesenheit zaehlt auf diesem Server mit (zeit.untaetig-minuten: 0)."),
                new Zeile(SpielzeitSatz.HINWEIS, 1L,
                        Einsatz.keine(),
                        "&#a5b4bf  Gezaehlt wird erst seit dem Einbau dieser Messung - Spielstunden von davor stehen nirgends, jeder faengt bei 0 an."),
                new Zeile(SpielzeitSatz.NICHT_LESBAR, 1L,
                        Einsatz.keine(),
                        "&#a5b4bf  Die Spielzeit ist gerade nicht lesbar - gezaehlt wird trotzdem. Sag einem Operator Bescheid."),
                new Zeile(SpielzeitSatz.KEINE_KONSOLE, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDie Konsole spielt nicht. /freimarken spielzeit <spieler> nennt die Zeit eines anwesenden Spielers."),
                new Zeile(SpielzeitSatz.NICHT_DA, 1L,
                        Einsatz.von("name", "Anna"),
                        "&#d9564dAnna ist nicht da. Gezeigt werden kann nur die Spielzeit eines anwesenden Spielers."),

                // Bauschritt 5, erster Teil: das Reisen selbst - Reise und
                // Aufwaermzeit. Die erwarteten Bilder kommen aus dem ROTEN Lauf von
                // SendewegTest 33ac bis 33ae, der VOR dem Umzug gegen den committeten
                // Stand lief, und sind dort mit denselben Zeichen noch einmal
                // festgenagelt.
                //
                // {ziel} ist ZWEIERLEI gefuellt, und das ist Absicht: "kornmark" dort,
                // wo nur ein Weltname ankommen kann, und "Bert" dort, wo auch ein
                // SPIELERNAME ankommt (/tpaccept - dann liest der Reisende den Namen
                // des anderen). Ein Satz, der nur zu einem Weltnamen passte, faellt so
                // auf.
                new Zeile(ReiseSatz.SCHON_DA, 1L, Einsatz.von("ziel", "kornmark"),
                        "&#a5b4bfDu bist schon in der Welt kornmark."),
                new Zeile(ReiseSatz.KEIN_PLATZ_AM_ERSCHEINUNGSPUNKT, 1L,
                        Einsatz.von("ziel", "kornmark"),
                        "&#d9564dIn der Welt kornmark ist am Erscheinungspunkt kein Platz zum Stehen. Das ist nichts, was du beheben kannst - melde es."),
                // Die fuenf Hindernisse. Zwei von ihnen unterscheiden sich in GENAU
                // EINEM Wort (Welthoehe gegen Weltgrenze), und eines sagt "nicht MEHR"
                // statt "nicht" - drei Stellen, an denen ein Abschreiben ohne Zeugen
                // stillschweigend angleicht.
                new Zeile(ReiseSatz.HINDERNIS_WELT_NICHT_GELADEN, 1L, Einsatz.keine(),
                        "&#d9564dDorthin geht es nicht mehr - die Welt ist nicht geladen."),
                // [R53] Nur noch FREMDE Reittiere - das eigene Stallpferd reist mit.
                new Zeile(ReiseSatz.HINDERNIS_ZU_PFERD, 1L, Einsatz.keine(),
                        "&#d9564dSteig erst ab - mitreisen kann nur dein eigenes Pferd aus dem Stall."),
                new Zeile(ReiseSatz.HINDERNIS_AUSSERHALB_DER_WELTHOEHE, 1L,
                        Einsatz.keine(),
                        "&#d9564dDorthin geht es nicht - der Ort liegt ausserhalb der Welthoehe."),
                new Zeile(ReiseSatz.HINDERNIS_AUSSERHALB_DER_WELTGRENZE, 1L,
                        Einsatz.keine(),
                        "&#d9564dDorthin geht es nicht - der Ort liegt ausserhalb der Weltgrenze."),
                new Zeile(ReiseSatz.HINDERNIS_KEIN_PLATZ_MEHR, 1L, Einsatz.keine(),
                        "&#d9564dDort ist kein Platz zum Stehen mehr."),
                // Die zwei Zutrittssaetze. Sie gehoeren NICHT zu den fuenf
                // Hindernissen darueber: Jene sagen, dass es dort gerade nicht
                // geht, diese, dass es fuer DICH nicht geht. rang-zu-niedrig traegt
                // {ziel}, und {ziel} ist bei /tpa ein SPIELERname - darum steht dort
                // Bert und nicht kornmark. nur-fuer-mitglieder nennt nur {welt} [37d].
                new Zeile(ReiseSatz.ZUTRITT_NUR_FUER_MITGLIEDER, 1L,
                        Einsatz.von("welt", "Vogtei - Farmwelt der Foerderer"),
                        "&#d9564dDiese Reise geht nicht - Vogtei - Farmwelt der Foerderer"
                                + " steht nur Mitgliedern offen. Eine Mitgliedschaft gibt es im"
                                + " Shop der Spielerseite."),
                new Zeile(ReiseSatz.ZUTRITT_RANG_ZU_NIEDRIG, 1L,
                        Einsatz.von("ziel", "Bert").mit("rang", "siedler"),
                        "&#d9564dReiseziel Bert: Das geht noch nicht - diese Welt verlangt den Rang siedler."),
                new Zeile(ReiseSatz.LEINE_REISST, 1L, Einsatz.keine(),
                        "&#e3c57eAngeleinte Tiere bleiben zurueck - eine Leine reisst beim Weltwechsel."),
                new Zeile(ReiseSatz.NICHT_GEKLAPPT, 1L, Einsatz.von("ziel", "Bert"),
                        "&#d9564dReiseziel Bert: Die Reise hat nicht geklappt."),
                // Die Abklingzeit ist der EINZIGE gezaehlte Satz dieses Bereichs. Die
                // Mehrzahlform steht mit der DREI da und nicht mit einer groesseren
                // Zahl: ZWISCHEN_ZWEI_REISEN sind drei Sekunden, mehr kann der
                // aufgerundete Rest nicht sein. Die Null kann im Spiel nicht ankommen -
                // ihre Wache sitzt in Reise.zuSchnellHintereinander -, aber sie steht
                // hier, weil Probe 11b sie verlangt und weil sie festhaelt, was eine 0
                // ergaebe: die Mehrzahlform, und nicht etwa eine erfundene dritte.
                new Zeile(ReiseSatz.ABKLINGZEIT, 1L, Einsatz.von("anzahl", "1"),
                        "&#a5b4bfEinen Augenblick - noch 1 Sekunde."),
                new Zeile(ReiseSatz.ABKLINGZEIT, 2L, Einsatz.von("anzahl", "3"),
                        "&#a5b4bfEinen Augenblick - noch 3 Sekunden."),
                new Zeile(ReiseSatz.ABKLINGZEIT, 0L, Einsatz.von("anzahl", "0"),
                        "&#a5b4bfEinen Augenblick - noch 0 Sekunden."),
                // Die Reisekosten [06.12.2026]: {preis} kommt fertig mit Waehrung.
                new Zeile(ReiseSatz.KOSTEN_ZU_WENIG_GELD, 1L,
                        Einsatz.von("preis", "250 Mark").mit("ziel", "Kornmark"),
                        "&#d9564dReiseziel Kornmark: Die Reise kostet dich 250 Mark - so viel"
                                + " hast du nicht."),
                new Zeile(ReiseSatz.KOSTEN_ANDERER_ZAHLT_NICHT, 1L,
                        Einsatz.von("wer", "Bert"), "&#d9564dDie Reise geht nicht los -"
                                + " Bert kann den eigenen Anteil nicht bezahlen."),
                new Zeile(ReiseSatz.KOSTEN_BEZAHLT, 1L, Einsatz.von("preis", "250 Mark"),
                        "&#a5b4bfDie Reise hat dich 250 Mark gekostet."),
                new Zeile(ReiseSatz.KOSTEN_ERSTATTET, 1L, Einsatz.von("preis", "250 Mark"),
                        "&#a5b4bfDu bekommst die 250 Mark zurueck."),
                // Die Wartezeit traegt ZWEI Werte. Die Sekunden kommen aus
                // Aufwaermzeit.DAUER und nicht aus der Datei - darum stehen sie hier als
                // eingesetzter Wert und nicht als Wort im erwarteten Bild.
                new Zeile(ReiseSatz.WARTEZEIT, 1L,
                        Einsatz.von("sekunden", "3").mit("ziel", "Bert"),
                        "&#a5b4bfReiseziel Bert: Nach 3 Sekunden geht es los - bis dahin stehen bleiben."),
                new Zeile(ReiseSatz.ABBRUCH_BEWEGT, 1L, Einsatz.von("ziel", "Bert"),
                        "&#d9564dReiseziel Bert: Bewegt - die Reise ist abgebrochen."),
                new Zeile(ReiseSatz.ABBRUCH_SCHADEN, 1L, Einsatz.von("ziel", "Bert"),
                        "&#d9564dReiseziel Bert: Schaden genommen - die Reise ist abgebrochen."),

                // Bauschritt 5, zweiter Teil: die zwei BEFEHLE des Reisens. Die
                // erwarteten Bilder kommen aus dem ROTEN Lauf von SendewegTest 33af und
                // 33ag, der VOR dem Umzug gegen den committeten Stand lief.
                //
                // ZWEI dieser vier Zeilen sind MEHRZEILIG, und das ist der Gewinn dieses
                // Zuges: Bei warp.ziele stehen drei Chatzeilen in einem Schluessel, bei
                // warp.kein-ziel zwei. Damit ist der ZEILENBAU festgenagelt und nicht nur
                // die Farbe - wer eine Umbruchmarke aus der Vorlage nimmt, bekommt hier
                // eine rote Zeile und nicht im Spiel eine zusammengeschobene Auskunft.
                //
                // {liste} kommt hier FERTIG herein, so wie der Zweig sie uebergibt, und
                // die zwei Trenner sind darin verschieden: zwei Leerzeichen in der
                // Auskunft, Komma und Leerzeichen in der Absage. Dass die Trenner selbst
                // aus der Datei kommen, haelt SendewegTest 33af - es ruft die reine
                // Methode, die sie holt.
                new Zeile(ReiseSatz.WARP_ZIELE, 1L,
                        Einsatz.von("liste", "markstadt  kornmark  nether"),
                        "&#c6a15bReiseziele\n&#edf1f3markstadt  kornmark  nether\n&#a5b4bf/warp <ziel> - "
                                + "oder durch ein Tor in den Torhaeusern."),
                // {eingabe} ist der GETIPPTE Name. Hier steht ein Farbtag darin, und
                // genau das ist die Zusicherung: Er kommt als TEXT an. Wuerde der Wert
                // vor dem Parsen in die Zeichenkette gespleisst, stuende hier ein roter
                // Name ohne die Zeichen - und ein Spieler koennte seinen eigenen Chat
                // faerben.
                new Zeile(ReiseSatz.WARP_KEIN_ZIEL, 1L,
                        Einsatz.von("eingabe", "<red>boese</red>")
                        .mit("liste", "markstadt, kornmark, nether"),
                        "&#d9564dDorthin geht keine Reise: <red>boese</red>\n&#a5b4bfMoeglich sind: "
                                + "markstadt, kornmark, nether"),
                // KLEIN geschrieben, und das ist Absicht: Hier kommt der AUFGELOESTE Name
                // an und nicht die Eingabe. Dass der Zweig wirklich den aufgeloesten
                // uebergibt, haelt AufrufstelleTest 34r mit /warp KORNMARK.
                new Zeile(ReiseSatz.WARP_WELT_FEHLT, 1L, Einsatz.von("welt", "kornmark"),
                        "&#d9564dDie Welt kornmark gibt es gerade nicht."),
                new Zeile(ReiseSatz.ZURUECK_KEIN_ORT_GEMERKT, 1L, Einsatz.keine(),
                        "&#a5b4bfEs ist kein Ort gemerkt - du bist noch nirgends gewesen, wohin"
                                + " es zurueckgeht."),

                // Bauschritt 6, erster Zug: der Handbalken der Schutzwache. Die
                // erwarteten Bilder kommen aus dem ROTEN Lauf von SendewegTest
                // 33aj, der VOR dem Umzug gegen den committeten Stand lief - dort
                // stehen dieselben Zeichen ein zweites Mal.
                //
                // Die ERSTEN VIER Art.HANDBALKEN des Projekts, und damit die
                // ersten Zeilen dieser Tabelle, bei denen ein zweiter Zeilenbau
                // gar nicht moeglich ist: Eine Umbruchmarke darin ist schon beim
                // Laden eine Klage.
                new Zeile(WacheSatz.SCHUTZ_WEG_UND_MAUER, 1L, Einsatz.keine(),
                        "&#e3c57eWeg und Mauer gehoeren allen"),
                new Zeile(WacheSatz.SCHUTZ_PARZELLE_FREI, 1L, Einsatz.keine(),
                        "&#e3c57eDiese Parzelle ist frei - /parzelle nehmen"),
                new Zeile(WacheSatz.SCHUTZ_AUSSERHALB, 1L, Einsatz.keine(),
                        "&#e3c57eHier endet die Markstadt"),
                // Der Farbwechsel MITTEN im Satz, und das Leerzeichen davor: Es
                // gehoert zum roten Stueck. Hinter dem Wechsel saehe der Spieler
                // dasselbe, diese Zeile aber nicht - genau dafuer vergleicht sie
                // die Alt-Serialisierung und nicht den Baum.
                new Zeile(WacheSatz.SCHUTZ_FREMDE_PARZELLE, 1L,
                        Einsatz.von("eigentuemer", "Bert"),
                        "&#d9564dDiese Parzelle gehoert &#edf1f3Bert"),

                // Teil C: die drei Handbalken des Ladenschutzes. DERSELBE Aufbau wie
                // fremde-parzelle darueber - Absage rot, der fremde Name weiss: Ein
                // Spieler soll die zwei als dieselbe Art von Auskunft lesen.
                //
                // BEIDE Werte in der ersten Zeile, und der Name des Standes steht
                // VORN: In einer Markthalle stehen die Staende nebeneinander, und wer
                // nur "der Laden von Anna" liest, raet, an welchem er gerade greift.
                new Zeile(WacheSatz.SCHUTZ_FREMDER_LADEN, 1L,
                        Einsatz.von("laden", "halle-1").mit("mieter", "Anna"),
                        "&#d9564dhalle-1 ist der Laden von &#edf1f3Anna"),
                // GELB wie parzelle-frei und mit dem Weg darin: Hier darf AUCH niemand
                // bauen, aber es gibt etwas zu tun. Eine Absage ohne Ausweg liest sich
                // wie ein Fehler.
                new Zeile(WacheSatz.SCHUTZ_LADEN_FREI, 1L, Einsatz.keine(),
                        "&#e3c57eDieser Stand ist frei - /laden mieten"),
                // ROT und OHNE Behauptung darueber, wem der Stand gehoert: Bei einer
                // stummen Datenbank weiss das niemand, und beide anderen Zeilen waeren
                // erfunden.
                new Zeile(WacheSatz.SCHUTZ_LADEN_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Markthalle ist gerade nicht nachsehbar - versuch es noch"
                                + " einmal."),
                // ROT und OHNE Ausweg, anders als laden-frei: Diese Kiste ist nicht zu
                // mieten und nicht freizugeben. Ein "frag das Team" stuende hier als
                // Aufforderung, die das Team nicht erfuellen kann.
                new Zeile(WacheSatz.SCHUTZ_EINRICHTUNG, 1L, Einsatz.keine(),
                        "&#d9564dDiese Kiste gehoert zur Stadt"),

                // --- Die Stadtwache [11.11.2026] ----------------------------------
                // GELB fuer die vier Lagen, in denen niemand etwas falsch gemacht hat,
                // ROT fuer die beiden, die eine fremde Sache oder einen Ausfall nennen -
                // dieselbe Teilung wie oben bei Parzelle und Laden.
                //
                // Zwei davon tragen KEINEN Ausweg, und das ist Absicht: In der Leere
                // wird nie jemand bauen duerfen, und das Ankunftsfeld ist nicht zu
                // gruenden. Ein erfundener Ausweg waere dort schlimmer als keiner.
                new Zeile(WacheSatz.SCHUTZ_STADT_LEERE, 1L, Einsatz.keine(),
                        "&#e3c57eZwischen den Staedten gehoert nichts niemandem - und gebaut"
                                + " wird hier nicht"),
                new Zeile(WacheSatz.SCHUTZ_STADT_AUSSERHALB, 1L, Einsatz.keine(),
                        "&#e3c57eHier enden die Freistaedte"),
                new Zeile(WacheSatz.SCHUTZ_ANKUNFTSFELD, 1L, Einsatz.keine(),
                        "&#e3c57eDas Ankunftsfeld gehoert allen - deine eigene Stadt gruendest"
                                + " du mit /freistadt gruenden"),
                // Die verfallene Stadt [Teil E5]. EIN EIGENER Balken und nicht
                // stadt-frei: Jener sagt "hier ist noch nichts, gruende" - eine Luege
                // ueber ein Feld, das vergeben ist.
                new Zeile(WacheSatz.SCHUTZ_STADT_VERFALLEN, 1L, Einsatz.keine(),
                        "&#d9564dDiese Stadt ist verfallen - hier baut niemand.&#a5b4bf Gehoert"
                                + " sie dir, bleib einen Augenblick: Sie wacht von"
                                + " selbst wieder auf."),
                // Aussenring der Ausbaustufe [07.12.2026, C1].
                new Zeile(WacheSatz.SCHUTZ_STADT_AUSBAU, 1L, Einsatz.keine(),
                        "&#d9564dHier ist noch Aussenring - die Stadt hat diese Flaeche noch"
                                + " nicht ausgebaut.&#a5b4bf /freistadt ausbau"),
                new Zeile(WacheSatz.SCHUTZ_STADT_FREI, 1L, Einsatz.keine(),
                        "&#e3c57eDieses Stadtfeld ist frei - /freistadt gruenden"),
                // ZWEI Werte und zwei Farbwechsel - derselbe Aufbau wie
                // fremde-parzelle, nur dass hier auch der NAME der Stadt steht. Mit ihm
                // findet ein Besucher den Weg zurueck: /warp freistadt neustadt.
                new Zeile(WacheSatz.SCHUTZ_FREMDE_STADT, 1L,
                        Einsatz.von("stadt", "neustadt").mit("eigentuemer", "Bert"),
                        "&#d9564dFreistadt &#edf1f3neustadt&#d9564d gehoert &#edf1f3Bert"),
                // Teil C2: ein vergebenes Grundstueck. DERSELBE Aufbau wie
                // fremde-parzelle - rot mit weissem Namen -, und ohne Stadtnamen: Wer
                // hier steht, ist schon in der Stadt und sucht nur den Besitzer.
                new Zeile(WacheSatz.SCHUTZ_FREMDES_GRUNDSTUECK, 1L,
                        Einsatz.von("eigentuemer", "Bert"),
                        "&#d9564dDieses Grundstueck gehoert &#edf1f3Bert"),
                // Teil D4: der Buerger, dem seine Stadt diese Tat nicht hergibt. Das
                // {recht} ist das WORT aus freistadt.rechte.wort - derselbe Wortlaut,
                // den /freistadt rechte liest.
                new Zeile(WacheSatz.SCHUTZ_BUERGER_DARF_NICHT, 1L,
                        Einsatz.von("recht", "Truhen und Oefen oeffnen"),
                        "&#d9564dStadtbuerger duerfen hier nicht &#edf1f3Truhen und Oefen"
                                + " oeffnen"),
                new Zeile(WacheSatz.SCHUTZ_STADT_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Freistaedte sind gerade nicht nachsehbar - versuch es noch"
                                + " einmal."),

                // Bauschritt 6, zweiter Zug: die Ankunftswache und die Portalwache.
                // Die erwarteten Bilder kommen aus dem ROTEN Lauf von SendewegTest
                // 33ak und 33al, der VOR dem Umzug gegen den committeten Stand lief.
                //
                // Die ZWEI ersten Zeilen sind einzeilig, obwohl ihr Wortlaut im
                // Programm ueber drei bzw. zwei Quellzeilen mit + zusammengesetzt war:
                // Ein Umbruch im Quelltext ist keiner im Chat. Genau diese
                // Unterscheidung ist hier festgenagelt - wer eine Umbruchmarke
                // hineinschreibt, bekommt eine rote Zeile.
                new Zeile(WacheSatz.ANKUNFT_KEIN_SPAWNPUNKT, 1L, Einsatz.keine(),
                        "&#a5b4bfHier wird kein Spawnpunkt gesetzt - gestorben wird immer nach"
                                + " Altfurt. Schlafen geht weiter."),
                new Zeile(WacheSatz.ANKUNFT_ABENTEUER, 1L, Einsatz.keine(),
                        "&#a5b4bfHier ist Abenteuer: ansehen und benutzen, aber nicht abbauen."
                                + " Gebaut wird in der Markstadt."),
                // Die Rettung: EIN Satz fuer beide Gruende, und darum nennt er
                // keinen. Welcher es war, steht im Serverprotokoll.
                new Zeile(WacheSatz.ANKUNFT_HEIMGEHOLT, 1L,
                        Einsatz.von("welt", "freimarken:vogtei")
                                .mit("ziel", "freimarken:altfurt"),
                        "&#d9564dDie Welt freimarken:vogtei steht dir nicht mehr offen - du bist jetzt in der Welt freimarken:altfurt."),
                // Und der Gegenfall: ZWEI Chatzeilen aus EINEM Schluessel, rot und
                // grau. Der Schwanz " - oder durch ein Tor in den Torhaeusern." steht
                // damit zum zweiten Mal in dieser Tabelle - oben in
                // ReiseSatz.WARP_ZIELE. Die zwei duerfen ab jetzt auseinanderlaufen;
                // bis zu diesem Zug kam dieser hier aus dem Programm, und darum trug
                // warp.ziele die Marke HALB IN KRAFT (Torhinweis).
                new Zeile(WacheSatz.PORTAL_KEIN_AUSGANG, 1L, Einsatz.keine(),
                        "&#d9564dHier fuehrt kein Portal hinaus.\n&#a5b4bfNether und Ende erreichst"
                                + " du mit /warp nether und /warp end - oder durch ein"
                                + " Tor in den Torhaeusern."),

                // Bauschritt 7, der letzte Textumzug: /freimarken und
                // /freimarken preis. Die neun erwarteten Bilder kommen aus dem
                // ROTEN Lauf dieser Tabelle gegen den committeten Stand c8bd801;
                // abgeschrieben wurde keines.
                //
                // Die drei Werte von stand.version sind PROBEWERTE und nicht die
                // des laufenden Servers: getPluginMeta(), Runtime.version() und
                // getServer() sind ohne Server nicht zu haben. Was diese Zeile
                // festnagelt, ist der Rahmen um sie herum - Stand, die zwei
                // Mittelpunkte und das Wort Java.
                new Zeile(BundSatz.STAND_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDer Freimarkenbund"),
                new Zeile(BundSatz.STAND_VERSION, 1L, Einsatz.von("version", "0.1.0")
                        .mit("java", "25").mit("minecraft", "1.21.4"),
                        "&#a5b4bfStand 0.1.0 · Java 25 · 1.21.4"),
                new Zeile(BundSatz.STAND_ABLAGE_FLUECHTIG, 1L, Einsatz.keine(),
                        "&#d9564dAblage fluechtig - nichts ueberlebt den Neustart"),
                new Zeile(BundSatz.STAND_ABLAGE_MARIADB, 1L, Einsatz.keine(),
                        "&#6e7a82Ablage MariaDB"),
                // Die zwei Zeilen mit woertlichen spitzen Klammern. In der Vorlage
                // stehen sie maskiert; ankommen muss die blanke Klammer.
                new Zeile(BundSatz.STAND_BEFEHLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/parzelle · /mark · /freimarken preis <anzahl>"
                                + " · /freimarken spielzeit"),
                new Zeile(BundSatz.STAND_BEFEHLE_VERWALTUNG, 1L, Einsatz.keine(),
                        "&#6e7a82/freimarken welt · parzelle <x> <z> · neuladen"
                                + " · messstelle · farben · figuren neu · blockbuch · blockbuch"
                                + " zurueck <radius> <minuten> (bei <welt> <x> <y> <z>"
                                + " (bestaetigen (<spieler>)))"
                                + " · geld <spieler>"
                                + " <betrag> · goldgeld <spieler> <betrag>"
                                + " · besitz uebertragen <x> <z> <spieler>"
                                + " · besitz freigeben <x> <z> bestaetigen"
                                + " · altfurt sichern <bau> · chronik"),
                new Zeile(BundSatz.PREIS_GRATIS, 1L, Einsatz.keine(),
                        "&#73bf96Die erste Parzelle ist gratis."),
                // Der zweite Farbwechsel MITTEN im Satz nach der Schutzwache - und
                // der erste, bei dem die Farbe danach wieder zurueckschlaegt: grau,
                // gold, grau. Das Leerzeichen gehoert zum grauen Kopf, der Punkt
                // dahinter wieder dem grauen Schwanz.
                new Zeile(BundSatz.PREIS_KOSTET, 1L, Einsatz.von("nummer", "2")
                        .mit("betrag", sprache.betrag(25_000L)),
                        "&#a5b4bfParzelle Nr. 2 kostet &#c6a15b25.000 Mark&#a5b4bf."),
                new Zeile(BundSatz.PREIS_AUSGEGEBEN, 1L,
                        Einsatz.von("betrag", sprache.betrag(25_000L)),
                        "&#6e7a82Bisher ausgegeben: 25.000 Mark"),
                // --- /beruf ------------------------------------------------------
                // Die Berufsnamen kommen aus beruf.name.<schluessel> und werden hier als
                // fertiges Wort eingesetzt - genau so, wie Beruftext es tut. Der
                // Schluessel erscheint nur in der Befehlszeile der Warnung.
                new Zeile(BerufSatz.LISTE_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bBerufe im Freimarkenbund"),
                new Zeile(BerufSatz.LISTE_BERUF, 1L, Einsatz.von("name", "Bergmann"),
                        "&#a5b4bf  &#edf1f3Bergmann"),
                new Zeile(BerufSatz.LISTE_BERUF_MIT, 1L, Einsatz.von("name", "Bergmann")
                        .mit("spezialisierungen", "Steinmetz"),
                        "&#a5b4bf  &#edf1f3Bergmann&#a5b4bf · dazu: Steinmetz"),
                new Zeile(BerufSatz.LISTE_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfEs sind keine Berufe eingetragen."),
                // Die woertliche spitze Klammer - in der Vorlage maskiert, hier blank.
                new Zeile(BerufSatz.LISTE_FUSS, 1L, Einsatz.keine(),
                        "&#a5b4bf  /beruf waehlen <beruf> · /beruf stand"),
                new Zeile(BerufSatz.STAND_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDein Beruf"),
                new Zeile(BerufSatz.STAND_KEINER, 1L, Einsatz.keine(),
                        "&#a5b4bfDu hast noch keinen Beruf gewaehlt."),
                new Zeile(BerufSatz.STAND_GRUNDBERUF, 1L, Einsatz.von("name", "Bergmann"),
                        "&#a5b4bf  &#edf1f3Bergmann"),
                new Zeile(BerufSatz.STAND_SPEZIALISIERUNG, 1L,
                        Einsatz.von("name", "Steinmetz").mit("grundberuf", "Bergmann"),
                        "&#a5b4bf  &#edf1f3Steinmetz&#a5b4bf · baut auf Bergmann auf"),
                // Die zwei Zeilen halten mit sieben und mit einem Leerzeichen dieselbe
                // Spalte. Die Zahl steht in der DATEI und nicht im Programm - wie bei
                // spielzeit.heute und spielzeit.gesamt. Zwei Zeilen muessen gemeinsam
                // geaendert werden, und nur diese Bildprobe faengt es, wenn nicht.
                new Zeile(BerufSatz.STAND_PLAETZE_GRUNDBERUFE, 1L,
                        Einsatz.von("gehalten", "1").mit("erlaubt", "2"),
                        "&#a5b4bf  Grundberufe:       1 von 2"),
                new Zeile(BerufSatz.STAND_PLAETZE_SPEZIALISIERUNGEN, 1L,
                        Einsatz.von("gehalten", "0").mit("erlaubt", "1"),
                        "&#a5b4bf  Spezialisierungen: 0 von 1"),
                new Zeile(BerufSatz.STAND_FRIST, 1L,
                        Einsatz.von("dauer", "23 h 00 min"),
                        "&#e3c57e  Du kannst in 23 h 00 min wieder wechseln."),
                new Zeile(BerufSatz.STAND_GEBUEHR, 1L,
                        Einsatz.von("betrag", sprache.betrag(5_000L)),
                        "&#a5b4bf  Ein Beruf aufgeben kostet 5.000 Mark."),
                new Zeile(BerufSatz.GEWAEHLT, 1L, Einsatz.von("name", "Bergmann"),
                        "&#73bf96Du bist jetzt Bergmann."),
                // Farbwechsel mitten im Satz und zurueck: grau, gold, grau.
                new Zeile(BerufSatz.VERLASSEN, 1L, Einsatz.von("name", "Bergmann")
                        .mit("betrag", sprache.betrag(5_000L)),
                        "&#a5b4bfDu hast Bergmann aufgegeben. Gebucht: &#c6a15b5.000 Mark&#a5b4bf."),
                // Drei Zeilen in EINEM Satz, und der Beruf zweimal darin: als Wort im
                // Text und als Schluessel in der Befehlszeile zum Abschreiben.
                new Zeile(BerufSatz.VERLASSEN_WARNUNG, 1L, Einsatz.von("name", "Bergmann")
                        .mit("schluessel", "bergmann")
                        .mit("betrag", sprache.betrag(5_000L))
                        .mit("dauer", "24 h 00 min"),
                        "&#e3c57eBergmann aufgeben?\n&#a5b4bf  Es kostet &#c6a15b5.000 Mark&#a5b4bf, und danach"
                                + " kannst du 24 h 00 min lang nicht wechseln.\n&#d9564d  /beruf"
                                + " verlassen bergmann bestaetigen"),
                // Die ROHE Eingabe, nicht kleingeschrieben: Der Spieler soll lesen, was
                // er getippt hat.
                new Zeile(BerufSatz.ABSAGE_UNBEKANNT, 1L,
                        Einsatz.von("eingabe", "Holzfaeler"),
                        "&#d9564dDen Beruf \"Holzfaeler\" gibt es nicht. /beruf liste zeigt"
                                + " alle."),
                new Zeile(BerufSatz.ABSAGE_SCHON_GEHALTEN, 1L,
                        Einsatz.von("name", "Bergmann"),
                        "&#a5b4bfDu bist schon Bergmann."),
                new Zeile(BerufSatz.ABSAGE_NICHT_GEHALTEN, 1L,
                        Einsatz.von("name", "Bergmann"),
                        "&#a5b4bfDu bist nicht Bergmann."),
                // Die Zahl in der Klammer und nicht an einem gezaehlten Hauptwort: So
                // liest sich der Satz auch bei 1 richtig, ohne zweite Dateizeile.
                new Zeile(BerufSatz.ABSAGE_GRUNDBERUFE_VOLL, 1L,
                        Einsatz.von("erlaubt", "2"),
                        "&#d9564dDu hast keinen Platz mehr fuer einen Grundberuf (erlaubt: 2)."
                                + " Gib einen auf, dann geht ein neuer."),
                new Zeile(BerufSatz.ABSAGE_SPEZIALISIERUNG_VOLL, 1L,
                        Einsatz.von("erlaubt", "1"),
                        "&#d9564dDu hast keinen Platz mehr fuer eine Spezialisierung (erlaubt:"
                                + " 1)."),
                new Zeile(BerufSatz.ABSAGE_OHNE_RECHT, 1L, Einsatz.keine(),
                        "&#d9564dSpezialisierungen sind noch nicht fuer dich freigegeben."),
                new Zeile(BerufSatz.ABSAGE_GRUNDBERUF_FEHLT, 1L,
                        Einsatz.von("name", "Bergmann"),
                        "&#d9564dDafuer musst du zuerst Bergmann sein."),
                new Zeile(BerufSatz.ABSAGE_TRAEGT_SPEZIALISIERUNG, 1L,
                        Einsatz.von("name", "Steinmetz"),
                        "&#d9564dDafuer musst du zuerst Steinmetz aufgeben."),
                new Zeile(BerufSatz.ABSAGE_SPERRFRIST, 1L,
                        Einsatz.von("dauer", "23 h 00 min"),
                        "&#d9564dDu kannst erst in 23 h 00 min wieder wechseln."),
                new Zeile(BerufSatz.ABSAGE_GELD_FEHLT, 1L,
                        Einsatz.von("betrag", sprache.betrag(5_000L))
                                .mit("guthaben", sprache.betrag(1_200L)),
                        "&#d9564dAufgeben kostet 5.000 Mark, du hast 1.200 Mark."),
                new Zeile(BerufSatz.ABSAGE_KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bfEin Beruf gehoert zu einem Spieler - die Konsole hat keinen."),
                new Zeile(BerufSatz.ABSAGE_GLEICHZEITIG, 1L, Einsatz.keine(),
                        "&#e3c57eDein Berufsstand hat sich eben geaendert - versuch es noch"
                                + " einmal."),
                new Zeile(BerufSatz.ABSAGE_NICHT_LESBAR, 1L, Einsatz.keine(),
                        "&#a5b4bfDeine Berufe sind gerade nicht lesbar - im Serverprotokoll"
                                + " steht, warum."),

                // --- Die Berufsstufen [08.12.2026, E2, J1] ----------------------
                new Zeile(BerufSatz.STUFE_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDeine Berufsstufen"),
                new Zeile(BerufSatz.STUFE_KEINER, 1L, Einsatz.keine(),
                        "&#a5b4bfDu haeltst keinen Grundberuf - Stufen gibt es fuer"
                                + " Grundberufe."),
                new Zeile(BerufSatz.STUFE_ZEILE, 1L, Einsatz.von("name", "Bergmann")
                        .mit("stufe", "Geselle").mit("prozent", 5).mit("naechste", "Meister")
                        .mit("preis", sprache.betrag(60_000L)).mit("lohn", 10),
                        "&#a5b4bf  &#edf1f3Bergmann&#a5b4bf: Geselle (+5 %) - naechste: Meister"
                                + " fuer &#c6a15b60.000 Mark&#a5b4bf (+10 %)"),
                new Zeile(BerufSatz.STUFE_ZEILE_HOECHSTE, 1L, Einsatz.von("name", "Bergmann")
                        .mit("stufe", "Altmeister").mit("prozent", 15),
                        "&#a5b4bf  &#edf1f3Bergmann&#a5b4bf: Altmeister (+15 %) - hoechste"
                                + " Stufe"),
                new Zeile(BerufSatz.STUFE_ANGEBOT, 1L, Einsatz.von("name", "Bergmann")
                        .mit("naechste", "Geselle").mit("preis", sprache.betrag(25_000L))
                        .mit("lohn", 5).mit("schluessel", "bergmann"),
                        "&#e3c57eGeselle Bergmann fuer 25.000 Mark?\n&#a5b4bf  Danach +5 % Lohn"
                                + " in diesem Beruf und seiner Spezialisierung.\n&#d9564d  /beruf"
                                + " stufe kaufen bergmann bestaetigen"),
                new Zeile(BerufSatz.STUFE_GEKAUFT, 1L, Einsatz.von("name", "Bergmann")
                        .mit("stufe", "Geselle").mit("lohn", 5)
                        .mit("betrag", sprache.betrag(25_000L)),
                        "&#73bf96Du bist jetzt Geselle Bergmann: +5 % Lohn. Gebucht:"
                                + " &#c6a15b25.000 Mark&#73bf96."),
                new Zeile(BerufSatz.STUFE_ABSAGE_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfBerufsstufen werden gerade nicht vergeben."),
                new Zeile(BerufSatz.STUFE_ABSAGE_KEIN_GRUNDBERUF, 1L,
                        Einsatz.von("eingabe", "steinmetz"),
                        "&#d9564d\"steinmetz\" ist kein Grundberuf - Stufen gibt es nur fuer"
                                + " Grundberufe."),
                new Zeile(BerufSatz.STUFE_ABSAGE_NICHT_GEHALTEN, 1L,
                        Einsatz.von("name", "Fischer"),
                        "&#d9564dDafuer musst du Fischer sein."),
                new Zeile(BerufSatz.STUFE_ABSAGE_HOECHSTE, 1L,
                        Einsatz.von("name", "Bergmann"),
                        "&#a5b4bfDu hast als Bergmann schon die hoechste Stufe."),
                new Zeile(BerufSatz.STUFE_ABSAGE_GELD, 1L,
                        Einsatz.von("betrag", sprache.betrag(25_000L))
                                .mit("guthaben", sprache.betrag(1_200L)),
                        "&#d9564dDie Stufe kostet 25.000 Mark, du hast 1.200 Mark."),
                new Zeile(BerufSatz.STUFE_ABSAGE_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb der Kauf ankam, ist ungewiss - schau mit /beruf stufe nach,"
                                + " bevor du es noch einmal versuchst."),
                new Zeile(BerufSatz.STUFE_ABSAGE_ORT, 1L, Einsatz.keine(),
                        "&#a5b4bfMeisterbriefe stellt nur der Zunftmeister im Zunfthaus von"
                                + " Altfurt aus - geh zu ihm. Deinen Stand zeigt /beruf stufe"
                                + " ueberall."),
                // --- Die Faehigkeiten [08.12.2026, E2, J2] ---
                new Zeile(BerufSatz.FAEHIGKEIT_GUT, 1L, Einsatz.von("name", "Erzspuersinn")
                        .mit("dauer", 10),
                        "&#73bf96Erzspuersinn wirkt 10 Sekunden."),
                new Zeile(BerufSatz.FAEHIGKEIT_GUT_SOFORT, 1L, Einsatz.von("name", "Giesskanne"),
                        "&#73bf96Giesskanne wirkt."),
                new Zeile(BerufSatz.FAEHIGKEIT_ENDE, 1L, Einsatz.von("name", "Erzspuersinn"),
                        "&#a5b4bfErzspuersinn ist vorbei."),
                new Zeile(BerufSatz.FAEHIGKEIT_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDeine Faehigkeiten"),
                new Zeile(BerufSatz.FAEHIGKEIT_KEINE, 1L, Einsatz.keine(),
                        "&#a5b4bfDu haeltst keinen Beruf mit Faehigkeiten - Stufen gibt es"
                                + " beim Zunftmeister im Zunfthaus."),
                new Zeile(BerufSatz.FAEHIGKEIT_ZEILE_BEREIT, 1L, Einsatz.von("name", "Faehrte")
                        .mit("schluessel", "faehrte"),
                        "&#a5b4bf  &#edf1f3Faehrte&#a5b4bf - bereit (/beruf faehigkeit faehrte)"),
                new Zeile(BerufSatz.FAEHIGKEIT_ZEILE_ABKLINGEN, 1L, Einsatz.von("name", "Faehrte")
                        .mit("sekunden", 42),
                        "&#a5b4bf  &#edf1f3Faehrte&#a5b4bf - wieder bereit in 42 s"),
                new Zeile(BerufSatz.FAEHIGKEIT_ZEILE_STUFE, 1L, Einsatz.von("name", "Schnellbiss")
                        .mit("stufe", "Meister"),
                        "&#a5b4bf  &#edf1f3Schnellbiss&#a5b4bf - ab Meister"),
                new Zeile(BerufSatz.FAEHIGKEIT_ZEILE_BALD, 1L, Einsatz.von("name", "Aderabbau"),
                        "&#a5b4bf  &#edf1f3Aderabbau&#a5b4bf - kommt bald"),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_UNBEKANNT, 1L,
                        Einsatz.von("eingabe", "zauberei"),
                        "&#d9564dEine Faehigkeit \"zauberei\" hast du nicht. /beruf faehigkeit"
                                + " zeigt deine."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_BALD, 1L, Einsatz.von("name", "Aderabbau"),
                        "&#a5b4bfAderabbau kommt bald."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_BERUF, 1L, Einsatz.von("name", "Faehrte")
                        .mit("beruf", "Jaeger"),
                        "&#d9564dFaehrte gehoert zum Beruf Jaeger - den haeltst du nicht."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_STUFE, 1L, Einsatz.von("name", "Schnellbiss")
                        .mit("beruf", "Fischer").mit("stufe", "Meister"),
                        "&#d9564dSchnellbiss braucht Meister Fischer - Stufen gibt es beim"
                                + " Zunftmeister."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_FRIEDEN, 1L, Einsatz.von("name", "Faehrte"),
                        "&#a5b4bfIn Altfurt ruht Faehrte - wie alle Faehigkeiten."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_WELT, 1L, Einsatz.von("name", "Faehrte"),
                        "&#a5b4bfHier wirkt Faehrte nicht."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_LAEUFT, 1L, Einsatz.von("name", "Faehrte"),
                        "&#a5b4bfFaehrte wirkt schon."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_ABKLINGEN, 1L, Einsatz.von("name", "Faehrte")
                        .mit("sekunden", 1),
                        "&#a5b4bfFaehrte ist wieder bereit in 1 s."),
                new Zeile(BerufSatz.FAEHIGKEIT_ABSAGE_WETTBEWERB, 1L,
                        Einsatz.von("name", "Schnellbiss"),
                        "&#a5b4bfWaehrend des Angelwettbewerbs ruht Schnellbiss."),
                // --- Messband [J4] ---
                new Zeile(BerufSatz.FAEHIGKEIT_MESSBAND_A, 1L, Einsatz.von("x", "-12")
                        .mit("y", "-60").mit("z", "1234"), "&#a5b4bfPunkt A: -12 -60 1234"),
                new Zeile(BerufSatz.FAEHIGKEIT_MESSBAND_B, 1L, Einsatz.von("x", "4")
                        .mit("y", "-56").mit("z", "1226"), "&#a5b4bfPunkt B: 4 -56 1226"),
                new Zeile(BerufSatz.FAEHIGKEIT_MESSBAND_MASS, 1L, Einsatz.von("breite", 17)
                        .mit("hoehe", 5).mit("tiefe", 9).mit("bloecke", 1530),
                        "&#73bf96Masse: 17 x 5 x 9 - Rauminhalt 1.530"),
                // --- Lockruf und Feldwerkbank [J4b] ---
                new Zeile(BerufSatz.FAEHIGKEIT_LOCKRUF_ZIEL, 1L, Einsatz.von("name", "Lockruf"),
                        "&#a5b4bfLockruf: Schau auf das Tier, dessen Art du rufen willst."),
                new Zeile(BerufSatz.FAEHIGKEIT_LOCKRUF_ORT, 1L, Einsatz.von("name", "Lockruf"),
                        "&#d9564dLockruf: Hier darfst du nicht rufen - nur wo du bauen darfst."),
                new Zeile(BerufSatz.FAEHIGKEIT_LOCKRUF_KEINE, 1L, Einsatz.von("name", "Lockruf"),
                        "&#a5b4bfLockruf: Kein Tier dieser Art kann dich hier hoeren."),
                new Zeile(BerufSatz.FAEHIGKEIT_GERUEST_PLATZ, 1L, Einsatz.von("name", "Geruest"),
                        "&#a5b4bfGeruest: Mach einen Platz in deiner Schnellleiste frei."),
                new Zeile(BerufSatz.FAEHIGKEIT_FELDWERKBANK_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bFeldwerkbank"),
                new Zeile(BerufSatz.FAEHIGKEIT_FELDWERKBANK_WERKBANK, 1L, Einsatz.keine(),
                        "&#edf1f3Werkbank"),
                new Zeile(BerufSatz.FAEHIGKEIT_FELDWERKBANK_STEINSAEGE, 1L, Einsatz.keine(),
                        "&#edf1f3Steinsaege"),
                new Zeile(BerufSatz.FAEHIGKEIT_FELDWERKBANK_WEBSTUHL, 1L, Einsatz.keine(),
                        "&#edf1f3Webstuhl"),
                new Zeile(BerufSatz.FAEHIGKEIT_FELDWERKBANK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick oeffnet sie hier"),

                // --- Der Verdienst: zwei Handbalken ------------------------------
                // Sie stehen ueber dem Gegenstandsgurt und nicht im Chat, und sie tragen
                // GENAU EINE Zeile - sendActionBar nimmt ein Component und keine Liste.
                new Zeile(BerufSatz.VERDIENST_HANDBALKEN, 1L,
                        Einsatz.von("betrag", sprache.pfennige(240L)),
                        "&#73bf96+2,40 Mark"),
                new Zeile(BerufSatz.VERDIENST_DECKEL, 1L, Einsatz.keine(),
                        "&#e3c57eHeute ist genug verdient - morgen zahlt die Arbeit wieder."),

                // Die Grenze EINER Taetigkeit, nicht die des Tages. Das eingesetzte Wort
                // kommt ueber Sprache#wort aus derselben Datei - damit haengt auch die
                // Wortfamilie beruf.taetigkeit an einer Bildprobe, obwohl ein Art.WORT
                // selbst keine Zeile haben kann.
                new Zeile(BerufSatz.VERDIENST_STUNDENMENGE, 1L,
                        Einsatz.von("taetigkeit", sprache.wort(
                                BerufSatz.TAETIGKEIT_ABBAUEN, Einsatz.keine())),
                        "&#e3c57eMit Graben ist fuer diese Stunde genug - etwas anderes zahlt"
                                + " weiter."),

                // --- Der Bundesmarkt: NEUN Zeilen -------------------------------
                //
                // Zweimal umgebaut am 10.11.2026. Erst fielen neun Zeilen mit
                // /markt verkaufen (markt.verkauft in drei Formen und sechs Absagen).
                // Dann fiel das SORTIMENT: markt.sortiment, markt.zeile und
                // markt.zeilen-trenner zeigten eine Liste aus der config.yml, und die
                // gibt es nicht mehr - "es kann ja nur ge- und verkauft werden, wofuer
                // es ein Schild gibt".
                //
                // Was jetzt hier steht, ist eine LISTE AUF SEITEN wie shop.liste: Kopf,
                // Zeile je Stand, zwei Preisstuecke, Weiter-Hinweis, keine-Seite, und
                // die zwei Formen der letzten Zeile (Deckel oder kein Deckel).
                new Zeile(MarktSatz.KOPF, 1L,
                        Einsatz.von("anzahl", 7).mit("seite", 2).mit("seiten", 4),
                        "&#c6a15bDie Staende des Bundes (7) - Seite 2 von 4"),
                new Zeile(MarktSatz.ZEILE, 1L,
                        Einsatz.von("welt", "freimarken:altfurt").mit("x", 100)
                                .mit("y", -60).mit("z", 19).mit("menge", 5)
                                .mit("ware", "STONE")
                                .mit("kauf", " · Kauf 2 Mark")
                                .mit("verkauf", " · Ankauf 1 Mark"),
                        "&#a5b4bf  freimarken:altfurt 100/-60/19 · 5x STONE · Kauf"
                                + " 2 Mark · Ankauf 1 Mark"),
                // Die zwei PREISSTUECKE (markt.kauf, markt.verkauf) stehen hier
                // NICHT, und das ist die Regel dieser Tafel: Ein Satz der Art WORT
                // traegt kein eigenes Bild - er wird eingesetzt, und Probe 11b
                // verlangt darum ausdruecklich keine Zeile fuer ihn. Dass die zwei
                // Stuecke richtig eingesetzt werden, prueeft MarktBefehlTest an der
                // fertigen Zeile ("nennt NUR den Ankauf"), und ein LEERES Stueck
                // verschwindet dort rueckstandslos.
                new Zeile(MarktSatz.WEITER, 1L, Einsatz.von("naechste", 3),
                        "&#6e7a82/markt liste 3 zeigt die naechste Seite"),
                new Zeile(MarktSatz.KEINE_SEITE, 1L,
                        Einsatz.von("seite", 9).mit("seiten", 4),
                        "&#a5b4bfSeite 9 gibt es nicht - die Staende stehen auf 4 Seiten."),
                new Zeile(MarktSatz.FREI, 1L,
                        Einsatz.von("betrag", sprache.betrag(5_000L)),
                        "&#a5b4bfHeute kannst du noch &#c6a15b5.000 Mark&#a5b4bf aus Verkaeufen"
                                + " bekommen."),
                new Zeile(MarktSatz.OHNE_DECKEL, 1L, Einsatz.keine(),
                        "&#a5b4bfEs gibt keinen Tagesdeckel - du kannst beliebig viel an den"
                                + " Bund verkaufen."),
                new Zeile(MarktSatz.DECKEL_UNLESBAR, 1L, Einsatz.keine(),
                        "&#a5b4bfWie viel du heute noch bekommen kannst, liess sich nicht"
                                + " lesen&#d9564d - verkaufe lieber erst, wenn es wieder"
                                + " dasteht."),
                new Zeile(MarktSatz.LEER, 1L, Einsatz.keine(),
                        "&#e3c57eDer Bund hat noch keinen Stand. Gehandelt wird nur, wofuer"
                                + " ein Schild steht."),
                new Zeile(MarktSatz.TIPPS_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bHaendler-Tipps"),
                new Zeile(MarktSatz.SUCHE_KOPF, 1L,
                        Einsatz.von("gegenstand", "diamond").mit("anzahl", 3),
                        "&#c6a15bdiamond im Handel (3)"),
                new Zeile(MarktSatz.SUCHE_LEER, 1L, Einsatz.von("gegenstand", "diamond"),
                        "&#e3c57eKein Shop handelt gerade diamond."),
                new Zeile(MarktSatz.SUCHE_MEHR, 1L, Einsatz.von("weitere", 4),
                        "&#6e7a82... und 4 weitere"),
                new Zeile(MarktSatz.SUCHE_HINWEIS, 1L, Einsatz.keine(),
                        "&#a5b4bfSuchen mit /markt suchen und dem Gegenstand, zum Beispiel"
                                + " /markt suchen diamond"),
                new Zeile(MarktSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Staende des Bundes liessen sich nicht lesen&#a5b4bf - sie sind"
                                + " deswegen NICHT weg. Der Grund steht im"
                                + " Serverprotokoll."),


                // --- Der Tagesbonus [Teil H] ---------------------------------
                //
                // Drei Zahlungssaetze, und sie unterscheiden sich NICHT im Betrag,
                // sondern in dem, was sie ueber die Serie sagen. Darum stehen in diesen
                // drei Zeilen DERSELBE Betrag und VERSCHIEDENE Worte: Wer zwei von ihnen
                // vertauscht, bekommt hier eine rote Probe und nicht eine Nachricht, die
                // einem neuen Spieler seine Bestmarke meldet.
                new Zeile(BonusSatz.GEZAHLT_ERSTER, 1L,
                        Einsatz.von("betrag", "500 Mark").mit("morgen", "600 Mark"),
                        "&#73bf96Tagesbonus: +500 Mark&#a5b4bf - komm morgen wieder, dann sind es"
                                + " 600 Mark."),
                new Zeile(BonusSatz.GEZAHLT_SERIE, 1L,
                        Einsatz.von("betrag", "900 Mark").mit("serie", "5"),
                        "&#73bf96Tagesbonus: +900 Mark&#a5b4bf - 5 Tage in Folge."),
                // EIN HINWEIS und nicht Fliesstext: Die Bestmarke ist der Augenblick,
                // in dem die Serie etwas bedeutet. Seit der Farbwelt [21.11.2026] ist
                // sie ein hinweis und nicht geld - sie steht neben einem gruenen
                // Betrag und soll nicht wie eine zweite Zahl aussehen. Die Farbe steht
                // in der Datei, und diese Zeile haelt sie fest.
                new Zeile(BonusSatz.GEZAHLT_BESTMARKE, 1L,
                        Einsatz.von("betrag", "900 Mark").mit("serie", "5"),
                        "&#73bf96Tagesbonus: +900 Mark&#e3c57e - 5 Tage in Folge, so lange wie noch"
                                + " nie!"),
                new Zeile(BonusSatz.STAND_SERIE, 1L,
                        Einsatz.von("serie", "5").mit("laengste", "12")
                                .mit("morgen", "1.000 Mark"),
                        "&#a5b4bfTagesbonus: 5 Tage in Folge (am laengsten 12), morgen"
                                + " 1.000 Mark."),
                new Zeile(BonusSatz.STAND_OFFEN, 1L,
                        Einsatz.von("betrag", "500 Mark").mit("serie", "1"),
                        "&#a5b4bfTagesbonus: heute noch offen - Tag 1 bringt 500 Mark."),
                new Zeile(BonusSatz.STAND_WARTET, 1L,
                        Einsatz.von("minuten", "8").mit("betrag", "600 Mark")
                                .mit("serie", "2"),
                        "&#a5b4bfTagesbonus: noch 8 taetige Minuten, dann bringt Tag 2"
                                + " 600 Mark."),

                // --- Die Markthalle [Schritt 8 Teil A] -----------------------
                //
                // Der NAME der Einheit kommt aus der config.yml und nicht aus der
                // Sprachdatei - dieselbe Entscheidung wie bei den Materialnamen des
                // Bundesmarktes. Diese Zeile haelt darum fest, dass er UNVERAENDERT
                // durchgeht: Wer ihn eines Tages uebersetzen laesst, bekommt hier eine
                // rote Probe und nicht einen Befehl, der seinen eigenen Namen nicht
                // mehr findet.
                new Zeile(LadenSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie Markthalle"),
                new Zeile(LadenSatz.ZEILE, 1L,
                        Einsatz.von("name", "halle-1").mit("ort", "62/71/6"),
                        "&#a5b4bf  halle-1&#6e7a82 - Truhe bei 62/71/6"),
                new Zeile(LadenSatz.ZEILE_ECK, 1L,
                        Einsatz.von("name", "stand-01").mit("ort", "62/71/6")
                                .mit("miete", "1.000 Mark"),
                        "&#a5b4bf  stand-01&#6e7a82 - Truhe bei 62/71/6&#e3c57e"
                                + " · Eckstand, 1.000 Mark je Tag"),
                new Zeile(LadenSatz.LEER, 1L, Einsatz.keine(),
                        "&#a5b4bf  Es gibt noch keine Ladeneinheiten - die Markthalle wird"
                                + " noch gebaut."),

                // Teil B: die Ladenmiete. Jeder Betrag kommt als FERTIGER Text herein -
                // er ist schon durch waehrung.betrag gegangen, und diese Tafel haelt
                // nur, wie der Satz ihn einsetzt.
                // NOCH 29 und nicht 29: Hier steht die RESTLAUFZEIT, in
                // laden.gemietet.kopf die Vertragslaenge - am Abschlusstag zwei
                // verschiedene Zahlen fuer dasselbe Datum. Bis zum 09.11.2026 hiess
                // beides {tage}, und im Spiel sah es wie ein Fehler aus.
                new Zeile(MietSatz.STAND, 1L,
                        Einsatz.von("laden", "halle-1").mit("bis", "06.12.2026")
                                .mit("resttage", "29").mit("miete", "500 Mark"),
                        "&#a5b4bfDein Laden: halle-1, bis 06.12.2026 (noch 29 Tage),"
                                + " 500 Mark je Tag."),
                new Zeile(MietSatz.STAND_BENANNT, 1L,
                        Einsatz.von("laden", "halle-1").mit("name", "kramladen")
                                .mit("bis", "06.12.2026").mit("resttage", "29")
                                .mit("miete", "500 Mark"),
                        "&#a5b4bfDein Laden: &#edf1f3kramladen&#a5b4bf (halle-1), bis 06.12.2026"
                                + " (noch 29 Tage), 500 Mark je Tag."),
                new Zeile(MietSatz.STAND_KEINER, 1L, Einsatz.keine(),
                        "&#a5b4bfDu hast noch keinen Laden - mit /laden mieten und dem Namen"
                                + " eines Standes nimmst du einen."),
                // GRUEN fuer die Zusage, GRAU fuer das, was sie kostet: Die Farbe steht
                // in der Datei, und diese Zeile haelt sie fest.
                new Zeile(MietSatz.GEMIETET_KOPF, 1L,
                        Einsatz.von("laden", "halle-1").mit("bis", "06.12.2026")
                                .mit("miettage", "30"),
                        "&#73bf96Du hast halle-1 gemietet.&#a5b4bf Der Vertrag laeuft"
                                + " 30 Tage, bis zum 06.12.2026."),
                new Zeile(MietSatz.GEMIETET_KOSTEN, 1L,
                        Einsatz.von("betrag", "5.000 Mark"),
                        "&#a5b4bfAbgebucht: 5.000 Mark Kaution."),
                // BEIDE Zahlen, und das ist der Zweck dieses zweiten Satzes: Wer 55.000
                // abgebucht sieht und 5.000 Kaution erwartet hat, soll in DERSELBEN
                // Zeile lesen, warum. Wer die zwei Werte vertauscht, bekommt hier eine
                // rote Probe und nicht eine Zeile, die sich selbst widerspricht.
                new Zeile(MietSatz.GEMIETET_ERSTMALS, 1L,
                        Einsatz.von("betrag", "55.000 Mark")
                                .mit("lizenz", "50.000 Mark"),
                        "&#a5b4bfAbgebucht: 55.000 Mark - darin die einmalige Ladenlizenz"
                                + " ueber 50.000 Mark."),
                new Zeile(MietSatz.GEMIETET_TAEGLICH, 1L,
                        Einsatz.von("miete", "500 Mark"),
                        "&#a5b4bfTaeglich faellig: 500 Mark. Verlaengern mit"
                                + " /laden verlaengern."),
                // "das sind 59 Tage" stand hier und war das schiefste von allen:
                // Die Zahl ist die RESTLAUFZEIT, klingt aber nach Laenge. Wer frueh
                // verlaengert, las "das sind 59 Tage" nach einer Verlaengerung um
                // 30.
                new Zeile(MietSatz.VERLAENGERT, 1L,
                        Einsatz.von("laden", "halle-1").mit("bis", "05.01.2027")
                                .mit("resttage", "59"),
                        "&#73bf96halle-1 ist verlaengert - bis 05.01.2027, noch"
                                + " 59 Tage."),
                // GELB und nicht gruen: Kuendigen ist keine Zusage, sondern ein
                // Verlust - der Laden ist weg. Die Kaution darunter ist gruen, denn sie
                // kommt zurueck.
                new Zeile(MietSatz.GEKUENDIGT, 1L, Einsatz.von("laden", "halle-1"),
                        "&#e3c57eDu hast halle-1 gekuendigt."),
                new Zeile(MietSatz.GEKUENDIGT_KAUTION, 1L,
                        Einsatz.von("betrag", "5.000 Mark"),
                        "&#73bf96Kaution zurueck: +5.000 Mark"),
                // ===== Teil C: der taegliche Lauf =====
                // GELB fuer die Warnung und GRAU fuer die Folge: Die erste Haelfte ist
                // die Nachricht, die zweite sagt, was daraus wird. Die Ausfallzahl steht
                // als ORDNUNGSZAHL da ("Ausfall 1 von 3") - eine Mehrzahl liesse sich in
                // MiniMessage nicht beugen, und "noch 1 Tage" waere der Fehler, der in
                // Teil A schon einmal entstanden ist.
                new Zeile(MietSatz.MIETE_GEWARNT, 1L,
                        Einsatz.von("laden", "halle-1").mit("betrag", "500 Mark")
                                .mit("ausfall", "1").mit("schranke", "3"),
                        "&#e3c57eDie Miete fuer halle-1 (500 Mark) konnte nicht abgebucht"
                                + " werden.&#a5b4bf Das war Ausfall 1 von 3 - beim letzten wird"
                                + " geraeumt, und die Kaution verfaellt."),
                // ROT: Der Laden ist weg. Die Kaution STEHT in der Zeile - sie soll das
                // Weglaufen teurer machen als das Kuendigen, und das wirkt nur, wenn der
                // Spieler die Zahl sieht.
                new Zeile(MietSatz.MIETE_GERAEUMT, 1L,
                        Einsatz.von("laden", "halle-1").mit("ausfall", "3")
                                .mit("schranke", "3").mit("kaution", "5.000 Mark"),
                        "&#d9564dhalle-1 ist geraeumt - Ausfall 3 von 3.&#a5b4bf Die Kaution ueber"
                                + " 5.000 Mark ist verfallen."),
                // GELB und nicht rot: Wer abgelaufen ist, hat jeden Tag gezahlt und
                // nichts falsch gemacht. Seine Kaution kommt zurueck, und zwar mit
                // DERSELBEN Zeile wie beim Kuendigen (GEKUENDIGT_KAUTION oben).
                new Zeile(MietSatz.MIETE_ABGELAUFEN, 1L,
                        Einsatz.von("laden", "halle-1").mit("bis", "14.11.2026"),
                        "&#e3c57eDein Vertrag ueber halle-1 ist abgelaufen - er lief bis"
                                + " 14.11.2026.&#a5b4bf Mit /laden mieten nimmst du wieder"
                                + " einen Stand."),
                // Die Zahl steht NACH dem Doppelpunkt und ohne Verb, damit die Zeile
                // auch bei einem einzigen Stapel richtig steht.
                new Zeile(MietSatz.MIETE_INS_FACH, 1L, Einsatz.von("stapel", "5"),
                        "&#a5b4bfDie Ladentruhe ist ins Abholfach gewandert: 5 Stapel. Hol sie"
                                + " mit /laden abholfach."),
                new Zeile(MietSatz.MIETE_VERZUG, 1L,
                        Einsatz.von("laden", "halle-1").mit("betrag", "500 Mark")
                                .mit("ausfall", "2").mit("schranke", "3"),
                        "&#e3c57eDein Laden halle-1 ist in Verzug - Ausfall 2 von 3.&#a5b4bf Sorge"
                                + " fuer 500 Mark auf dem Konto, sonst wird geraeumt."),
                // ===== Teil C: das Abholfach =====
                new Zeile(MietSatz.ABHOLFACH_STAND, 1L, Einsatz.von("stapel", "5"),
                        "&#a5b4bfAbholfach: 5 Stapel. /laden abholfach holt sie."),
                new Zeile(MietSatz.ABHOLFACH_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfDein Abholfach ist leer."),
                // GRUEN: Das Einzige in diesem Bereich, bei dem der Spieler etwas
                // BEKOMMT.
                new Zeile(MietSatz.ABHOLFACH_GEHOLT, 1L, Einsatz.von("stapel", "3"),
                        "&#73bf963 Stapel aus dem Abholfach geholt."),
                new Zeile(MietSatz.ABHOLFACH_BLEIBT, 1L, Einsatz.von("stapel", "2"),
                        "&#a5b4bfNoch im Fach: 2 Stapel - dein Inventar hat keinen Platz"
                                + " mehr."),
                new Zeile(MietSatz.ABHOLFACH_KEIN_PLATZ, 1L, Einsatz.von("stapel", "5"),
                        "&#d9564dDein Inventar ist voll. Im Abholfach: 5 Stapel."),
                // ROT, obwohl nichts verloren ist: Der Spieler soll es dem Team sagen,
                // und dafuer muss die Zeile auffallen.
                new Zeile(MietSatz.ABHOLFACH_UNLESBAR, 1L, Einsatz.von("stapel", "2"),
                        "&#d9564dNicht herausgegeben: 2 Stapel. Das bleibt liegen - bitte sag"
                                + " es dem Team."),
                new Zeile(MietSatz.ABSAGE_KEINE_EINHEIT, 1L,
                        Einsatz.von("laden", "halle-9"),
                        "&#d9564dEinen Stand namens halle-9 gibt es nicht.\n&#a5b4bf/laden zeigt,"
                                + " welche es gibt."),
                new Zeile(MietSatz.ABSAGE_SCHON_VERMIETET, 1L,
                        Einsatz.von("laden", "halle-1"),
                        "&#d9564dhalle-1 ist schon vermietet."),
                // {laden} ist SEIN Laden und nicht der gewuenschte. Wer die zwei
                // vertauscht, laesst einen Spieler suchen, welchen er eigentlich hat -
                // und diese Zeile allein sieht das nicht; dafuer steht MiettextTest.
                new Zeile(MietSatz.ABSAGE_SCHON_EIN_LADEN, 1L,
                        Einsatz.von("laden", "halle-1"),
                        "&#d9564dDu hast schon einen Laden: halle-1.\n&#a5b4bfMit /laden kuendigen"
                                + " gibst du ihn zurueck."),
                // DREI Zahlen: was es kostet, was da ist, was fehlt. Die dritte rechnet
                // das Programm - ein Spieler soll nicht subtrahieren muessen.
                new Zeile(MietSatz.ABSAGE_ZU_WENIG_GELD, 1L,
                        Einsatz.von("kosten", "55.000 Mark")
                                .mit("guthaben", "50.000 Mark")
                                .mit("fehlt", "5.000 Mark"),
                        "&#d9564dDer Abschluss kostet 55.000 Mark, du hast 50.000 Mark - es"
                                + " fehlen 5.000 Mark."),
                new Zeile(MietSatz.ABSAGE_NOCH_ZU_FRUEH, 1L,
                        Einsatz.von("laden", "halle-1").mit("resttage", "40")
                                .mit("dauer", "30"),
                        "&#e3c57ehalle-1 laeuft noch 40 Tage - verlaengern geht, sobald"
                                + " weniger als 30 Tage uebrig sind."),
                new Zeile(MietSatz.ABSAGE_KEIN_LADEN, 1L, Einsatz.keine(),
                        "&#d9564dDu hast keinen Laden.\n&#a5b4bf/laden zeigt, welche Staende frei"
                                + " sind."),
                new Zeile(MietSatz.ABSAGE_FALSCHE_WELT, 1L, Einsatz.keine(),
                        "&#d9564dDie Markthalle steht in Altfurt - dort wird gemietet."),
                new Zeile(MietSatz.ABSAGE_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas hat gerade nicht geklappt - versuch es noch einmal."),

                // ===== Plan 7.4: die Kistenshops =====
                // {ware} ist der KURZNAME aus Shopware.kurzname, also dasselbe Wort, das
                // auf der vierten Schildzeile steht. Ein Plus davor heisst: die Ware ist
                // mehr als ihr Material. Diese Tafel setzt ihn als fertigen Text ein -
                // dass er wirklich so entsteht, ist eine andere Frage und steht in
                // ShopwareTafel.
                new Zeile(ShopSatz.SHOP_ANGELEGT, 1L,
                        Einsatz.von("menge", 16L).mit("ware", "STONE"),
                        "&#73bf96Shop angelegt: 16x STONE"),
                // GOLD und nicht gruen: Die Zeile ist keine Zusage, sondern eine
                // Eigenschaft - und zwar eine, die auffallen soll. Sie kommt HINTER den
                // anderen und ersetzt keine.
                new Zeile(ShopSatz.SHOP_ANGELEGT_BUND, 1L, Einsatz.keine(),
                        "&#c6a15bBundshop: unbegrenzter Vorrat, unbegrenzter Platz,"
                                + " unbegrenztes Geld."),
                // GRAU mit WEISSEM Betrag, und der Punkt gehoert wieder zum grauen
                // Stueck: Derselbe Aufbau wie bei den Preiszeilen der Ladenmiete.
                new Zeile(ShopSatz.SHOP_PREIS_KAUF, 1L,
                        Einsatz.von("preis", "100 Mark"),
                        "&#a5b4bfKunden kaufen fuer &#edf1f3100 Mark&#a5b4bf."),
                new Zeile(ShopSatz.SHOP_PREIS_VERKAUF, 1L,
                        Einsatz.von("preis", "80 Mark"),
                        "&#a5b4bfKunden verkaufen fuer &#edf1f380 Mark&#a5b4bf."),
                // GELB und nicht rot: Ein abgebauter Shop ist kein Fehler. Die zweite
                // Haelfte ist die wichtigere - dass die WARE IN DER KISTE BLEIBT, weiss
                // nur, wer es gesagt bekommt.
                new Zeile(ShopSatz.SHOP_ABGEBAUT, 1L, Einsatz.von("ware", "STONE"),
                        "&#e3c57eShop abgebaut: STONE&#a5b4bf - die Ware bleibt in der Kiste."),

                // DIE ACHT SCHILDABSAGEN. Jede hat ZWEI Zeilen: rot, was falsch ist,
                // grau, wie es richtig geht. Faellt die zweite weg, bleibt ein Spieler
                // am Schild stehen und weiss nicht, was er tippen soll - und genau das
                // ist der Zustand, in dem die Vorbilder ihre Nutzer lassen.
                // {zeile} ist eine Zahl AUS DEM PROGRAMM: Welche Schildzeile falsch ist,
                // weiss nur Shopschild.lies.
                new Zeile(ShopSatz.SHOP_MENGE_KEINE_ZAHL, 1L, Einsatz.von("zeile", 2L),
                        "&#d9564dZeile 2 ist keine Zahl.\n&#a5b4bfDort gehoert die Menge hin,"
                                + " die ein Kunde je Klick bekommt - zum Beispiel 16."),
                new Zeile(ShopSatz.SHOP_MENGE_AUSSERHALB, 1L,
                        Einsatz.von("zeile", 2L).mit("hoechstmenge", 3_456L),
                        "&#d9564dZeile 2: die Menge geht von 1 bis 3.456.\n&#a5b4bfMehr als"
                                + " eine volle Kiste kann ein Handel nicht hergeben."),
                // DIE ABSAGE, DIE AM MEISTEN ERKLAEREN MUSS: Die Preisform ist nicht zu
                // erraten. Darum stehen alle DREI Formen in der Zeile, und zwar weiss
                // hervorgehoben - ein Spieler soll sie abtippen koennen.
                new Zeile(ShopSatz.SHOP_PREIS_FORM, 1L, Einsatz.von("zeile", 3L),
                        "&#d9564dZeile 3 ist keine Preiszeile.\n&#a5b4bfSo geht es: &#edf1f3B 100"
                                + "&#a5b4bf (Kunden kaufen), &#edf1f3S 80&#a5b4bf (Kunden verkaufen) oder"
                                + " &#edf1f3B 100 : S 80&#a5b4bf (beides)."),
                // NENNT, WAS NICHT GEHT: Punkt, Komma und ein angehaengtes Wort sind die
                // drei Versuche, die jeder macht. Das Programm nimmt NUR Ziffern, und
                // zwar weil die Vorbilder mehr angenommen haben - ChestShop PR #522 zum
                // Nullpreis und #30 zum E als Exponent.
                new Zeile(ShopSatz.SHOP_PREIS_KEINE_ZAHL, 1L, Einsatz.von("zeile", 3L),
                        "&#d9564dZeile 3: der Preis ist keine ganze Zahl.\n&#a5b4bfNur"
                                + " Ziffern - kein Punkt, kein Komma, kein k und kein"
                                + " Mio."),
                new Zeile(ShopSatz.SHOP_PREIS_AUSSERHALB, 1L,
                        Einsatz.von("zeile", 3L).mit("hoechstpreis", 10_000_000L),
                        "&#d9564dZeile 3: der Preis geht von 0 bis 10.000.000.\n&#a5b4bfEine"
                                + " 0 bedeutet: diese Richtung gibt es nicht."),
                // EINE EIGENE ABSAGE und nicht die darueber: Null ist fuer EINE der
                // beiden Richtungen erlaubt, nur beide zusammen sind der Fehler.
                new Zeile(ShopSatz.SHOP_PREIS_BEIDE_NULL, 1L, Einsatz.von("zeile", 3L),
                        "&#d9564dZeile 3: beide Preise sind 0.\n&#a5b4bfEiner von beiden"
                                + " genuegt - aber einer muss es sein, sonst ist es ein"
                                + " Geschenk und kein Shop."),
                // DIE ABSAGE, DIE AM MEISTEN GELD RETTET, und sie sagt WARUM. Ein
                // Spieler, der nur "nicht erlaubt" liest, haelt es fuer Willkuer.
                new Zeile(ShopSatz.SHOP_PREIS_VERDREHT, 1L, Einsatz.von("zeile", 3L),
                        "&#d9564dZeile 3: du kaufst teurer an, als du verkaufst.\n"
                                + "&#a5b4bfDas ist eine Maschine, die dein Guthaben an jeden"
                                + " Kunden ausschuettet. S darf nicht ueber B liegen."),
                new Zeile(ShopSatz.SHOP_WARE_FEHLT, 1L, Einsatz.von("zeile", 4L),
                        "&#d9564dZeile 4 ist leer.\n&#a5b4bfDort gehoert die Ware hin - ihr"
                                + " Name, oder ein &#edf1f3?&#a5b4bf fuer das, was in der Kiste"
                                + " liegt."),

                // DIE WELT SAGT NEIN. Dieselbe zweiteilige Form.
                // NENNT DIE DREI ERLAUBTEN BEHAELTER: Ein Ofen, ein Spender und eine
                // Shulkerkiste sehen aus wie Behaelter und sind ausgeschlossen. Ohne
                // diese Zeile sucht der Spieler den Fehler bei seinem Schild.
                new Zeile(ShopSatz.SHOP_KEINE_KISTE, 1L, Einsatz.keine(),
                        "&#d9564dNeben dem Schild steht keine Kiste.\n&#a5b4bfEs geht eine"
                                + " Kiste, eine Redstonetruhe oder ein Fass - direkt"
                                + " daneben, darueber oder darunter, nicht diagonal."),
                // DER FALL, DEN KEIN VORBILD SELBST SCHLIESST: Das Schild auf eigenem
                // Grund, die Kiste einen Block weiter auf fremdem.
                new Zeile(ShopSatz.SHOP_FREMDE_KISTE, 1L, Einsatz.keine(),
                        "&#d9564dAn dieser Kiste darfst du nicht.\n&#a5b4bfSie steht auf"
                                + " fremdem Grund - ein Shop braucht eine Kiste, an die"
                                + " du selbst herankommst."),
                // KOMMT AUCH DEM BESITZER: Preise aendert man durch Abbauen und neu
                // Setzen, denn nur so geht die Aenderung durch die Datenbank.
                // DIE ANDERE HAELFTE DES KISTENSCHUTZES [08.11.2026]: Wer die Kiste
                // nicht oeffnen kann, haengt sonst ein eigenes Schild daneben. Sagt
                // ausdruecklich NICHT "fremder Grund" - draussen gehoert kein Ort
                // jemandem, und der Spieler suchte eine Parzelle, die es nicht gibt.
                new Zeile(ShopSatz.SHOP_FREMDER_SHOP, 1L, Einsatz.keine(),
                        "&#d9564dAn dieser Kiste haengt schon ein fremder Shop.\n&#a5b4bfZwei"
                                + " Schilder an einer Kiste handeln mit derselben"
                                + " Ware - nimm eine eigene Kiste."),
                // KOMMT AUCH DEM BESITZER: Preise aendert man durch Abbauen und neu
                // Setzen, denn nur so geht die Aenderung durch die Datenbank.
                new Zeile(ShopSatz.SHOP_SCHON_EIN_SHOP, 1L, Einsatz.keine(),
                        "&#d9564dHier haengt schon ein Shop.\n&#a5b4bfZum Aendern bau das"
                                + " Schild ab und setz ein neues - so bleibt das Schild"
                                + " bei dem, was der Shop wirklich tut."),
                // NENNT BEIDE FAELLE - leer und mehrere Arten -, weil der Spieler von
                // aussen nicht sieht, welcher vorliegt. UND dass verzaubert eine eigene
                // Art ist: Das ist die Folge der Entscheidung vom 08.11.2026 und von
                // aussen nicht zu erraten.
                new Zeile(ShopSatz.SHOP_WARE_UNKLAR, 1L, Einsatz.keine(),
                        "&#d9564dDie Kiste sagt nicht, was du handeln willst.\n&#a5b4bfFuer"
                                + " ein &#edf1f3?&#a5b4bf muss genau EINE Art darin liegen. Eine"
                                + " verzauberte und eine gewoehnliche Spitzhacke sind"
                                + " zwei Arten."),
                // GIBT IHM SEINE EIGENE EINGABE ZURUECK, weiss hervorgehoben: Oft ist es
                // ein Leerzeichen zu viel, und das sieht nur, wer liest, was das
                // Programm gelesen hat.
                new Zeile(ShopSatz.SHOP_WARE_UNBEKANNT, 1L,
                        Einsatz.von("getippt", "STEIN"),
                        "&#d9564dDen Gegenstand &#edf1f3STEIN&#d9564d gibt es nicht.\n&#a5b4bfLeg die"
                                + " Ware in die Kiste und schreib ein &#edf1f3?&#a5b4bf - das geht"
                                + " immer, auch bei verzauberten Sachen."),
                new Zeile(ShopSatz.SHOP_KEIN_BUNDRECHT, 1L, Einsatz.keine(),
                        "&#d9564dBundshops darfst du nicht anlegen.\n&#a5b4bfLass die erste"
                                + " Zeile leer, dann wird es dein eigener Shop."),
                // DAS LADENRECHT [Plan 16, Teil E3]. {was} steht hier von Hand, denn
                // diese Tafel haelt das BILD des Satzes fest - im Spiel kommt es als
                // Wort aus freistadt.auflage. Dass der RICHTIGE Wert ankommt, prueft
                // ShoptextTest durch die echte Naht; eine Bildtafel kann das nie.
                // Sein Laden ist weg, weil die TAGESGEBUEHR nicht zu zahlen war
                // [Teil E6]. SAGT AUSDRUECKLICH, DASS DIE WARE NOCH DA IST - ohne das
                // sucht er sein Lager.
                new Zeile(ShopSatz.SHOP_LADENGEBUEHR_WEG, 1L,
                        Einsatz.von("stadt", "annastadt").mit("gebuehr", "10 Mark"),
                        "&#d9564dDein Laden in annastadt ist abgebaut.\n&#a5b4bfDie"
                                + " Tagesgebuehr von 10 Mark war nicht zu zahlen."
                                + " Deine Ware liegt noch in der Kiste - setz ein neues"
                                + " Schild, wenn du wieder zahlen kannst."),
                // Die Ladengebuehr, die er nicht zahlen kann [Teil E6]. EIN
                // ANDERER Satz als kein-ladenrecht: Dort darf NIEMAND einen Laden
                // anlegen, hier darf er nur gerade nicht.
                new Zeile(ShopSatz.SHOP_LADENGEBUEHR_ZU_TEUER, 1L,
                        Einsatz.von("gebuehr", "250 Mark"),
                        "&#d9564dEin Laden in dieser Stadt kostet 250 Mark - das hast du"
                                + " nicht.\n&#a5b4bfDie Gebuehr geht in die Stadtkasse; sie"
                                + " stellt der Betreiber ein."),
                new Zeile(ShopSatz.SHOP_MEHR_ALS_DIE_ARBEIT, 1L,
                        Einsatz.von("gebuehr", "25 Mark"),
                        "&#d9564dDer Bund zahlt fuer diese Menge hoechstens 25 Mark.\n"
                                + "&#a5b4bfMehr gibt er fuer diese Ware nicht."),
                new Zeile(ShopSatz.SHOP_OHNE_LOHN, 1L, Einsatz.keine(),
                        "&#d9564dFuer diese Ware steht kein Lohn zum Vergleichen.\n"
                                + "&#a5b4bfDer Bund kauft sie nur an, wenn der Betreiber"
                                + " sie freigibt."),
                new Zeile(ShopSatz.SHOP_KEIN_LADENRECHT, 1L,
                        Einsatz.von("stadt", "Annastadt")
                                .mit("was", "ein Regeltext"),
                        "&#d9564dAnnastadt hat noch kein Ladenrecht\n&#a5b4bfEs fehlt: ein"
                                + " Regeltext. Bestehende Laeden handeln weiter."),
                // HIER GEHT GAR KEIN Spielershop [Chat 27.11.2026]. OHNE Platzhalter,
                // und die Zeile nennt die zwei Orte, an denen es GEHT: Wer "nicht
                // hier" liest, fragt "wo denn" - die Antwort muss mitkommen.
                new Zeile(ShopSatz.SHOP_KEIN_HANDELSPLATZ, 1L, Einsatz.keine(),
                        "&#d9564dHier darf kein Shop stehen\n&#a5b4bfKistenshops gehen"
                                + " in einer Ladeneinheit der Markthalle und in einer"
                                + " Freistadt mit Stadtrecht."),
                // SAGT AUSDRUECKLICH "NOCH EINMAL VERSUCHEN": Eine Absage ohne Ausweg
                // liest ein Spieler als Verbot, baut sein Schild ab und kommt nicht
                // wieder. Dieselbe Linie wie wache.schutz.laden-gestoert.
                new Zeile(ShopSatz.SHOP_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Shop liess sich nicht anlegen.\n&#a5b4bfDas Schild"
                                + " bleibt stehen - versuch es noch einmal. Bleibt es"
                                + " dabei, sieh im Serverprotokoll nach."),

                // DIE VIER HANDBALKEN. Genau EINE Zeile - keine Umbruchmarke, denn
                // sendActionBar nimmt ein Component. Derselbe Aufbau wie
                // wache.schutz.fremde-parzelle: Absage rot, der fremde Name weiss, und
                // das Leerzeichen davor gehoert zum ROTEN Stueck.
                new Zeile(ShopSatz.SHOP_SCHUTZ_SCHILD, 1L,
                        Einsatz.von("besitzer", "Anna"),
                        "&#d9564dDieser Shop gehoert &#edf1f3Anna"),
                // EIN EIGENER SATZ und nicht derselbe wie beim Schild: Der Spieler soll
                // lesen, WARUM eine gewoehnlich aussehende Kiste geschuetzt ist.
                new Zeile(ShopSatz.SHOP_SCHUTZ_KISTE, 1L,
                        Einsatz.von("besitzer", "Anna"),
                        "&#d9564dDiese Kiste ist der Shop von &#edf1f3Anna"),
                // DER DRITTE SATZ OHNE PLATZHALTER: Ein Bundshop hat keinen Besitzer, den
                // man nennen koennte, und ein Wert, in dem manchmal ein Mensch und
                // manchmal eine Einrichtung steht, zwingt zu einem Satz fuer beide.
                new Zeile(ShopSatz.SHOP_SCHUTZ_BUND, 1L, Einsatz.keine(),
                        "&#d9564dDas ist ein Shop des Bundes"),
                // DIE UEBERRASCHENDSTE DER FUENF: Der Traegerblock sieht nach nichts aus -
                // ein Stein unter einem Stehschild. Der Satz muss den Grund nennen, sonst
                // haelt der Spieler ihn fuer kaputt.
                new Zeile(ShopSatz.SHOP_SCHUTZ_TRAEGER, 1L, Einsatz.keine(),
                        "&#d9564dDaran haengt ein fremdes Shopschild"),
                // DER FUENFTE [08.11.2026], fuer den einen Fall, in dem die zwei
                // Richtungen der Ablage auseinandergehen: geschuetzt ja, Besitzer
                // unbekannt. Ohne ihn stuende hier "der Shop von -".
                new Zeile(ShopSatz.SHOP_SCHUTZ_UNLESBAR, 1L, Einsatz.keine(),
                        "&#d9564dDiese Kiste ist geschuetzt - versuch es noch einmal"),

                // DER HANDEL [08.11.2026]. Alles Handbalken, genau EINE Zeile -
                // ein Spieler, der zwanzig Stapel kauft, klickt zwanzigmal, und
                // zwanzig Chatzeilen waeren ein Regen.
                //
                // KEINE GEBUEHR IN DER KAUFZEILE: Beim Kauf zahlt sie der
                // SHOPBESITZER. Der Kunde zahlt den Preis vom Schild und nichts
                // darueber - eine Zeile, die ihm den Abzug eines anderen nennt,
                // liest sich wie ein Abzug bei ihm.
                new Zeile(ShopSatz.SHOP_KAUF_GELUNGEN, 1L, Einsatz
                        .von("menge", 16L)
                        .mit("ware", "STONE")
                        .mit("preis", "100 Mark"),
                        "&#73bf96Gekauft: 16x STONE&#a5b4bf fuer &#edf1f3100 Mark"),
                new Zeile(ShopSatz.SHOP_VERKAUF_GELUNGEN, 1L, Einsatz
                        .von("menge", 16L)
                        .mit("ware", "STONE")
                        .mit("preis", "80 Mark"),
                        "&#73bf96Verkauft: 16x STONE&#a5b4bf fuer &#edf1f380 Mark"),
                // DREI ZAHLEN IN EINER ZEILE, und das ist Absicht: Wer 100 am
                // Schild liest und 95 bekommt, sucht den Fehler beim Shop. Eine
                // Zusage, die eine ihrer Zahlen nicht nennt, traegt keine.
                new Zeile(ShopSatz.SHOP_VERKAUF_GEBUEHR, 1L, Einsatz
                        .von("menge", 16L)
                        .mit("ware", "STONE")
                        .mit("preis", "100 Mark")
                        .mit("gebuehr", "7 Mark")
                        .mit("erloes", "93 Mark"),
                        "&#73bf96Verkauft: 16x STONE&#a5b4bf fuer &#edf1f393 Mark&#a5b4bf von 100 Mark,"
                                + " 7 Mark Marktgebuehr"),

                // DIE ELF ABSAGEN DES HANDELS. Jede nennt, WAS fehlt - "das geht
                // nicht" laesst einen Kunden dreimal klicken und dann aufhoeren.
                //
                // Die zwei Richtungsabsagen sagen, was STATTDESSEN geht: Ein Shop
                // mit nur einem Preis sieht aus wie jeder andere, und ohne den
                // Hinweis probiert niemand die andere Maustaste.
                new Zeile(ShopSatz.SHOP_VERKAUFT_NICHT, 1L, Einsatz.keine(),
                        "&#d9564dDieser Shop verkauft nichts&#a5b4bf - mit Linksklick kannst"
                                + " du ihm etwas verkaufen."),
                new Zeile(ShopSatz.SHOP_KAUFT_NICHT_AN, 1L, Einsatz.keine(),
                        "&#d9564dDieser Shop kauft nichts an&#a5b4bf - mit Rechtsklick kaufst"
                                + " du bei ihm."),
                // NICHT ROT: Das ist kein Fehler des Spielers, sondern eine
                // Auskunft. Und sie kommt nur beim Rechtsklick - beim Linksklick
                // baut der Besitzer sein Schild ab, und zwei Antworten auf eine
                // Tat liest niemand als zwei.
                new Zeile(ShopSatz.SHOP_EIGENER_SHOP, 1L, Einsatz.keine(),
                        "&#a5b4bfDas ist dein eigener Shop - nimm die Ware aus der"
                                + " Kiste."),
                // DER EINZIGE FALL, DEN NUR DER BESITZER BEHEBEN KANN - darum
                // sagt der Satz, dass man es ihm sagen soll.
                new Zeile(ShopSatz.SHOP_WARE_UNLESBAR, 1L, Einsatz.keine(),
                        "&#d9564dDieser Shop handelt nicht mehr&#a5b4bf - sag es seinem"
                                + " Besitzer."),
                new Zeile(ShopSatz.SHOP_AUSVERKAUFT, 1L,
                        Einsatz.von("ware", "STONE"),
                        "&#d9564dAusverkauft: STONE"),
                // MIT DER MENGE DES SHOPS: Ein Shop, der 16 Stueck je Handel
                // nimmt, lehnt auch 15 ab - ohne die Zahl sieht der Kunde seine
                // Ware im Rucksack und die Absage auf dem Schirm.
                new Zeile(ShopSatz.SHOP_KEINE_WARE, 1L, Einsatz
                        .von("menge", 16L)
                        .mit("ware", "STONE"),
                        "&#d9564dDu brauchst 16x STONE"),
                new Zeile(ShopSatz.SHOP_KEIN_PLATZ, 1L, Einsatz.keine(),
                        "&#d9564dIn deinem Rucksack ist kein Platz"),
                // EIN EIGENER SATZ und nicht derselbe wie beim Rucksack: Der
                // Kunde kann daran nichts aendern, und ein Satz, der ihn zum
                // Aufraeumen auffordert, schickt ihn ins Leere.
                new Zeile(ShopSatz.SHOP_KISTE_VOLL, 1L, Einsatz.keine(),
                        "&#d9564dDie Kiste dieses Shops ist voll"),
                new Zeile(ShopSatz.SHOP_KEIN_GELD, 1L,
                        Einsatz.von("preis", "100 Mark"),
                        "&#d9564dDafuer brauchst du 100 Mark"),
                // NENNT DEN BESITZER NICHT: Wer wie viel Geld hat, ist nicht die
                // Sache eines Kunden, und der Name steht am Schild.
                new Zeile(ShopSatz.SHOP_PLEITE, 1L, Einsatz.keine(),
                        "&#d9564dDieser Shop kann das nicht zahlen"),
                // SAGT AUSDRUECKLICH, DASS KEIN GELD WEG IST. Das ist die Zusage,
                // die der Handel wirklich haelt: Was nach dem Zahlen scheitert,
                // wird erstattet.
                new Zeile(ShopSatz.SHOP_HANDEL_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Handel ist nicht zustande gekommen&#a5b4bf - dein Geld"
                                + " ist nicht weg."),
                new Zeile(ShopSatz.SHOP_HANDEL_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dDer Handel ging nicht durch&#a5b4bf - gebuchtes Geld kommt"
                                + " von selbst zurueck."),

                // Das Blockbuch (Moderation). Die ZEIT kommt aus dem eigenen Muster und
                // die TAT aus dem eigenen Wort, nicht als getippte Zeichenkette: Beide
                // haben keine eigene Tafelzeile - ein Art.MUSTER und ein Art.WORT
                // koennen keine haben -, und so haengen sie trotzdem an einer Bildprobe.
                new Zeile(BlockSatz.KOPF_ORT, 1L,
                        Einsatz.von("ort", "altfurt 62/-60/8").mit("anzahl", 3L),
                        "&#c6a15bBlockbuch&#a5b4bf an altfurt 62/-60/8 - 3 Eintraege:"),
                new Zeile(BlockSatz.KOPF_SPIELER, 1L,
                        Einsatz.von("spieler", "Anna").mit("anzahl", 2L),
                        "&#c6a15bBlockbuch&#a5b4bf von Anna - 2 Eintraege:"),
                new Zeile(BlockSatz.ZEILE, 1L,
                        Einsatz.von("zeit", sprache.muster(BlockSatz.ZEIT_MUSTER)
                                        .format(BLOCKBUCH_ZEIT))
                                .mit("spieler", "Anna")
                                .mit("tat", sprache.wort(BlockSatz.TAT_ABBAUEN,
                                        Einsatz.keine()))
                                .mit("block", "oak_log"),
                        "&#a5b4bf  09.11.2026 14:30  Anna baute ab oak_log"),
                // DER FUND, BEI DEM NICHTS PASSIERT IST. Ein eigener Satz und nicht ein
                // eingesetztes Wort: Ein Dutzend dieser Zeilen an einer fremden Parzelle
                // soll beim Durchlesen auffallen, und eine Zeile, die sich nur in einem
                // Wort unterscheidet, tut das nicht.
                new Zeile(BlockSatz.ZEILE_ABGEWIESEN, 1L,
                        Einsatz.von("zeit", sprache.muster(BlockSatz.ZEIT_MUSTER)
                                        .format(BLOCKBUCH_ZEIT))
                                .mit("spieler", "Bert")
                                .mit("tat", sprache.wort(BlockSatz.TAT_SETZEN,
                                        Einsatz.keine()))
                                .mit("block", "stone"),
                        "&#6e7a82  09.11.2026 14:30&#d9564d  x Bert setzte stone"),
                new Zeile(BlockSatz.ZEILE_MIT_ORT, 1L,
                        Einsatz.von("zeit", sprache.muster(BlockSatz.ZEIT_MUSTER)
                                        .format(BLOCKBUCH_ZEIT))
                                .mit("ort", "altfurt 62/-60/8")
                                .mit("tat", sprache.wort(BlockSatz.TAT_BENUTZEN,
                                        Einsatz.keine()))
                                .mit("block", "chest"),
                        "&#a5b4bf  09.11.2026 14:30  altfurt 62/-60/8 benutzte chest"),
                new Zeile(BlockSatz.ZEILE_MIT_ORT_ABGEWIESEN, 1L,
                        Einsatz.von("zeit", sprache.muster(BlockSatz.ZEIT_MUSTER)
                                        .format(BLOCKBUCH_ZEIT))
                                .mit("ort", "markstadt 7/71/13")
                                .mit("tat", sprache.wort(BlockSatz.TAT_BENUTZEN,
                                        Einsatz.keine()))
                                .mit("block", "chest"),
                        "&#6e7a82  09.11.2026 14:30&#d9564d  x markstadt 7/71/13 benutzte chest"),
                // SAGT, WARUM nichts da sein kann. Ohne den Hinweis sucht der Moderator
                // den Fehler im Plugin, obwohl die Welt abgewaehlt oder die Frist um
                // sein kann.
                new Zeile(BlockSatz.LEER_ORT, 1L,
                        Einsatz.von("ort", "altfurt 62/-60/8"),
                        "&#a5b4bfZu altfurt 62/-60/8 steht nichts im Blockbuch - die Welt kann"
                                + " abgewaehlt sein, oder die Frist hat es geholt."),
                new Zeile(BlockSatz.LEER_SPIELER, 1L, Einsatz.von("spieler", "Anna"),
                        "&#a5b4bfZu Anna steht nichts im Blockbuch."),
                // NENNT DIE REICHWEITE: Wer einen Block weit weg anschaut, soll nicht
                // raten, ob das Buch leer ist oder der Blick zu weit ging.
                new Zeile(BlockSatz.KEIN_BLOCK, 1L, Einsatz.von("reichweite", 6L),
                        "&#a5b4bfDu siehst keinen Block an&#6e7a82 (Reichweite 6 Bloecke). Nach"
                                + " einem Spieler fragt /freimarken blockbuch"
                                + " spieler <name>."),
                // "Nichts aufgeschrieben" ist NICHT "nichts geschehen" - genau den
                // Unterschied muss ein Moderator kennen, bevor er jemanden freispricht.
                new Zeile(BlockSatz.AUS, 1L, Einsatz.keine(), "&#e3c57eIn dieser Welt schreibt das Blockbuch nichts&#a5b4bf - welche"
                                + " Bloecke hier gesetzt oder abgebaut wurden, steht"
                                + " nirgends (Behaelter stehen trotzdem im Truhenbuch)."
                                + " Einstellbar unter blockbuch.welten in der config.yml."),
                // Und ein Netzfehler darf nicht aussehen wie ein Freispruch.
                new Zeile(BlockSatz.GESTOERT, 1L, Einsatz.keine(), "&#d9564dDas Blockbuch antwortet nicht&#a5b4bf - der Grund steht im"
                                + " Serverprotokoll. Das ist KEIN Freispruch."),
                new Zeile(BlockSatz.UNBEKANNT, 1L, Einsatz.von("name", "annna"),
                        "&#d9564dDen Spieler annna kennt dieser Server nicht."),
                // DER RUECKWEG [26.11.2026]. Zweistufig, und die Zeilen sind die
                // Stufen: Die Vorschau nennt Kasten und Zahlen UND den fertigen
                // Befehl - ohne ihn muesste der Moderator den Ort abtippen, an dem
                // er gerade steht, und ein Schritt dazwischen traefe den falschen
                // Kasten.
                new Zeile(BlockSatz.RUECKWEG_KOPF, 1L,
                        Einsatz.von("ort", "altfurt 100/70/200").mit("radius", 10L).mit("minuten", 30L),
                        "&#c6a15bRueckweg&#a5b4bf um altfurt 100/70/200,"
                                + " Radius 10, letzte 30 Minuten:"),
                new Zeile(BlockSatz.RUECKWEG_ZAHLEN, 1L,
                        Einsatz.von("zeilen", 2L).mit("wegnehmen", 1L).mit("herstellen", 1L),
                        "&#a5b4bf  Zeilen: 2 - wegnehmen: 1, herstellen: 1"),
                new Zeile(BlockSatz.RUECKWEG_ROH, 1L,
                        Einsatz.von("anzahl", 3L),
                        "&#e3c57e  Ohne Vorzustand: 3&#6e7a82 - dort kommt der"
                                + " Block zurueck, aber nicht seine Blickrichtung; wo in"
                                + " Wasser gebaut wurde, kommt Luft."),
                new Zeile(BlockSatz.RUECKWEG_BEFEHL, 1L,
                        Einsatz.von("befehl", "/freimarken blockbuch zurueck 10 30 bei altfurt 100 70 200 bestaetigen"),
                        "&#a5b4bf  Ausfuehren mit: &#e3c57e/freimarken"
                                + " blockbuch zurueck 10 30 bei altfurt 100 70 200"
                                + " bestaetigen"),
                new Zeile(BlockSatz.RUECKWEG_LEER, 1L,
                        Einsatz.von("ort", "altfurt 100/70/200").mit("minuten", 30L),
                        "&#a5b4bfUm altfurt 100/70/200 steht in den letzten 30"
                                + " Minuten nichts, was zurueckzunehmen waere."),
                new Zeile(BlockSatz.RUECKWEG_ZU_VIELE, 1L,
                        Einsatz.von("zeilen", 2L).mit("grenze", 5000L),
                        "&#d9564dMindestens 2 Zeilen&#a5b4bf - die Grenze"
                                + " liegt bei 5.000, und NICHTS wurde getan. Ein Rueckweg"
                                + " in Haeppchen waere nicht nur unvollstaendig, er"
                                + " waere falsch: Er nimmt die aelteste Zeile je Block,"
                                + " und ein Schnitt mitten hindurch stellte den"
                                + " Zwischenstand her. Nimm einen kleineren Radius oder"
                                + " ein kuerzeres Fenster."),
                new Zeile(BlockSatz.RUECKWEG_ZU_WEIT, 1L,
                        Einsatz.von("radius", 10L).mit("hoechstens", 50L),
                        "&#d9564dRadius 10 ist zu gross&#a5b4bf - hoechstens"
                                + " 50. Einstellbar unter"
                                + " blockbuch.rueckweg.hoechster-radius."),
                new Zeile(BlockSatz.RUECKWEG_ZU_LANG, 1L,
                        Einsatz.von("minuten", 30L).mit("hoechstens", 50L),
                        "&#d9564d30 Minuten sind zu viel&#a5b4bf - hoechstens"
                                + " 50. Einstellbar unter"
                                + " blockbuch.rueckweg.hoechste-minuten."),
                new Zeile(BlockSatz.RUECKWEG_UNBEKANNTE_WELT, 1L,
                        Einsatz.von("welt", "hochwald").mit("welten", "altfurt, nether"),
                        "&#d9564dDie Welt hochwald gibt es nicht.&#6e7a82 Es"
                                + " gibt: altfurt, nether"),
                new Zeile(BlockSatz.RUECKWEG_FERTIG, 1L,
                        Einsatz.von("gesetzt", 7L).mit("zeilen", 2L),
                        "&#73bf96Rueckweg gelaufen&#a5b4bf - 7 Bloecke"
                                + " gesetzt, 2 Zeilen gemerkt."),
                new Zeile(BlockSatz.RUECKWEG_MISSLUNGEN, 1L,
                        Einsatz.von("anzahl", 3L),
                        "&#d9564d  Nicht gesetzt: 3&#6e7a82 - diesen Block"
                                + " kennt der Server nicht (mehr). Die Zeilen sind"
                                + " trotzdem gemerkt, sonst versuchte jeder weitere Lauf"
                                + " dasselbe wieder."),
                new Zeile(BlockSatz.RUECKWEG_OHNE_INHALT, 1L,
                        Einsatz.von("anzahl", 2L),
                        "&#e3c57e  Leer zurueck: 2&#6e7a82 - Behaelter ohne Inhalt,"
                                + " Schilder ohne Text. Der Inhalt fiel beim Abbau heraus;"
                                + " ihn zurueckzulegen hiesse ihn zu verdoppeln. Von Hand"
                                + " nachsehen."),
                new Zeile(BlockSatz.RUECKWEG_KEIN_ORT, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDu hast keinen Ort&#6e7a82 - von der Konsole"
                                + " geht /freimarken blockbuch zurueck <radius>"
                                + " <minuten> bei <welt> <x> <y> <z>."),
                new Zeile(BlockSatz.RUECKWEG_KEINE_HOEHE, 1L,
                        Einsatz.von("hoehe", -70L).mit("unten", -64L).mit("oben", 319L),
                        "&#d9564dDie Hoehe -70 gibt es in dieser Welt"
                                + " nicht&#a5b4bf - sie reicht von -64 bis 319."),

                // /shop freigeben - der SCHLUESSEL zu einer fremden Shopkiste.
                // Die Zusage-Zeile nennt AUSDRUECKLICH, was die Freigabe erlaubt und
                // was nicht: Sonst muesste der Besitzer raten, wie weit er gerade
                // Vertrauen verschenkt hat.
                new Zeile(ShopSatz.SHOP_FREIGEGEBEN, 1L,
                        Einsatz.von("spieler", "Bert"), "&#73bf96Bert darf jetzt an diesen Shop&#a5b4bf - Kiste oeffnen und abbauen."
                                + " Ein eigenes Schild daran haengen kann er nicht."),
                new Zeile(ShopSatz.SHOP_GESPERRT, 1L,
                        Einsatz.von("spieler", "Bert"), "&#e3c57eBert darf nicht mehr an diesen Shop."),
                new Zeile(ShopSatz.SHOP_SCHON_FREI, 1L,
                        Einsatz.von("spieler", "Bert"), "&#a5b4bfBert darf schon an diesen Shop."),
                new Zeile(ShopSatz.SHOP_NICHT_FREI, 1L,
                        Einsatz.von("spieler", "Bert"), "&#a5b4bfBert durfte ohnehin nicht an diesen Shop."),
                new Zeile(ShopSatz.SHOP_FREIGABEN_KOPF, 1L,
                        Einsatz.von("anzahl", 2L), "&#c6a15bAn diesem Shop duerfen 2 ausser dir:"),
                new Zeile(ShopSatz.SHOP_FREIGABEN_ZEILE, 1L,
                        Einsatz.von("spieler", "Bert"), "&#a5b4bf  Bert"),
                new Zeile(ShopSatz.SHOP_FREIGABEN_LEER, 1L, Einsatz.keine(), "&#a5b4bfAusser dir darf niemand an diesen Shop."),
                new Zeile(ShopSatz.SHOP_KEIN_SCHILD, 1L,
                        Einsatz.von("reichweite", 5L), "&#a5b4bfDu siehst kein Shopschild an&#6e7a82 (Reichweite 5 Bloecke). Stell"
                                + " dich vor dein Schild und tippe /shop freigeben"
                                + " <name>."),
                // Freigeben darf NUR der Besitzer - nicht das Team, nicht ein schon
                // Freigegebener. Sonst waere der Schluessel selbst weitergebbar.
                new Zeile(ShopSatz.SHOP_NICHT_DEINER, 1L, Einsatz.keine(), "&#d9564dDieser Shop gehoert dir nicht.&#a5b4bf Freigeben darf nur, wem der"
                                + " Laden gehoert."),
                new Zeile(ShopSatz.SHOP_BUND_NICHT_FREIGEBBAR, 1L, Einsatz.keine(),
                        "&#a5b4bfEin Bundshop gehoert niemandem - freigeben kann ihn darum"
                                + " auch niemand. Wer an ihn darf, entscheidet das"
                                + " Recht freimarken.shop.bund."),
                new Zeile(ShopSatz.SHOP_SELBST, 1L, Einsatz.keine(), "&#a5b4bfAn deinen eigenen Shop darfst du ohnehin."),
                new Zeile(ShopSatz.SHOP_UNBEKANNT, 1L, Einsatz.von("name", "bertt"),
                        "&#d9564dDen Spieler bertt kennt dieser Server nicht."),
                // SAGT, DASS SICH NICHTS GEAENDERT HAT. Beim Sperren ist das die
                // wichtigere Haelfte: Wer glaubt, jemanden ausgesperrt zu haben, und
                // der kommt weiter hinein, merkt es womoeglich nie.
                new Zeile(ShopSatz.SHOP_FREIGABE_GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Freigabe liess sich nicht speichern&#a5b4bf - es hat sich"
                                + " NICHTS geaendert. Der Grund steht im"
                                + " Serverprotokoll."),
                // /shop liste - die eigenen Laeden, auf Seiten. Die Zeile traegt die
                // STELLE vorn: Das ist der Zweck dieser Liste, nicht die Ware.
                new Zeile(ShopSatz.SHOP_LISTE_LEER, 1L, Einsatz.keine(), "&#a5b4bfDu hast noch keinen Kistenshop. Einer entsteht aus einem"
                                + " Schild an einer Kiste - die erste Zeile bleibt leer, dann"
                                + " Menge, Preis und Ware."),
                new Zeile(ShopSatz.SHOP_LISTE_KOPF, 1L,
                        Einsatz.von("anzahl", 3L).mit("seite", 1L).mit("seiten", 2L),
                        "&#c6a15bDeine Kistenshops (3) - Seite 1 von 2"),
                // Die beiden Preisstuecke sind Art.WORT und stehen darum NICHT in
                // dieser Tafel - sie werden nie allein gesendet. Eingesetzt werden sie
                // hier fertig, genau wie der Zweig sie baut.
                new Zeile(ShopSatz.SHOP_LISTE_ZEILE, 1L,
                        Einsatz.von("welt", "freimarken:altfurt").mit("x", 60L)
                                .mit("y", 71L).mit("z", 6L).mit("menge", 16L)
                                .mit("ware", "Stein")
                                .mit("kauf", " \u00b7 Kauf 100 Mark")
                                .mit("verkauf", " \u00b7 Ankauf 80 Mark"),
                        "&#a5b4bf  freimarken:altfurt 60/71/6 · 16x Stein · Kauf 100 Mark"
                                + " · Ankauf 80 Mark"),
                new Zeile(ShopSatz.SHOP_LISTE_WEITER, 1L,
                        Einsatz.von("naechste", 2L), "&#6e7a82/shop liste 2 zeigt die naechste Seite"),
                new Zeile(ShopSatz.SHOP_LISTE_KEINE_SEITE, 1L,
                        Einsatz.von("seite", 9L).mit("seiten", 2L), "&#a5b4bfSeite 9 gibt es nicht - deine Shops stehen auf 2 Seiten."),
                new Zeile(ShopSatz.SHOP_LISTE_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDeine Shopliste liess sich nicht lesen&#a5b4bf - deine Laeden"
                                + " sind deswegen NICHT weg. Der Grund steht im"
                                + " Serverprotokoll."),

                // --- Der ANKAUF DES BUNDES am Schild [10.11.2026] ---------------
                //
                // SIEBEN Zeilen standen hier am Mittag und sechs sind am Nachmittag
                // wieder gegangen - mit der Tafel bundesmarkt.ankauf. Sie sagten, was an
                // einer Tafel schiefgeht; ohne Tafel gibt es keinen dieser Faelle.
                // Geblieben ist der DECKEL, und der ist der Grund des ganzen Schrittes.
                new Zeile(ShopSatz.SHOP_BUND_DECKEL, 1L, Einsatz.keine(),
                        "&#e3c57eHeute ist genug verkauft - morgen kauft der Bund wieder."),
                // /shop bund einlesen: die Bilanz, darunter je Absage die Stelle.
                new Zeile(ShopSatz.SHOP_BUND_EINGELESEN, 1L,
                        Einsatz.von("neu", 46L).mit("absagen", 2L),
                        "&#73bf96Neue Bundstaende: 46&#a5b4bf - Absagen: 2"),
                new Zeile(ShopSatz.SHOP_BUND_ABSAGE, 1L,
                        Einsatz.von("x", -12L).mit("y", -60L).mit("z", 7L)
                                .mit("grund", "Neben dem Schild steht keine Kiste."),
                        "&#a5b4bf  -12 -60 7: Neben dem Schild steht keine Kiste."),

                // --- Die Freie Truhe [Teil D]: ACHT Zeilen -------------------
                //
                // ZWEI PAARE MIT ZWEI BLICKWINKELN, und in beiden Paaren stehen hier
                // darum verschiedene WORTE und nicht verschiedene Zahlen: offen gegen
                // offen-frei (mit Deckel eine Zahl, ohne Deckel ein eigener Satz) und
                // zurueck gegen behalten (was dableibt, was mitkommt). Wer zwei von
                // ihnen vertauscht, bekommt hier eine rote Probe - und nicht einen
                // Spieler, der "nimm, was du brauchst" liest und am Deckel steht.
                new Zeile(TruheSatz.OFFEN, 1L, Einsatz.von("frei", 11),
                        "&#a5b4bfFreie Truhe - heute kannst du noch &#edf1f311&#a5b4bf Gegenstaende"
                                + " behalten. Hineinlegen darfst du immer."),
                new Zeile(TruheSatz.OFFEN_FREI, 1L, Einsatz.keine(),
                        "&#a5b4bfFreie Truhe - nimm, was du brauchst, und lege hinein, was du"
                                + " nicht brauchst."),
                new Zeile(TruheSatz.DECKEL, 1L, Einsatz.von("deckel", 16),
                        "&#e3c57eHeute hast du deine 16 Gegenstaende aus der Freien"
                                + " Truhe&#a5b4bf - morgen ist sie wieder voll."),
                new Zeile(TruheSatz.BESETZT, 1L, Einsatz.keine(),
                        "&#e3c57eJemand sieht gerade in die Freie Truhe&#a5b4bf - einen"
                                + " Augenblick."),
                new Zeile(TruheSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Freie Truhe antwortet gerade nicht&#a5b4bf - dein Tagesstand"
                                + " liess sich nicht lesen. Der Grund steht im"
                                + " Serverprotokoll."),
                new Zeile(TruheSatz.BEHALTEN, 1L,
                        Einsatz.von("stueck", 9).mit("frei", 7),
                        "&#a5b4bf9 Gegenstaende behalten - heute noch &#edf1f37&#a5b4bf frei."),
                new Zeile(TruheSatz.ZURUECK, 1L,
                        Einsatz.von("stueck", 14).mit("deckel", 16),
                        "&#e3c57e14 Gegenstaende gehen zurueck in die Truhe&#a5b4bf - mehr als 16"
                                + " am Tag nimmt niemand mit."),
                new Zeile(TruheSatz.VERBOTEN, 1L, Einsatz.von("ware", "WRITTEN_BOOK"),
                        "&#e3c57eWRITTEN_BOOK gehoert nicht in die Freie Truhe&#a5b4bf - du"
                                + " bekommst es zurueck."),

                // --- /freistadt [11.11.2026] ----------------------------------------
                new Zeile(ReiseSatz.WARP_STADT_UNBEKANNT, 1L,
                        Einsatz.von("name", "neustadt"),
                        "&#d9564dDie Freistadt neustadt gibt es nicht.\n"
                                + "&#a5b4bfWelche es gibt, zeigt /freistadt."),
                new Zeile(ReiseSatz.WARP_STADT_OHNE_NAMEN, 1L, Einsatz.keine(),
                        "&#a5b4bfWelche Freistadt? Die Namen zeigt /freistadt."),
                new Zeile(ReiseSatz.WARP_STADT_KEINE_WELT, 1L, Einsatz.keine(),
                        "&#d9564dDie Welt der Freistaedte fehlt - sag es dem Betreiber."),

                new Zeile(FreistadtSatz.KOPF, 1L, Einsatz.keine(), "&#c6a15bDie Freistaedte"),
                new Zeile(FreistadtSatz.ZEILE, 1L,
                        Einsatz.von("name", "neustadt").mit("besitzer", "Anna")
                                .mit("feld", "3/-7"), "&#a5b4bf  neustadt&#6e7a82 - von Anna, Feld 3/-7"),
                // --- Teil E3: die Auflage am Teleporter --------------------------
                new Zeile(ReiseSatz.WARP_STADT_OHNE_AUFLAGE, 1L,
                        Einsatz.von("name", "annastadt").mit("was",
                                "ein Regeltext und ein vergebenes Grundstueck"),
                        "&#d9564dannastadt hat noch keinen Teleporter\n"
                                + "&#a5b4bfEs fehlt: ein Regeltext und ein vergebenes Grundstueck."
                                + " Das stellt der Stadtbesitzer ein."),
                // --- /zuhause und eigene Warps [07.12.2026, E1] -------------------
                new Zeile(ReiseSatz.HEIM_GESETZT, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("name", "haus"),
                        "&#73bf96Heimatpunkt haus gesetzt."),
                new Zeile(ReiseSatz.HEIM_ERSETZT, 1L,
                        Einsatz.von("art", "Warp").mit("name", "laden"),
                        "&#73bf96Warp laden versetzt."),
                new Zeile(ReiseSatz.HEIM_KEIN_PLATZ, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("plaetze", 2L).mit("befehl", "/zuhause"),
                        "&#d9564dAlle 2 Plaetze fuer Heimatpunkt sind belegt.\n"
                                + "&#a5b4bfEinen weiteren Platz gibt es mit /zuhause kaufen - oder entferne einen."),
                new Zeile(ReiseSatz.HEIM_NAME_UNGUELTIG, 1L,
                        Einsatz.von("name", "a.b"),
                        "&#d9564da.b geht nicht als Name.\n"
                                + "&#a5b4bfErlaubt sind a-z, Ziffern, _ und -, hoechstens 16 Zeichen."),
                new Zeile(ReiseSatz.HEIM_NAME_RESERVIERT, 1L,
                        Einsatz.von("name", "liste"),
                        "&#d9564dliste ist vergeben - der Name gehoert einem Befehl oder einer Welt."),
                new Zeile(ReiseSatz.HEIM_INAKTIV, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("name", "hof").mit("befehl", "/zuhause"),
                        "&#d9564dHeimatpunkt hof ruht - es gibt gerade weniger Plaetze als Punkte.\n"
                                + "&#a5b4bfEntferne einen anderen oder kaufe mit /zuhause kaufen einen Platz."),
                new Zeile(ReiseSatz.HEIM_ENTFERNT, 1L,
                        Einsatz.von("art", "Warp").mit("name", "laden"),
                        "&#73bf96Warp laden entfernt."),
                new Zeile(ReiseSatz.HEIM_UNBEKANNT, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("name", "hof").mit("befehl", "/zuhause"),
                        "&#d9564dEinen Heimatpunkt hof gibt es nicht.\n"
                                + "&#a5b4bfDeine Liste zeigt /zuhause liste."),
                new Zeile(ReiseSatz.HEIM_LISTE, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("liste", "haus  hof (ruht)").mit("belegt", 2L).mit("plaetze", 1L).mit("befehl", "/zuhause"),
                        "&#c6a15bHeimatpunkt: 2 von 1 Plaetzen\n"
                                + "&#edf1f3haus  hof (ruht)\n"
                                + "&#a5b4bfWeitere Plaetze: /zuhause kaufen"),
                new Zeile(ReiseSatz.HEIM_LISTE_LEER, 1L,
                        Einsatz.von("art", "Warp").mit("plaetze", 0L).mit("befehl", "/warp"),
                        "&#a5b4bfNoch kein Warp gesetzt (0 Plaetze). Setzen mit /warp setzen und einem Namen."),
                new Zeile(ReiseSatz.HEIM_FREMDE_LISTE, 1L,
                        Einsatz.von("spieler", "Anna").mit("liste", "laden  turm"),
                        "&#c6a15bWarps von Anna\n"
                                + "&#edf1f3laden  turm\n"
                                + "&#a5b4bfHin mit /warp spieler Anna und dem Namen."),
                new Zeile(ReiseSatz.HEIM_FREMDE_LISTE_LEER, 1L,
                        Einsatz.von("spieler", "Anna"),
                        "&#a5b4bfAnna hat keine Warps."),
                new Zeile(ReiseSatz.HEIM_ANGEBOT, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("preis", "5.000 Mark").mit("befehl", "/zuhause"),
                        "&#a5b4bfEin weiterer Platz fuer Heimatpunkt kostet &#c6a15b5.000 Mark&#a5b4bf.\n"
                                + "&#e3c57eKaufen mit /zuhause kaufen bestaetigen"),
                new Zeile(ReiseSatz.HEIM_GEKAUFT, 1L,
                        Einsatz.von("art", "Warp").mit("preis", "25.000 Mark").mit("plaetze", 1L),
                        "&#73bf96Platz fuer Warp gekauft fuer &#c6a15b25.000 Mark&#73bf96 - du hast jetzt 1."),
                new Zeile(ReiseSatz.HEIM_OBERGRENZE, 1L,
                        Einsatz.von("art", "Warp"),
                        "&#d9564dMehr Plaetze fuer Warp gibt es fuer deinen Rang nicht."),
                new Zeile(ReiseSatz.HEIM_ZU_WENIG, 1L,
                        Einsatz.von("art", "Heimatpunkt").mit("preis", "10.000 Mark"),
                        "&#d9564dEin Platz fuer Heimatpunkt kostet &#c6a15b10.000 Mark&#d9564d - so viel hast du nicht."),
                new Zeile(ReiseSatz.HEIM_PREIS_GEAENDERT, 1L,
                        Einsatz.von("preis", "10.000 Mark").mit("befehl", "/zuhause"),
                        "&#d9564dDer Preis hat sich geaendert: jetzt &#c6a15b10.000 Mark&#d9564d.\n"
                                + "&#a5b4bfNochmal mit /zuhause kaufen ansehen."),
                new Zeile(ReiseSatz.HEIM_SPIELER_UNBEKANNT, 1L,
                        Einsatz.von("spieler", "Bert"),
                        "&#d9564dBert war noch nie auf diesem Server."),
                new Zeile(ReiseSatz.HEIM_WELT_FEHLT, 1L,
                        Einsatz.von("name", "haus"),
                        "&#d9564dDie Welt von haus ist nicht geladen."),
                new Zeile(ReiseSatz.HEIM_FREMDE_WOLKE, 1L,
                        Einsatz.von("name", "insel"),
                        "&#d9564dinsel liegt auf einer fremden Wolkeninsel - dorthin reist nur,"
                                + " wer dort bauen darf."),
                new Zeile(FreistadtSatz.LEER, 1L, Einsatz.keine(), "&#a5b4bf  Es gibt noch keine Freistadt - macht die erste: /freistadt gruenden deinname"),
                // Der Betrag kommt als WORT herein und nicht als Zahl [Teil C3]:
                // Seit die Einheit aus waehrung.betrag stammt, setzt die Naht
                // sprache.betrag ein. Das Bild ist dasselbe wie vorher - und genau
                // das ist die Zusage: Der Spieler liest unveraendert weiter.
                new Zeile(FreistadtSatz.FRAGE, 1L,
                        Einsatz.von("name", "neustadt")
                                .mit("preis", "400.000 Mark")
                                .mit("danach", "123.456 Mark"),
                        "&#e3c57eneustadt gruenden kostet 400.000 Mark. Danach"
                                + " haettest du 123.456 Mark.\n"
                                + "&#a5b4bfZum Gruenden: /freistadt gruenden neustadt"
                                + " bestaetigen"),
                new Zeile(FreistadtSatz.GEGRUENDET, 1L,
                        Einsatz.von("name", "neustadt").mit("feld", "3/-7"), "&#73bf96neustadt ist gegruendet - Feld 3/-7.\n"
                        + "&#a5b4bfHin kommst du mit /warp freistadt neustadt.\n"
                        + "&#a5b4bfBis die Stadt Regeln hat und ein Grundstueck"
                        + " vergeben ist, kommen keine Fremden - und es entstehen"
                        + " keine Laeden."),
                new Zeile(FreistadtSatz.NAME_ZU_LANG, 1L,
                        Einsatz.von("kleinstens", 3L).mit("groesstens", 32L), "&#d9564dEin Stadtname hat 3 bis 32 Zeichen."),
                new Zeile(FreistadtSatz.NAME_FALSCH, 1L, Einsatz.keine(), "&#d9564dEin Stadtname traegt nur kleine Buchstaben, Ziffern und"
                        + " Bindestriche und faengt mit einem Buchstaben an."),
                new Zeile(FreistadtSatz.NAME_RESERVIERT, 1L,
                        Einsatz.von("name", "kornmark"), "&#d9564dkornmark ist der Name einer Welt - so darf keine Stadt heissen."),
                new Zeile(FreistadtSatz.NAME_VERGEBEN, 1L,
                        Einsatz.von("name", "neustadt"), "&#d9564dDie Freistadt neustadt gibt es schon."),
                new Zeile(FreistadtSatz.GRENZE_ERREICHT, 1L,
                        Einsatz.von("hoechstzahl", 1L), "&#d9564dDu hast schon so viele Freistaedte, wie dein Rang erlaubt (1)."),
                new Zeile(FreistadtSatz.KEIN_FREIES_FELD, 1L, Einsatz.keine(), "&#d9564dIn dieser Welt ist kein Stadtfeld mehr frei."),
                // Die Werbezeile unter der Absage [Teil H]. Derselbe Wortlaut wie bei
                // der Parzelle - er steht EINMAL in der config.yml -, nur die Farbe
                // ist je Bereich eigen.
                new Zeile(FreistadtSatz.RANG_WERBUNG, 1L,
                        Einsatz.von("werbung", Wirtschaftswerte.VORGABE_RANG_WERBUNG),
                        "&#e3c57eMehr erlaubt ein hoeherer Rang."),
                // Der FEHLBETRAG traegt die Einheit jetzt mit [Teil C3]. Vorher
                // stand sie nur am Preis, weil sie im Satz stand - "dir fehlen" 
                // 276.544 liess offen, in was.
                new Zeile(FreistadtSatz.ZU_WENIG_MARK, 1L,
                        Einsatz.von("preis", "400.000 Mark")
                                .mit("fehlt", "276.544 Mark"),
                        "&#d9564dEine Freistadt kostet 400.000 Mark - dir fehlen"
                                + " 276.544 Mark."),
                new Zeile(FreistadtSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Gruenden hat nicht geklappt - es hat dich nichts gekostet."
                                + " Versuch es noch einmal."),
                new Zeile(FreistadtSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb deine Stadt gegruendet ist, liess sich gerade nicht"
                                + " feststellen - sieh in einer Minute mit /freistadt nach.\n&#a5b4bfSteht sie"
                                + " in der Liste, ist sie bezahlt. Fehlt sie, hat sie dich"
                                + " nichts gekostet - versuch es noch einmal."),
                new Zeile(FreistadtSatz.KEINE_WELT, 1L, Einsatz.keine(),
                        "&#d9564dDie Welt der Freistaedte fehlt - sag es dem Betreiber."),

                // --- Die Grundstuecke [Teil C2, 12.11.2026] ----------------------
                // Die Eckensaetze nennen BEIDES, Blockstelle und Zelle: Wer drei
                // Bloecke neben seiner Marke steht, trifft dieselbe Zelle und bekommt
                // deshalb kein breiteres Grundstueck. Ohne die Zellnummer koennte er
                // das nicht nachvollziehen.
                new Zeile(FreistadtSatz.ECKE, 1L,
                        Einsatz.von("nummer", "1").mit("x", "600").mit("z", "312")
                                .mit("zelle", "37/19"),
                        "&#73bf96Ecke 1 steht&#a5b4bf bei 600/312, Zelle 37/19."),
                new Zeile(FreistadtSatz.ECKE_NEU, 1L,
                        Einsatz.von("x", "600").mit("z", "312").mit("zelle", "37/19"),
                        "&#e3c57eNeue Absteckung&#a5b4bf - Ecke 1 steht bei 600/312, Zelle 37/19."
                                + " Die vorige ist weg."),
                // GEZAEHLT: Bei einer Zelle steht die Eins im Satz, nicht als Wert.
                // DAS ENDE EINER STADT [Plan 16, Teil E6]. Beide Rueckfragen zeigen
                // ALLE DREI Zahlen - ein Besitzer soll nachrechnen koennen, woher die
                // Summe kommt.
                new Zeile(FreistadtSatz.AUFGABE_FRAGE, 1L,
                        Einsatz.von("stadt", "annastadt")
                                .mit("erstattung", "200.000 Mark")
                                .mit("kasse", "1.250 Mark")
                                .mit("zusammen", "201.250 Mark")
                                .mit("danach", "/freistadt aufgeben bestaetigen"),
                        "&#c6a15bannastadt aufgeben?\n&#a5b4bfZurueck: 200.000 Mark vom"
                                + " Gruendungspreis und 1.250 Mark aus der Stadtkasse,"
                                + " zusammen &#edf1f3201.250 Mark&#a5b4bf.\n&#a5b4bfDann:"
                                + " /freistadt aufgeben bestaetigen"),
                new Zeile(FreistadtSatz.RAEUMUNG_FRAGE, 1L,
                        Einsatz.von("stadt", "annastadt")
                                .mit("erstattung", "200.000 Mark")
                                .mit("kasse", "1.250 Mark")
                                .mit("zusammen", "201.250 Mark")
                                .mit("danach",
                                        "/freistadt raeumen annastadt bestaetigen"),
                        "&#c6a15bannastadt raeumen?\n&#a5b4bfIhr Besitzer bekommt 200.000"
                                + " Mark vom Gruendungspreis und 1.250 Mark aus der"
                                + " Stadtkasse, zusammen &#edf1f3201.250 Mark&#a5b4bf.\n&#a5b4bfDann:"
                                + " /freistadt raeumen annastadt bestaetigen"),
                new Zeile(FreistadtSatz.AUFGABE_NAME_UNBEKANNT, 1L,
                        Einsatz.von("name", "geisterstadt"),
                        "&#d9564dEine Freistadt geisterstadt gibt es nicht.&#a5b4bf Die Namen"
                                + " zeigt /freistadt."),
                new Zeile(FreistadtSatz.AUFGABE_BEENDET, 1L,
                        Einsatz.von("stadt", "annastadt")
                                .mit("zusammen", "201.250 Mark"),
                        "&#73bf96annastadt ist aufgeloest.&#a5b4bf Ausgezahlt: 201.250 Mark. Das"
                                + " Feld ist wieder frei."),
                // DER SATZ, OHNE DEN DIESER BEFEHL EIN DIEBSTAHL WAERE: Ein
                // Stadtbuerger hat sein Grundstueck bezahlt.
                new Zeile(FreistadtSatz.AUFGABE_NOCH_BUERGER, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#d9564dIn annastadt gehoert noch jemand anderem ein"
                                + " Grundstueck.\n&#a5b4bfKauf es zurueck, dann laesst sich"
                                + " die Stadt aufloesen - sie verfaellt ohnehin nicht,"
                                + " solange dort jemand wohnt."),
                new Zeile(FreistadtSatz.AUFGABE_STEUERSCHULD, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#d9564dannastadt hat Grundsteuerschuld - bis sie bezahlt ist,"
                                + " laesst sich die Stadt nicht aufgeben.\n&#a5b4bfBegleichen:"
                                + " /steuer zahlen, aus der Stadtkasse."),
                new Zeile(FreistadtSatz.AUFGABE_GING_NICHT, 1L, Einsatz.keine(),
                        "&#d9564dDas ging gerade nicht - es ist nichts geschehen. Versuch es"
                                + " noch einmal."),
                new Zeile(FreistadtSatz.AUFGABE_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb die Stadt aufgeloest ist, liess sich gerade nicht"
                                + " feststellen - sieh in einer Minute mit /freistadt nach.\n&#a5b4bfSteht sie"
                                + " noch in der Liste, ist nichts geschehen - versuch es noch"
                                + " einmal. Fehlt sie, ist alles ausgezahlt."),

                // DER VERFALL [Plan 16, Teil E5]. Die zwei Warnungen sind GEZAEHLT,
                // also braucht jede zwei Zeilen: die Einzahl fuer den letzten Tag und
                // die Mehrzahl. Dass es zwei verschiedene Saetze sind, ist der ganze
                // Sinn von zwei Stufen - wer zwei Wochen vorher denselben Ton liest
                // wie zwei Monate davor, liest ihn nicht mehr.
                new Zeile(FreistadtSatz.VERFALL_WARNUNG_FRUEH, 2L,
                        Einsatz.von("stadt", "annastadt").mit("tage", 2L),
                        "&#a5b4bfDeine Freistadt annastadt verfaellt in 2 Tagen, wenn niemand sie betritt - gekaufter Stadtschmuck endet dann mit ihr."),
                new Zeile(FreistadtSatz.VERFALL_WARNUNG_FRUEH, 1L,
                        Einsatz.von("stadt", "annastadt").mit("tage", 1L),
                        "&#a5b4bfDeine Freistadt annastadt verfaellt morgen, wenn niemand sie betritt - gekaufter Stadtschmuck endet dann mit ihr."),
                // DIE NULL GEHOERT DAZU, auch wo sie im Spiel nicht vorkommt: Bei 0
                // Resttagen ist die Stadt FAELLIG, und der taegliche Lauf macht daraus
                // VERFALLEN. Ohne diese Zeile bliebe die Mehrzahlform fuer 0
                // ungeprueft - dieselbe Begruendung wie bei ECKEN_FERTIG weiter unten.
                new Zeile(FreistadtSatz.VERFALL_WARNUNG_FRUEH, 0L,
                        Einsatz.von("stadt", "annastadt").mit("tage", 0L),
                        "&#a5b4bfDeine Freistadt annastadt verfaellt in 0 Tagen, wenn niemand sie betritt - gekaufter Stadtschmuck endet dann mit ihr."),
                new Zeile(FreistadtSatz.VERFALL_WARNUNG_SPAET, 2L,
                        Einsatz.von("stadt", "annastadt").mit("tage", 2L),
                        "&#d9564dDeine Freistadt annastadt verfaellt in 2 Tagen!\n&#a5b4bfGeh hin, oder vergib ein Grundstueck - ein Stadtbuerger haelt sie dauerhaft. Verfaellt sie, ist gekaufter Stadtschmuck weg."),
                new Zeile(FreistadtSatz.VERFALL_WARNUNG_SPAET, 1L,
                        Einsatz.von("stadt", "annastadt").mit("tage", 1L),
                        "&#d9564dDeine Freistadt annastadt verfaellt MORGEN!\n&#a5b4bfGeh hin, oder vergib ein Grundstueck - ein Stadtbuerger haelt sie dauerhaft. Verfaellt sie, ist gekaufter Stadtschmuck weg."),
                // DIESE ZEILE IST IM SPIEL NICHT MEHR ZU SEHEN [23.11.2026], und sie
                // steht nur hier, weil die Tafel jede Zaehlform verlangt: Bis dahin gab
                // Freistadttext den Stand FAELLIG an diesen Satz weiter, und resttage ist
                // dort immer 0 - der Besitzer las genau das. Die FORM war nie falsch;
                // falsch war, FAELLIG hineinzugeben. FAELLIG hat jetzt den Satz darunter.
                new Zeile(FreistadtSatz.VERFALL_WARNUNG_SPAET, 0L,
                        Einsatz.von("stadt", "annastadt").mit("tage", 0L),
                        "&#d9564dDeine Freistadt annastadt verfaellt in 0 Tagen!\n&#a5b4bfGeh hin, oder vergib ein Grundstueck - ein Stadtbuerger haelt sie dauerhaft. Verfaellt sie, ist gekaufter Stadtschmuck weg."),
                // DER DRITTE ZUSTAND: Die Frist ist um, der taegliche Lauf hat die Stadt
                // aber noch nicht abgeraeumt. Ungezaehlt - es gibt hier keine Zahl.
                new Zeile(FreistadtSatz.VERFALL_FAELLIG, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#d9564dDeine Freistadt annastadt verfaellt JETZT!\n&#a5b4bfGeh sofort hin, oder vergib ein Grundstueck - ein Stadtbuerger haelt sie dauerhaft. Verfaellt sie, ist gekaufter Stadtschmuck weg."),
                // SAGT AUSDRUECKLICH, WAS BLEIBT UND WAS NICHT: Feld, Name und Guthaben
                // ja, gekaufter Stadtschmuck nein [K7, Entscheidung 3] - die Warnungen
                // darueber sagen es vorher. Die Bilder aus dem roten Lauf.
                new Zeile(FreistadtSatz.VERFALL_VERFALLEN, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#d9564dDeine Freistadt annastadt ist verfallen.\n&#a5b4bfFeld, Name und Guthaben hat sie noch - betritt sie, dann wacht sie wieder auf. Gekaufter Stadtschmuck ist mit dem Verfall weg und kommt nicht zurueck."),
                new Zeile(FreistadtSatz.VERFALL_AUFGEWACHT, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#73bf96annastadt ist wieder aktiv.&#a5b4bf Hier baut wieder, wer darf."),
                new Zeile(FreistadtSatz.VERFALL_WECKEN_GESTOERT, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#d9564dannastadt kann gerade nicht aufwachen.&#a5b4bf Es wird jede Minute"
                                + " neu versucht, solange du hier stehst - bleibt sie verfallen,"
                                + " melde es dem Team."),
                new Zeile(FreistadtSatz.ECKEN_FERTIG, 1L, Einsatz.von("zellen", "1"),
                        "&#a5b4bf  Das waere 1 Zelle. Anlegen mit /freistadt grundstueck"
                                + " anlegen"),
                new Zeile(FreistadtSatz.ECKEN_FERTIG, 2L, Einsatz.von("zellen", "2"),
                        "&#a5b4bf  Das waeren 2 Zellen. Anlegen mit /freistadt grundstueck"
                                + " anlegen"),
                // Die NULL gehoert dazu, auch wo sie im Spiel nicht vorkommt:
                // Ein Zuschnitt hat immer mindestens eine Zelle. Die Tafel verlangt sie
                // trotzdem - sonst bliebe die Mehrzahlform fuer 0 ungeprueft, und ein
                // Betreiber, der sie in der Datei aendert, merkte es nirgends.
                new Zeile(FreistadtSatz.ECKEN_FERTIG, 0L, Einsatz.von("zellen", "0"),
                        "&#a5b4bf  Das waeren 0 Zellen. Anlegen mit /freistadt grundstueck"
                                + " anlegen"),
                new Zeile(FreistadtSatz.KEINE_ECKEN, 1L, Einsatz.keine(),
                        "&#d9564dDu hast nichts abgesteckt.\n&#a5b4bfStell dich in eine Ecke und"
                                + " tippe /freistadt grundstueck ecke, dann in die"
                                + " andere."),
                new Zeile(FreistadtSatz.EINE_ECKE, 1L, Einsatz.keine(),
                        "&#d9564dEs fehlt die zweite Ecke.\n&#a5b4bfGeh zur anderen Ecke und tippe"
                                + " /freistadt grundstueck ecke."),
                new Zeile(FreistadtSatz.ZUGESCHNITTEN, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 37/19").mit("zellen", "1")
                                .mit("bloecke", "256"),
                        "&#73bf96Grundstueck zugeschnitten&#a5b4bf - Zellen 37/19 bis 37/19, 1 Zelle,"
                                + " 256 Bloecke."),
                new Zeile(FreistadtSatz.ZUGESCHNITTEN, 2L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19").mit("zellen", "2")
                                .mit("bloecke", "512"),
                        "&#73bf96Grundstueck zugeschnitten&#a5b4bf - Zellen 37/19 bis 38/19, 2"
                                + " Zellen, 512 Bloecke."),
                new Zeile(FreistadtSatz.ZUGESCHNITTEN, 0L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19").mit("zellen", "0")
                                .mit("bloecke", "0"),
                        "&#73bf96Grundstueck zugeschnitten&#a5b4bf - Zellen 37/19 bis 38/19, 0"
                                + " Zellen, 0 Bloecke."),
                new Zeile(FreistadtSatz.AUFGELOEST, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 39/20"),
                        "&#73bf96Grundstueck aufgeloest&#a5b4bf - die Zellen 37/19 bis 39/20"
                                + " gehoeren wieder der Stadt."),
                new Zeile(FreistadtSatz.GRUNDSTUECK_KOPF, 1L,
                        Einsatz.von("stadt", "neustadt"),
                        "&#c6a15bGrundstuecke in neustadt"),
                new Zeile(FreistadtSatz.GRUNDSTUECK_ZEILE, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 37/19")
                                .mit("besitzer", "Bert").mit("zellen", "1"),
                        "&#a5b4bf  37/19 bis 37/19 \u00b7 &#edf1f3Bert&#a5b4bf \u00b7 1 Zelle"),
                new Zeile(FreistadtSatz.GRUNDSTUECK_ZEILE, 2L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("besitzer", "Bert").mit("zellen", "2"),
                        "&#a5b4bf  37/19 bis 38/19 \u00b7 &#edf1f3Bert&#a5b4bf \u00b7 2 Zellen"),
                new Zeile(FreistadtSatz.GRUNDSTUECK_ZEILE, 0L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("besitzer", "Bert").mit("zellen", "0"),
                        "&#a5b4bf  37/19 bis 38/19 \u00b7 &#edf1f3Bert&#a5b4bf \u00b7 0 Zellen"),
                new Zeile(FreistadtSatz.GRUNDSTUECK_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bf  noch keines - stell dich in eine Ecke und tippe /freistadt"
                                + " grundstueck ecke"),
                new Zeile(FreistadtSatz.NICHT_EIN_FELD, 1L, Einsatz.keine(),
                        "&#d9564dBeide Ecken muessen im SELBEN Stadtfeld stehen.\n&#a5b4bfZwischen"
                                + " den Feldern liegt Leere, und auf dem Ankunftsfeld"
                                + " wird nicht zugeschnitten."),
                new Zeile(FreistadtSatz.KEINE_STADT, 1L, Einsatz.keine(),
                        "&#d9564dAuf diesem Feld steht keine Stadt.\n&#a5b4bfErst gruenden - der"
                                + " Befehl dazu heisst /freistadt gruenden, dahinter der"
                                + " Name."),
                new Zeile(FreistadtSatz.NICHT_DEINE_STADT, 1L, Einsatz.keine(),
                        "&#d9564dDas ist nicht deine Stadt.\n&#a5b4bfZuschneiden darf nur, wem die"
                                + " Stadt gehoert - auch ein Mitbauer nicht."),
                new Zeile(FreistadtSatz.UEBERSCHNEIDUNG, 1L, Einsatz.keine(),
                        "&#d9564dHier liegt schon ein Grundstueck.\n&#a5b4bfWelche es gibt, zeigt"
                                + " /freistadt grundstueck."),
                // Die Absage nennt BEIDE Zahlen - ohne die eigene weiss der Spieler
                // nicht, wie weit er darueber ist.
                new Zeile(FreistadtSatz.ZU_GROSS, 1L,
                        Einsatz.von("zellen", "1").mit("hoechstens", "4"),
                        "&#d9564dEin Grundstueck darf hoechstens 4 Zellen haben - dein"
                                + " Zuschnitt hat 1."),
                new Zeile(FreistadtSatz.ZU_GROSS, 2L,
                        Einsatz.von("zellen", "2").mit("hoechstens", "1"),
                        "&#d9564dEin Grundstueck darf hoechstens 1 Zellen haben - dein"
                                + " Zuschnitt hat 2."),
                new Zeile(FreistadtSatz.ZU_GROSS, 0L,
                        Einsatz.von("zellen", "0").mit("hoechstens", "4"),
                        "&#d9564dEin Grundstueck darf hoechstens 4 Zellen haben - dein"
                                + " Zuschnitt hat 0."),
                new Zeile(FreistadtSatz.KEIN_GRUNDSTUECK, 1L, Einsatz.keine(),
                        "&#d9564dHier liegt kein Grundstueck.\n&#a5b4bfStell dich darauf und tippe"
                                + " den Befehl noch einmal."),
                new Zeile(FreistadtSatz.NICHT_DEIN_GRUNDSTUECK, 1L, Einsatz.keine(),
                        "&#d9564dDieses Grundstueck gehoert jemand anderem.\n&#a5b4bfAufloesen darf"
                                + " nur sein Besitzer - auch der Stadtbesitzer nicht."),
                new Zeile(FreistadtSatz.GRUNDSTUECK_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb der Kauf geklappt hat, liess sich gerade nicht feststellen"
                                + " - sieh in einer Minute mit /mark verlauf nach.\n&#a5b4bfSteht"
                                + " er dort mit der Uhrzeit von eben, gehoert dir das Grundstueck."
                                + " Fehlt er, hat es dich nichts gekostet - versuch es noch"
                                + " einmal."),
                new Zeile(FreistadtSatz.GRUNDSTUECK_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas hat gerade nicht geklappt - versuch es noch einmal."),

                // --- Angebot und Verkauf [Teil C3, 12.11.2026] -------------
                //
                // DREI PAARE, und jedes zweite gilt dem GESCHENK. Beide Formen
                // stehen hier, weil der Unterschied nur in der Sprachdatei liegt:
                // Wer eines Tages beide Saetze gleich schreibt, merkt es an keiner
                // anderen Probe.
                new Zeile(FreistadtSatz.ANGEBOTEN, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("preis", "1.500 Mark"),
                        "&#73bf96Zum Verkauf gestellt&#a5b4bf - Zellen 37/19 bis 38/19 fuer"
                                + " 1.500 Mark.\n&#a5b4bfWer darauf steht, kauft mit"
                                + " /freistadt grundstueck kaufen."),
                new Zeile(FreistadtSatz.ANGEBOTEN_GEBUEHR, 1L,
                        Einsatz.von("prozent", "5"),
                        "&#a5b4bfBeim Verkauf gehen 5 Prozent Verkaufsgebuehr in die Stadtkasse."),
                new Zeile(FreistadtSatz.ANGEBOTEN_GRATIS, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19"),
                        "&#73bf96Zu verschenken&#a5b4bf - Zellen 37/19 bis 38/19, kostenlos."
                                + "\n&#a5b4bfWer darauf steht, nimmt es mit /freistadt"
                                + " grundstueck kaufen."),
                new Zeile(FreistadtSatz.ZURUECKGEZOGEN, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19"),
                        "&#e3c57eAngebot zurueckgezogen&#a5b4bf - die Zellen 37/19 bis 38/19"
                                + " stehen nicht mehr zum Verkauf."),
                new Zeile(FreistadtSatz.GEKAUFT, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("preis", "1.500 Mark")
                                .mit("verkaeufer", "Bert"),
                        "&#73bf96Gekauft!&#a5b4bf Die Zellen 37/19 bis 38/19 gehoeren jetzt"
                                + " dir - fuer 1.500 Mark von &#edf1f3Bert&#a5b4bf."),
                new Zeile(FreistadtSatz.GEKAUFT_GRATIS, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("verkaeufer", "Bert"),
                        "&#73bf96Bekommen!&#a5b4bf Die Zellen 37/19 bis 38/19 gehoeren jetzt"
                                + " dir - geschenkt von &#edf1f3Bert&#a5b4bf."),
                // 41b-13 [Prueferbefund B41]: der Kaeufer erfaehrt die gefolgten Shops.
                new Zeile(FreistadtSatz.SHOPS_GEFOLGT, 1L, Einsatz.von("anzahl", "1"),
                        "&#e3c57eAuf dem Grundstueck stand ein Kistenshop - Kiste und Ware"
                                + " gehoeren jetzt dir.\n&#a5b4bfAngekauft wird dort nicht"
                                + " mehr. Willst du ankaufen, bau das Schild ab und stell es"
                                + " neu auf."),
                new Zeile(FreistadtSatz.SHOPS_GEFOLGT, 2L, Einsatz.von("anzahl", "2"),
                        "&#e3c57eAuf dem Grundstueck standen 2 Kistenshops - Kisten und Ware"
                                + " gehoeren jetzt dir.\n&#a5b4bfAngekauft wird dort nicht"
                                + " mehr. Willst du ankaufen, bau die Schilder ab und stell sie"
                                + " neu auf."),
                new Zeile(FreistadtSatz.SHOPS_GEFOLGT, 0L, Einsatz.von("anzahl", "0"),
                        "&#e3c57eAuf dem Grundstueck standen 0 Kistenshops - Kisten und Ware"
                                + " gehoeren jetzt dir.\n&#a5b4bfAngekauft wird dort nicht"
                                + " mehr. Willst du ankaufen, bau die Schilder ab und stell sie"
                                + " neu auf."),
                new Zeile(FreistadtSatz.VERKAUFT, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("preis", "1.500 Mark")
                                .mit("kaeufer", "Bert"),
                        "&#73bf96Verkauft!&#a5b4bf &#edf1f3Bert&#a5b4bf hat die Zellen 37/19 bis 38/19"
                                + " fuer 1.500 Mark gekauft."),
                new Zeile(FreistadtSatz.VERKAUFT_GRATIS, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("kaeufer", "Bert"),
                        "&#73bf96Uebergeben!&#a5b4bf &#edf1f3Bert&#a5b4bf hat die Zellen 37/19 bis 38/19"
                                + " von dir bekommen."),
                // Die Gebuehrzeile steht EINGERUECKT unter dem Erloes - sie
                // gehoert zur Zeile darueber und ist keine eigene Meldung.
                new Zeile(FreistadtSatz.VERKAUFT_GEBUEHR, 1L,
                        Einsatz.von("gebuehr", "75 Mark").mit("prozent", "5"),
                        "&#a5b4bf  Abzueglich 75 Mark Marktgebuehr (5 Prozent)."),
                new Zeile(FreistadtSatz.KEIN_ANGEBOT, 1L, Einsatz.keine(),
                        "&#d9564dDieses Grundstueck steht nicht zum Verkauf.\n&#a5b4bfWelche"
                                + " zu haben sind, zeigt /freistadt angebote."),
                new Zeile(FreistadtSatz.EIGENES_GRUNDSTUECK, 1L, Einsatz.keine(),
                        "&#d9564dDas ist dein eigenes Grundstueck.\n&#a5b4bfZurueckziehen"
                                + " kannst du das Angebot mit /freistadt"
                                + " grundstueck zurueckziehen."),
                new Zeile(FreistadtSatz.GRUNDSTUECK_ZU_WENIG, 1L,
                        Einsatz.von("preis", "1.500 Mark")
                                .mit("fehlt", "400 Mark"),
                        "&#d9564dDas Grundstueck kostet 1.500 Mark - dir fehlen 400 Mark."),
                new Zeile(FreistadtSatz.PREIS_UNGUELTIG, 1L, Einsatz.keine(),
                        "&#d9564dEin Preis unter null ist keiner.\n&#a5b4bfEine 0 ist"
                                + " erlaubt und heisst: zu verschenken."),
                new Zeile(FreistadtSatz.ANGEBOT_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bGrundstuecke zu haben"),
                new Zeile(FreistadtSatz.ANGEBOT_ZEILE, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("preis", "1.500 Mark")
                                .mit("besitzer", "Bert"),
                        "&#a5b4bf  37/19 bis 38/19 \u00b7 &#73bf961.500 Mark&#a5b4bf \u00b7 &#edf1f3Bert"),
                new Zeile(FreistadtSatz.ANGEBOT_ZEILE_GRATIS, 1L,
                        Einsatz.von("zuschnitt", "37/19 bis 38/19")
                                .mit("besitzer", "Bert"),
                        "&#a5b4bf  37/19 bis 38/19 \u00b7 &#73bf96kostenlos&#a5b4bf \u00b7 &#edf1f3Bert"),
                new Zeile(FreistadtSatz.ANGEBOT_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bf  keines - frag in den Staedten nach, wer etwas abgibt"),
                // --- Teil D3: die Buergerrechte ---------------------------------
                //
                // Die drei RECHTEWORTE stehen hier NICHT: Sie sind Art.WORT und tragen
                // kein Bild - sie gehen als Wert in die Saetze darunter. Dass jedes von
                // ihnen durch die echte Zeile der Vorlage geht, haelt
                // FreistadtBefehlTest.
                new Zeile(FreistadtSatz.RECHTE_KOPF, 1L,
                        Einsatz.von("stadt", "Annastadt"),
                        "&#c6a15bWas die Stadtbuerger von Annastadt duerfen"),
                new Zeile(FreistadtSatz.RECHT_ERLAUBT, 1L,
                        Einsatz.von("recht", "Tueren und Knoepfe benutzen"),
                        "&#a5b4bf  Tueren und Knoepfe benutzen \u00b7 &#73bf96erlaubt"),
                new Zeile(FreistadtSatz.RECHT_GESPERRT, 1L,
                        Einsatz.von("recht", "bauen"),
                        "&#a5b4bf  bauen \u00b7 &#d9564dgesperrt"),
                new Zeile(FreistadtSatz.RECHTE_HINWEIS, 1L, Einsatz.keine(),
                        "&#a5b4bfAendern: /freistadt rechte an [recht] oder /freistadt rechte"
                                + " aus [recht]"),
                new Zeile(FreistadtSatz.RECHT_GEAENDERT, 1L,
                        Einsatz.von("recht", "Truhen und Oefen oeffnen"),
                        "&#73bf96Stadtbuerger duerfen jetzt Truhen und Oefen oeffnen."),
                new Zeile(FreistadtSatz.RECHT_GENOMMEN, 1L,
                        Einsatz.von("recht", "bauen"),
                        "&#e3c57eStadtbuerger duerfen nicht mehr bauen."),
                new Zeile(FreistadtSatz.RECHT_SCHON_SO, 1L,
                        Einsatz.von("recht", "bauen"),
                        "&#a5b4bfDas war schon eingestellt: bauen."),
                new Zeile(FreistadtSatz.RECHTE_NICHT_DEINE, 1L,
                        Einsatz.von("stadt", "Annastadt").mit("besitzer", "Anna"),
                        "&#d9564dAnnastadt gehoert Anna.\n&#a5b4bfDie Buergerrechte stellt ein, wem"
                                + " die Stadt gehoert."),
                // --- Teil D5: die Stadtbuergerliste ------------------------------
                new Zeile(FreistadtSatz.STADTBUERGER_KOPF, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#c6a15bDie Stadtbuerger von annastadt"),
                new Zeile(FreistadtSatz.STADTBUERGER_BESITZER, 1L,
                        Einsatz.von("besitzer", "Anna"),
                        "&#a5b4bf  Stadtbesitzer: &#edf1f3Anna"),
                // DREI Zeilen fuer den gezaehlten Satz - 1, 2 UND 0: Mit nur einer
                // bliebe die zweite Form der Vorlage ungeprueft, und die 0 ist der
                // Fall, der in keiner anderen Probe vorkommt.
                new Zeile(FreistadtSatz.STADTBUERGER_ZEILE, 1L,
                        Einsatz.von("name", "Bert").mit("anzahl", "1"),
                        "&#a5b4bf  &#edf1f3Bert&#a5b4bf \u00b7 1 Grundstueck"),
                new Zeile(FreistadtSatz.STADTBUERGER_ZEILE, 2L,
                        Einsatz.von("name", "Bert").mit("anzahl", "2"),
                        "&#a5b4bf  &#edf1f3Bert&#a5b4bf \u00b7 2 Grundstuecke"),
                new Zeile(FreistadtSatz.STADTBUERGER_ZEILE, 0L,
                        Einsatz.von("name", "Bert").mit("anzahl", "0"),
                        "&#a5b4bf  &#edf1f3Bert&#a5b4bf \u00b7 0 Grundstuecke"),
                new Zeile(FreistadtSatz.STADTBUERGER_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bf  noch keine - verkauf oder verschenk ein Grundstueck"
                                + " mit /freistadt grundstueck anbieten"),
                // --- Teil E1: die Stadtkasse -------------------------------------
                // Die Bilder sind ZEICHENGLEICH aus dem roten Lauf abgeschrieben -
                // erfundene Bilder pruefen die Vorlage nicht, sondern nur die eigene
                // Erinnerung daran.
                new Zeile(FreistadtSatz.KASSE_KOPF, 1L,
                        Einsatz.von("stadt", "annastadt")
                                .mit("stand", "2.500 Mark"),
                        "&#c6a15bDie Kasse von annastadt&#a5b4bf - &#edf1f32.500 Mark"),
                new Zeile(FreistadtSatz.KASSE_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bf  noch nichts eingenommen - die Marktgebuehr steht ab Werk"
                                + " auf 0 Prozent"),
                new Zeile(FreistadtSatz.KASSE_ABGEHOBEN, 1L,
                        Einsatz.von("betrag", "1.000 Mark")
                                .mit("rest", "1.500 Mark"),
                        "&#73bf961.000 Mark aus der Stadtkasse genommen.&#a5b4bf Es bleiben"
                                + " &#edf1f31.500 Mark&#a5b4bf."),
                new Zeile(FreistadtSatz.KASSE_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das Abheben geklappt hat, liess sich gerade nicht"
                                + " feststellen - sieh in einer Minute mit /freistadt kasse"
                                + " nach.\n&#a5b4bfSteht es dort mit der Uhrzeit von eben, hast"
                                + " du das Geld. Fehlt es, liegt alles noch in der Kasse - versuch es noch einmal."),
                new Zeile(FreistadtSatz.KASSE_ZU_WENIG, 1L,
                        Einsatz.von("stand", "500 Mark"),
                        "&#d9564dSo viel liegt nicht in der Kasse - darin sind &#edf1f3500 Mark"),
                new Zeile(FreistadtSatz.KASSE_NICHT_DEINE, 1L,
                        Einsatz.von("stadt", "Annastadt").mit("besitzer", "Anna"),
                        "&#d9564dDie Kasse von Annastadt gehoert &#edf1f3Anna"),
                // DAS STADTRECHT [Chat 27.11.2026]. Vier Zeilen, und drei Lagen
                // fehlen mit Absicht: keine Stadt, fremde Stadt und Stoerung teilen
                // ihren Satz mit der Kasse - ein zweiter Satz fuer dieselbe Lage
                // waere ein zweites Wort dafuer.
                new Zeile(FreistadtSatz.STADTRECHT_GEKAUFT, 1L,
                        Einsatz.von("preis", "25.000 Mark")
                                .mit("rest", "5.000 Mark"),
                        "&#73bf96Stadtrecht gekauft fuer 25.000 Mark.\n&#a5b4bfAb jetzt darf in"
                                + " dieser Stadt gehandelt werden. In der Kasse bleiben"
                                + " &#edf1f35.000 Mark&#a5b4bf."),
                new Zeile(FreistadtSatz.STADTRECHT_SCHON, 1L, Einsatz.keine(),
                        "&#a5b4bfDiese Stadt hat das Stadtrecht schon - hier darf"
                                + " gehandelt werden."),
                new Zeile(FreistadtSatz.STADTRECHT_NICHT_NOETIG, 1L, Einsatz.keine(),
                        "&#a5b4bfAuf diesem Server kostet das Stadtrecht nichts - in"
                                + " jeder Stadt darf gehandelt werden."),
                new Zeile(FreistadtSatz.STADTRECHT_ZU_WENIG, 1L,
                        Einsatz.von("preis", "25.000 Mark")
                                .mit("stand", "500 Mark"),
                        "&#d9564dDas Stadtrecht kostet 25.000 Mark - in der Stadtkasse"
                                + " sind &#edf1f3500 Mark&#d9564d.\n&#a5b4bfEinzahlen geht mit"
                                + " /freistadt kasse."),
                // DIE AUSBAUSTUFEN [07.12.2026, C1]. Keine Stadt, fremde Stadt und
                // Stoerung teilen ihren Satz mit dem Stadtrecht.
                new Zeile(FreistadtSatz.AUSSERHALB_AUSBAU, 1L, Einsatz.keine(),
                        "&#d9564dDas liegt im Aussenring - diese Flaeche hat die Stadt noch"
                                + " nicht ausgebaut.\n&#a5b4bfStufe und naechste Flaeche:"
                                + " /freistadt ausbau"),
                new Zeile(FreistadtSatz.AUSBAU_STAND, 1L,
                        Einsatz.von("stufe", "1").mit("hoechste", "5").mit("kante", "10"),
                        "&#c6a15bAusbaustufe 1 von 5\n&#a5b4bfNutzbar: die mittleren"
                                + " &#edf1f310 x 10&#a5b4bf Zellen des Feldes."),
                new Zeile(FreistadtSatz.AUSBAU_NAECHSTE, 1L,
                        Einsatz.von("stufe", "2").mit("preis", "100.000 Mark")
                                .mit("kante", "12").mit("gebuehr", "8")
                                .mit("stand", "5.000 Mark"),
                        "&#a5b4bfStufe 2: 12 x 12 Zellen, Verkaufsgebuehr bis 8 %, fuer"
                                + " &#edf1f3100.000 Mark&#a5b4bf aus der Stadtkasse (darin:"
                                + " 5.000 Mark).\n&#a5b4bfKaufen: /freistadt ausbau"
                                + " bestaetigen 2"),
                new Zeile(FreistadtSatz.AUSBAU_HOECHST, 1L, Einsatz.keine(),
                        "&#a5b4bfDeine Stadt hat die hoechste Ausbaustufe."),
                new Zeile(FreistadtSatz.AUSBAU_GEKAUFT, 1L,
                        Einsatz.von("stufe", "2").mit("kante", "12")
                                .mit("preis", "100.000 Mark").mit("rest", "5.000 Mark"),
                        "&#73bf96Ausgebaut auf Stufe 2 fuer 100.000 Mark.\n&#a5b4bfNutzbar"
                                + " sind jetzt 12 x 12 Zellen. In der Kasse bleiben"
                                + " &#edf1f35.000 Mark&#a5b4bf."),
                new Zeile(FreistadtSatz.AUSBAU_ANSAGE, 1L,
                        Einsatz.von("stadt", "annastadt").mit("stufe", "2")
                                .mit("kante", "12"),
                        "&#73bf96annastadt ist ausgebaut: Stufe 2, 12 x 12 Zellen."),
                new Zeile(FreistadtSatz.AUSBAU_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfAuf diesem Server gibt es keine Ausbaustufen - das ganze"
                                + " Feld ist nutzbar."),
                new Zeile(FreistadtSatz.AUSBAU_VERALTET, 1L, Einsatz.von("stufe", "2"),
                        "&#d9564dDeine Stadt steht schon auf Stufe 2 - nichts gebucht.\n"
                                + "&#a5b4bfSieh mit /freistadt ausbau nach, was als"
                                + " naechstes kommt."),
                new Zeile(FreistadtSatz.AUSBAU_ZU_WENIG, 1L,
                        Einsatz.von("preis", "100.000 Mark").mit("stand", "500 Mark"),
                        "&#d9564dDer Ausbau kostet 100.000 Mark - in der Stadtkasse sind"
                                + " &#edf1f3500 Mark&#d9564d.\n&#a5b4bfEinzahlen geht mit"
                                + " /freistadt kasse."),
                new Zeile(FreistadtSatz.AUSBAU_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu oder deine Stadt habt Grundsteuerschuld - bis sie bezahlt ist,"
                                + " baut die Stadt nicht aus.\n&#a5b4bfBegleichen: /steuer zahlen,"
                                + " aus der Stadtkasse."),
                new Zeile(FreistadtSatz.AUSBAU_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb der Ausbau ankam, ist ungewiss.\n&#a5b4bfSieh mit"
                                + " /freistadt ausbau nach - Geld und Stufe gehen zusammen."),
                // --- Die Verkaufsgebuehr je Stadt [Nutzer 07.12.2026] ------------
                new Zeile(FreistadtSatz.GEBUEHR_STAND, 1L,
                        Einsatz.von("stadt", "annastadt").mit("prozent", "4")
                                .mit("untergrenze", "0").mit("hoechst", "8"),
                        "&#c6a15bVerkaufsgebuehr in annastadt: 4 Prozent\n&#a5b4bfSetzbar von 0 bis 8"
                                + " Prozent: /freistadt gebuehr und die Zahl. Mehr erlaubt eine"
                                + " hoehere Ausbaustufe."),
                new Zeile(FreistadtSatz.GEBUEHR_STAND_HOECHST, 1L,
                        Einsatz.von("stadt", "annastadt").mit("prozent", "4")
                                .mit("untergrenze", "0").mit("hoechst", "15"),
                        "&#c6a15bVerkaufsgebuehr in annastadt: 4 Prozent\n&#a5b4bfSetzbar von 0 bis 15"
                                + " Prozent: /freistadt gebuehr und die Zahl."),
                new Zeile(FreistadtSatz.GEBUEHR_GESETZT, 1L, Einsatz.von("prozent", "4"),
                        "&#73bf96Die Verkaufsgebuehr deiner Stadt ist jetzt 4 Prozent."),
                new Zeile(FreistadtSatz.GEBUEHR_BEREICH, 1L,
                        Einsatz.von("untergrenze", "0").mit("hoechst", "8"),
                        "&#d9564dSetzbar sind 0 bis 8 Prozent - nichts geaendert."),
                new Zeile(FreistadtSatz.GEBUEHR_AUS, 1L, Einsatz.von("prozent", "0"),
                        "&#a5b4bfAuf diesem Server gilt in jeder Stadt dieselbe Verkaufsgebuehr:"
                                + " 0 Prozent."),
                // --- Teil E2: der Regeltext --------------------------------------
                // Bilder ZEICHENGLEICH aus dem roten Lauf
                // abgeschrieben.
                new Zeile(FreistadtSatz.REGELN_KOPF, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#c6a15bDie Regeln von annastadt"),
                // DER SPIELERTEXT MIT EINEM TAG DARIN, und das ist die wichtigste
                // Zeile dieser Gruppe: Sie haelt zeichengleich fest, dass <red> aus
                // einer Spielereingabe TEXT bleibt. Wuerde der Wert in den Wortlaut
                // gespleisst statt eingesetzt, waere er wirklich rot - und ein
                // Stadtbesitzer koennte sich eine Servermeldung bauen.
                new Zeile(FreistadtSatz.REGELN_ZEILE, 1L,
                        Einsatz.von("text", "<red>Kein PvP"),
                        "&#a5b4bf  <red>Kein PvP"),
                new Zeile(FreistadtSatz.REGELN_LEER, 1L,
                        Einsatz.von("stadt", "annastadt"),
                        "&#a5b4bf  annastadt hat noch keine Regeln - der Besitzer setzt sie"
                                + " mit /freistadt regeln <text>"),
                new Zeile(FreistadtSatz.REGELN_GESETZT, 1L, Einsatz.keine(),
                        "&#73bf96Die Regeln stehen.&#a5b4bf Wer in deiner Stadt steht, liest"
                                + " sie mit /freistadt regeln."),
                new Zeile(FreistadtSatz.REGELN_GELOESCHT, 1L, Einsatz.keine(),
                        "&#73bf96Die Regeln sind weg.&#a5b4bf Ohne Regeln hat diese Stadt weder"
                                + " Teleporter noch Ladenrecht."),
                new Zeile(FreistadtSatz.REGELN_SCHON_SO, 1L, Einsatz.keine(),
                        "&#a5b4bfGenau das stand schon da."),
                new Zeile(FreistadtSatz.REGELN_WAR_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfDiese Stadt hatte gar keine Regeln."),
                new Zeile(FreistadtSatz.REGELN_ZU_LANG, 1L,
                        Einsatz.von("groesstens", "256").mit("hat", "300"),
                        "&#d9564dDie Regeln duerfen hoechstens 256 Zeichen haben - dein Text"
                                + " hat &#edf1f3300"),
                new Zeile(FreistadtSatz.REGELN_UNBRAUCHBAR, 1L, Einsatz.keine(),
                        "&#d9564dDas passt nicht: Regeln brauchen sichtbaren Text - ohne"
                                + " Zeichen, die man nicht sieht, und ohne"
                                + " Abschnittszeichen."),
                new Zeile(FreistadtSatz.REGELN_NICHT_DEINE, 1L,
                        Einsatz.von("stadt", "Annastadt").mit("besitzer", "Anna"),
                        "&#d9564dDie Regeln von Annastadt setzt &#edf1f3Anna"),
                new Zeile(FreistadtSatz.RECHT_UNBEKANNT, 1L,
                        Einsatz.von("wort", "fliegen"),
                        "&#d9564dfliegen ist kein Buergerrecht.\n&#a5b4bfDie Vorschlagsliste nennt,"
                                + " was moeglich ist."),

                // --- Die Meerinseln von Hafenwerder [Schritt 10] -----------------
                // Die fuenf Handbalken der Inselwache: Was ein Spieler liest, waehrend
                // er irgendwo in Hafenwerder baut.
                new Zeile(WacheSatz.SCHUTZ_INSEL_MEER, 1L, Einsatz.keine(), "&#e3c57eOffenes Meer - hier gehoert nichts niemandem, und gebaut wird hier"
                                + " nicht"),
                new Zeile(WacheSatz.SCHUTZ_INSEL_ANKUNFT, 1L, Einsatz.keine(), "&#e3c57eDie Ankunftsinsel gehoert allen - deine eigene nimmst du mit"
                                + " /werder hafen nehmen"),
                new Zeile(WacheSatz.SCHUTZ_INSEL_FREI, 1L, Einsatz.keine(), "&#e3c57eDiese Insel ist frei - /werder hafen nehmen"),
                new Zeile(WacheSatz.SCHUTZ_FREMDE_INSEL, 1L,
                        Einsatz.von("eigentuemer", "Anna"), "&#d9564dDiese Insel gehoert &#edf1f3Anna"),
                new Zeile(WacheSatz.SCHUTZ_INSEL_GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Inseln sind gerade nicht nachsehbar - versuch es noch einmal."),
                // Die Liste der eigenen Inseln. DIE NULL GEHOERT DAZU, obwohl sie im
                // Spiel nie erscheint - wer keine Insel hat, liest werder.leer. Die
                // Tafel haelt fest, welche Form dann herauskaeme.
                new Zeile(WerderSatz.KOPF, 0L, Einsatz.von("anzahl", "0"), "&#c6a15bDeine Meerinseln: 0"),
                new Zeile(WerderSatz.KOPF, 1L, Einsatz.von("anzahl", "1"), "&#c6a15bDeine Meerinsel"),
                new Zeile(WerderSatz.KOPF, 2L, Einsatz.von("anzahl", "3"), "&#c6a15bDeine Meerinseln: 3"),
                new Zeile(WerderSatz.ZEILE, 1L, Einsatz.von("feld", "2/-3"), "&#a5b4bf  Insel 2/-3"),
                new Zeile(WerderSatz.ZEILE_BENANNT, 1L, Einsatz.von("feld", "2/-3").mit("name", "nordkap"),
                        "&#a5b4bf  Insel &#edf1f3nordkap&#a5b4bf (2/-3)"),
                new Zeile(WerderSatz.LEER, 1L, Einsatz.von("preis", "75.000 Mark"),
                        "&#a5b4bf  Du hast keine Meerinsel - eine kostet 75.000 Mark. Fahr nach"
                                + " Hafenwerder und nimm eine mit /werder hafen nehmen."),
                // Die fuenf Lagen als Chatzeile - dieselben drei, die auch eine Absage
                // begruenden.
                new Zeile(WerderSatz.HIER_MEER, 1L, Einsatz.keine(), "&#a5b4bfHier ist offenes Meer&#6e7a82 - es gehoert niemandem, und gebaut wird"
                                + " hier nicht."),
                new Zeile(WerderSatz.HIER_ANKUNFT, 1L, Einsatz.keine(), "&#a5b4bfDas ist die Ankunftsinsel&#6e7a82 - sie gehoert allen und bleibt frei."
                                + " Deine eigene nimmst du auf einer anderen."),
                new Zeile(WerderSatz.HIER_FREI, 1L,
                        Einsatz.von("feld", "2/-3").mit("preis", "75.000 Mark"), "&#e3c57eInsel 2/-3 ist frei.\n&#a5b4bfNimm sie mit /werder hafen nehmen - sie"
                                + " kostet 75.000 Mark."),
                new Zeile(WerderSatz.HIER_EIGENE, 1L, Einsatz.von("feld", "2/-3"),
                        "&#73bf96Insel 2/-3 gehoert dir."),
                new Zeile(WerderSatz.HIER_FREMD, 1L,
                        Einsatz.von("feld", "2/-3").mit("besitzer", "Anna"), "&#a5b4bfInsel 2/-3 gehoert &#edf1f3Anna&#a5b4bf."),
                new Zeile(WerderSatz.HIER_EIGENE_BENANNT, 1L, Einsatz.von("feld", "2/-3").mit("name", "nordkap"),
                        "&#73bf96Insel nordkap (2/-3) gehoert dir."),
                new Zeile(WerderSatz.HIER_FREMD_BENANNT, 1L,
                        Einsatz.von("feld", "2/-3").mit("besitzer", "Anna").mit("name", "nordkap"),
                        "&#a5b4bfInsel &#edf1f3nordkap&#a5b4bf (2/-3) gehoert &#edf1f3Anna&#a5b4bf."),
                // Genommen - mit Preis und ohne.
                new Zeile(WerderSatz.GENOMMEN, 1L,
                        Einsatz.von("feld", "2/-3").mit("preis", "75.000 Mark")
                                .mit("danach", "25.000 Mark"), "&#73bf96Insel 2/-3 gehoert jetzt dir - 75.000 Mark abgebucht."
                                + "\n&#a5b4bfEs bleiben 25.000 Mark."),
                new Zeile(WerderSatz.GENOMMEN_GRATIS, 1L, Einsatz.von("feld", "2/-3"),
                        "&#73bf96Insel 2/-3 gehoert jetzt dir."),
                // Die Absagen.
                new Zeile(WerderSatz.ABSAGE_AUSSERHALB, 1L, Einsatz.keine(), "&#d9564dHier enden die Inseln von Hafenwerder."),
                new Zeile(WerderSatz.ABSAGE_GENUG, 0L,
                        Einsatz.von("hoechstzahl", "0"), "&#d9564dDu hast schon 0 Meerinseln - mehr erlaubt dein Rang nicht."),
                new Zeile(WerderSatz.ABSAGE_GENUG, 1L,
                        Einsatz.von("hoechstzahl", "1"), "&#d9564dDu hast schon eine Meerinsel - mehr erlaubt dein Rang nicht."),
                new Zeile(WerderSatz.ABSAGE_GENUG, 2L,
                        Einsatz.von("hoechstzahl", "3"), "&#d9564dDu hast schon 3 Meerinseln - mehr erlaubt dein Rang nicht."),
                // Die Werbezeile unter der Absage an der Grenze [Teil H].
                new Zeile(WerderSatz.RANG_WERBUNG, 1L,
                        Einsatz.von("werbung", Wirtschaftswerte.VORGABE_RANG_WERBUNG),
                        "&#e3c57eMehr erlaubt ein hoeherer Rang."),
                new Zeile(WerderSatz.ABSAGE_ZU_WENIG, 1L,
                        Einsatz.von("preis", "75.000 Mark").mit("fehlt", "5.000 Mark"),
                        "&#d9564dEine Insel kostet 75.000 Mark - dir fehlen 5.000 Mark."),
                new Zeile(WerderSatz.ABSAGE_GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Inseln sind gerade nicht nachsehbar - versuch es noch einmal."),
                new Zeile(WerderSatz.ABSAGE_KEINE_WELT, 1L, Einsatz.keine(), "&#d9564dEs gibt keine Inselwelt&#a5b4bf - der Betreiber findet den Grund im"
                                + " Startprotokoll."),
                new Zeile(WerderSatz.ABSAGE_FALSCHE_WELT, 1L,
                        Einsatz.von("welt", "hafenwerder"), "&#a5b4bfMeerinseln gibt es nur in hafenwerder&#6e7a82 - hin kommst du durch den"
                                + " Hafen in Altfurt oder mit /warp hafenwerder."),
                // --- Wolkenwerder [Schritt 11] ---------------------------------
                // Die drei Handbalken der Wolkenwache. Die fremde Insel und das
                // Gestoert-Wort stehen oben bei Hafenwerder - sie gelten fuer BEIDE
                // Inselwelten.
                new Zeile(WacheSatz.SCHUTZ_WOLKE_LEERE, 1L, Einsatz.keine(), "&#e3c57eHier ist nichts - zwischen den Inseln baut niemand"),
                new Zeile(WacheSatz.SCHUTZ_WOLKE_ANKUNFT, 1L, Einsatz.keine(), "&#e3c57eDie Ankunftsplattform gehoert allen - deine eigene Insel nimmst du mit /wolke nehmen"),
                new Zeile(WacheSatz.SCHUTZ_ANKUNFTSHAUS, 1L, Einsatz.keine(), "&#e3c57eDas Ankunftshaus gehoert allen - hier baut niemand"),
                new Zeile(WacheSatz.SCHUTZ_WOLKE_FREI, 1L, Einsatz.keine(), "&#e3c57eDieses Feld ist frei - mit /wolke nehmen bekommst du eine Insel"),
                // Die Liste der eigenen Inseln. DIE NULL GEHOERT DAZU, obwohl sie im
                // Spiel nie erscheint - wer keine Insel hat, liest wolke.leer.
                new Zeile(WolkeSatz.KOPF, 0L, Einsatz.von("anzahl", "0"), "&#c6a15bDeine Wolkeninseln: 0"),
                new Zeile(WolkeSatz.KOPF, 1L, Einsatz.von("anzahl", "1"), "&#c6a15bDeine Wolkeninsel"),
                new Zeile(WolkeSatz.KOPF, 2L, Einsatz.von("anzahl", "3"), "&#c6a15bDeine Wolkeninseln: 3"),
                new Zeile(WolkeSatz.ZEILE, 1L, Einsatz.von("feld", "2/-3"), "&#a5b4bf  Insel 2/-3"),
                new Zeile(WolkeSatz.ZEILE_MITBAUER, 1L,
                        Einsatz.von("feld", "2/-3").mit("mitbauer", "Anna, Bert"), "&#a5b4bf  Insel 2/-3 · Mitbauer: &#edf1f3Anna, Bert"),
                new Zeile(WolkeSatz.LEER, 1L, Einsatz.keine(), "&#a5b4bf  Du hast keine Wolkeninsel - hol dir eine mit /wolke nehmen. Sie kostet nichts."),
                new Zeile(WolkeSatz.NOCH_FREI, 0L, Einsatz.von("hoechstzahl", "0"), "&#a5b4bf  Du darfst 0 Inseln halten - /wolke nehmen"),
                new Zeile(WolkeSatz.NOCH_FREI, 1L, Einsatz.von("hoechstzahl", "1"), "&#a5b4bf  Du darfst eine Insel halten - /wolke nehmen"),
                new Zeile(WolkeSatz.NOCH_FREI, 2L, Einsatz.von("hoechstzahl", "3"), "&#a5b4bf  Du darfst 3 Inseln halten - /wolke nehmen"),
                new Zeile(WolkeSatz.VOLL, 0L, Einsatz.von("hoechstzahl", "0"), "&#a5b4bf  Mehr als 0 Inseln erlaubt dein Rang nicht."),
                new Zeile(WolkeSatz.VOLL, 1L, Einsatz.von("hoechstzahl", "1"), "&#a5b4bf  Mehr als eine Insel erlaubt dein Rang nicht."),
                new Zeile(WolkeSatz.VOLL, 2L, Einsatz.von("hoechstzahl", "3"), "&#a5b4bf  Mehr als 3 Inseln erlaubt dein Rang nicht."),
                // Genommen - mit Preis und ohne. Der zweite ist der Normalfall.
                new Zeile(WolkeSatz.GENOMMEN, 1L,
                        Einsatz.von("feld", "2/-3").mit("preis", "5.000 Mark")
                                .mit("danach", "25.000 Mark"), "&#73bf96Insel 2/-3 gehoert jetzt dir - 5.000 Mark abgebucht.\n&#a5b4bfEs bleiben 25.000 Mark."),
                new Zeile(WolkeSatz.GENOMMEN_GRATIS, 1L, Einsatz.von("feld", "2/-3"), "&#73bf96Insel 2/-3 gehoert jetzt dir.\n&#a5b4bfIn der Truhe liegt, was du zum Anfangen brauchst - Lava und Eis machen den Steingenerator."),
                // Die Insel gehoert ihm, die Bloecke stehen nicht - diesen Satz gibt es
                // in keinem anderen Bereich.
                new Zeile(WolkeSatz.AUFBAU_GESTOERT, 1L, Einsatz.von("feld", "2/-3"), "&#d9564dInsel 2/-3 gehoert dir, aber sie liess sich nicht aufsetzen.\n&#a5b4bfSag es dem Betreiber - mit /wolke zuruecksetzen ist es zu beheben."),
                // Die Absagen.
                new Zeile(WolkeSatz.ABSAGE_GRENZE, 0L, Einsatz.von("hoechstzahl", "0"), "&#d9564dDu hast schon 0 Wolkeninseln - mehr erlaubt dein Rang nicht."),
                new Zeile(WolkeSatz.ABSAGE_GRENZE, 1L, Einsatz.von("hoechstzahl", "1"), "&#d9564dDu hast schon eine Wolkeninsel - mehr erlaubt dein Rang nicht."),
                new Zeile(WolkeSatz.ABSAGE_GRENZE, 2L, Einsatz.von("hoechstzahl", "3"), "&#d9564dDu hast schon 3 Wolkeninseln - mehr erlaubt dein Rang nicht."),
                // Die Werbezeile unter der Absage an der Grenze [Teil H].
                new Zeile(WolkeSatz.RANG_WERBUNG, 1L,
                        Einsatz.von("werbung", Wirtschaftswerte.VORGABE_RANG_WERBUNG),
                        "&#e3c57eMehr erlaubt ein hoeherer Rang."),
                new Zeile(WolkeSatz.ABSAGE_WELT_VOLL, 1L, Einsatz.keine(), "&#d9564dIn Wolkenwerder ist kein Feld mehr frei.\n&#a5b4bfSag es dem Betreiber - die Welt laesst sich vergroessern."),
                new Zeile(WolkeSatz.ABSAGE_ZU_WENIG, 1L,
                        Einsatz.von("preis", "5.000 Mark").mit("fehlt", "500 Mark"), "&#d9564dEine Wolkeninsel kostet 5.000 Mark - dir fehlen 500 Mark."),
                new Zeile(WolkeSatz.ABSAGE_GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Wolkeninseln sind gerade nicht nachsehbar - versuch es noch einmal."),
                new Zeile(MarkSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das geklappt hat, liess sich gerade nicht feststellen - sieh"
                                + " in einer Minute mit /mark verlauf nach."),
                new Zeile(WolkeSatz.ABSAGE_KEINE_WELT, 1L, Einsatz.keine(), "&#d9564dEs gibt keine Wolkenwelt&#a5b4bf - der Betreiber findet den Grund im Startprotokoll."),
                new Zeile(WolkeSatz.KEINE_INSEL, 1L, Einsatz.keine(), "&#a5b4bfDu hast keine Wolkeninsel&#6e7a82 - hol dir eine mit /wolke nehmen."),
                // Die Mitbauer.
                new Zeile(WolkeSatz.MITBAUER_DAZU, 1L, Einsatz.von("spieler", "Anna"), "&#73bf96Anna darf jetzt auf deiner Insel bauen."),
                new Zeile(WolkeSatz.MITBAUER_WEG, 1L, Einsatz.von("spieler", "Anna"), "&#e3c57eAnna darf nicht mehr auf deiner Insel bauen."),
                new Zeile(WolkeSatz.MITBAUER_SCHON, 1L, Einsatz.von("spieler", "Anna"), "&#a5b4bfAnna darf dort schon bauen."),
                new Zeile(WolkeSatz.MITBAUER_NICHT_DABEI, 1L, Einsatz.von("spieler", "Anna"), "&#a5b4bfAnna ist auf dieser Insel kein Mitbauer."),
                new Zeile(WolkeSatz.MITBAUER_UNBEKANNT, 1L, Einsatz.von("spieler", "Anna"), "&#d9564dDen Spieler Anna kennt dieser Server nicht."),
                new Zeile(WolkeSatz.MITBAUER_SELBST, 1L, Einsatz.keine(), "&#a5b4bfDich selbst musst du nicht eintragen - dir gehoert die Insel."),
                new Zeile(WolkeSatz.MITBAUER_FREMD, 1L, Einsatz.von("eigentuemer", "Anna"), "&#d9564dDiese Insel gehoert &#edf1f3Anna&#d9564d - Mitbauer setzt nur der Eigentuemer."),
                // Die Herausforderungen [Teil D]. Die Tafel, dann die Abgabe.
                new Zeile(WolkeSatz.AUFGABEN_KOPF, 1L,
                        Einsatz.von("erfuellt", "3").mit("gesamt", "10"), "&#c6a15bHerausforderungen auf dieser Insel: 3 von 10"),
                new Zeile(WolkeSatz.AUFGABEN_OFFEN, 1L,
                        Einsatz.von("name", "Erster Stein")
                                .mit("verlangt", "64x cobblestone")
                                .mit("belohnung", "50 Mark"), "&#a5b4bf  &#edf1f3Erster Stein&#a5b4bf · 64x cobblestone &#6e7a82· 50 Mark"),
                new Zeile(WolkeSatz.AUFGABEN_OFFEN_OHNE_LOHN, 1L,
                        Einsatz.von("name", "Erster Stein")
                                .mit("verlangt", "64x cobblestone"), "&#a5b4bf  &#edf1f3Erster Stein&#a5b4bf · 64x cobblestone"),
                new Zeile(WolkeSatz.AUFGABEN_FERTIG, 1L,
                        Einsatz.von("name", "Erster Stein"), "&#6e7a82  Erster Stein · erfuellt"),
                new Zeile(WolkeSatz.AUFGABEN_AUS, 1L, Einsatz.keine(), "&#a5b4bfIn Wolkenwerder gibt es keine Herausforderungen&#6e7a82 - der Betreiber schaltet sie in der config.yml ein."),
                new Zeile(WolkeSatz.ABGABE_ERTEILT, 1L,
                        Einsatz.von("name", "Erster Stein").mit("belohnung", "50 Mark")
                                .mit("stufe", "1"), "&#73bf96Erster Stein erfuellt - 50 Mark gutgeschrieben.\n&#a5b4bfDeine Insel ist jetzt auf Stufe 1 - der Steingenerator gibt mehr und besseres Erz."),
                new Zeile(WolkeSatz.ABGABE_ERTEILT_OHNE_LOHN, 1L,
                        Einsatz.von("name", "Erster Stein").mit("stufe", "1"), "&#73bf96Erster Stein erfuellt.\n&#a5b4bfDeine Insel ist jetzt auf Stufe 1 - der Steingenerator gibt mehr und besseres Erz."),
                new Zeile(WolkeSatz.ABGABE_FEHLT, 1L,
                        Einsatz.von("name", "Erster Stein")
                                .mit("fehlt", "24x cobblestone"), "&#d9564dFuer Erster Stein fehlt dir noch: &#edf1f324x cobblestone"),
                new Zeile(WolkeSatz.ABGABE_SCHON, 1L,
                        Einsatz.von("name", "Erster Stein"), "&#a5b4bfErster Stein ist auf dieser Insel schon erfuellt."),
                new Zeile(WolkeSatz.ABGABE_UNBEKANNT, 1L,
                        Einsatz.von("name", "erster-stien"), "&#d9564dDie Herausforderung erster-stien gibt es nicht&#a5b4bf - /wolke aufgaben zeigt alle."),
                new Zeile(WolkeSatz.ABGABE_FREMD, 1L,
                        Einsatz.von("eigentuemer", "Anna"), "&#d9564dDiese Insel gehoert &#edf1f3Anna&#d9564d - abgeben darf nur, wer dort bauen darf."),
                new Zeile(WolkeSatz.ABGABE_WEGGEKOMMEN, 1L,
                        Einsatz.von("name", "Erster Stein"), "&#d9564dBei Erster Stein ist unterwegs etwas abhandengekommen - nichts ist abgegeben.\n&#a5b4bfSieh in deinem Rucksack nach und versuch es noch einmal."),
                // Punkte und Rangliste [Teil E].
                new Zeile(WolkeSatz.PUNKTE_LAEUFT, 1L, Einsatz.von("chunks", "64"), "&#a5b4bfDeine Insel wird gezaehlt - 64 Chunks. Das Ergebnis kommt gleich."),
                new Zeile(WolkeSatz.PUNKTE_FERTIG, 1L,
                        Einsatz.von("punkte", "4711"), "&#c6a15bDeine Insel bringt 4711 Punkte.\n&#a5b4bfWie du stehst, zeigt /wolke rangliste."),
                new Zeile(WolkeSatz.PUNKTE_ZU_FRUEH, 1L,
                        Einsatz.von("sekunden", "90"), "&#e3c57eDiese Insel wurde gerade gezaehlt - in 90 Sekunden geht es wieder."),
                new Zeile(WolkeSatz.PUNKTE_LAEUFT_SCHON, 1L, Einsatz.keine(), "&#e3c57eAuf dieser Insel zaehlt gerade schon jemand - warte, bis es durch ist."),
                new Zeile(WolkeSatz.PUNKTE_AUS, 1L, Einsatz.keine(), "&#a5b4bfIn Wolkenwerder werden keine Punkte gezaehlt&#6e7a82 - der Betreiber fuellt dafuer wolken.punkte.tabelle."),
                new Zeile(WolkeSatz.RANGLISTE_KOPF, 1L, Einsatz.keine(), "&#c6a15bDie besten Wolkeninseln"),
                new Zeile(WolkeSatz.RANGLISTE_ZEILE, 1L,
                        Einsatz.von("rang", "1").mit("spieler", "Anna")
                                .mit("feld", "2/-3").mit("punkte", "4711")
                                .mit("stufe", "3"), "&#a5b4bf  1. &#edf1f3Anna&#a5b4bf · 4711 Punkte · Stufe 3 &#6e7a82· Insel 2/-3"),
                new Zeile(WolkeSatz.RANGLISTE_LEER, 1L, Einsatz.keine(), "&#a5b4bfIn Wolkenwerder hat noch niemand eine Insel - die erste kannst du mit /wolke nehmen haben."),
                // Biom und Zuruecksetzen [Teil F].
                new Zeile(WolkeSatz.BIOM_STAND, 1L,
                        Einsatz.von("biom", "plains").mit("preis", "2.000 Mark"), "&#a5b4bfDiese Insel liegt im Biom &#edf1f3plains&#a5b4bf · ein Wechsel kostet 2.000 Mark"),
                new Zeile(WolkeSatz.BIOM_WAHL, 1L,
                        Einsatz.von("biome", "plains, swamp, taiga"), "&#6e7a82  Zur Wahl: plains, swamp, taiga - /wolke biom <name>"),
                new Zeile(WolkeSatz.BIOM_GESETZT, 1L,
                        Einsatz.von("biom", "swamp").mit("preis", "2.000 Mark")
                                .mit("danach", "8.000 Mark"), "&#73bf96Das Biom deiner Insel ist jetzt swamp - 2.000 Mark abgebucht.\n&#a5b4bfEs bleiben 8.000 Mark. Sichtbar wird es, wenn du die Gegend neu betrittst."),
                new Zeile(WolkeSatz.BIOM_GESETZT_GRATIS, 1L,
                        Einsatz.von("biom", "swamp"), "&#73bf96Das Biom deiner Insel ist jetzt swamp.\n&#a5b4bfSichtbar wird es, wenn du die Gegend neu betrittst."),
                new Zeile(WolkeSatz.BIOM_NICHT_ANGEBOTEN, 1L,
                        Einsatz.von("biom", "nether")
                                .mit("biome", "plains, swamp, taiga"), "&#d9564dDas Biom nether gibt es hier nicht.\n&#a5b4bfZur Wahl: plains, swamp, taiga"),
                new Zeile(WolkeSatz.BIOM_KEINE_WAHL, 1L, Einsatz.keine(), "&#a5b4bfIn Wolkenwerder gibt es keine Biomwahl&#6e7a82 - der Betreiber fuellt dafuer wolken.biome."),
                new Zeile(WolkeSatz.BIOM_ZU_WENIG, 1L,
                        Einsatz.von("preis", "2.000 Mark").mit("fehlt", "500 Mark"),
                        "&#d9564dEin Biomwechsel kostet 2.000 Mark - dir fehlen 500 Mark."),
                new Zeile(WolkeSatz.BIOM_NICHT_DEINE, 1L,
                        Einsatz.von("eigentuemer", "Anna"), "&#d9564dDiese Insel gehoert &#edf1f3Anna&#d9564d - das Biom aendert nur der Eigentuemer."),
                new Zeile(WolkeSatz.ZURUECK_WARNUNG, 1L, Einsatz.keine(), "&#e3c57eDas setzt die Startinsel wieder hin - Wiese, Baum und eine neue Truhe.\n&#a5b4bfWas an ihrer Stelle steht, ist danach weg. Dein Fortschritt bleibt. Noch einmal mit /wolke zuruecksetzen bestaetigen"),
                new Zeile(WolkeSatz.ZURUECK_ERTEILT, 1L,
                        Einsatz.von("feld", "2/-3"), "&#73bf96Die Startinsel auf Feld 2/-3 steht wieder.\n&#a5b4bfIn der Truhe liegt, was du zum Anfangen brauchst."),
                // Die Rangleiter [Schritt 12 Teil D]. {rang} traegt den SCHLUESSEL aus
                // der config.yml - hier die der ausgelieferten Leiter, damit die Tafel
                // dasselbe Bild zeigt, das ein Spieler auf diesem Server liest.
                new Zeile(RangSatz.AUFGESTIEGEN, 1L,
                        Einsatz.von("rang", "siedler"), "&#73bf96Du bist jetzt siedler!"),
                new Zeile(RangSatz.NAECHSTER, 1L,
                        Einsatz.von("rang", "buerger"), "&#a5b4bfAls naechstes: buerger."),
                new Zeile(RangSatz.HOECHSTE, 1L, Einsatz.keine(),
                        "&#c6a15bDamit stehst du auf der hoechsten Stufe."),
                new Zeile(RangSatz.SCHAU_KOPF, 1L, Einsatz.keine(), "&#c6a15bDein Rang"),
                new Zeile(RangSatz.SCHAU_JETZT, 1L, Einsatz.von("rang", "siedler"),
                        "&#a5b4bfDu bist &#edf1f3siedler&#a5b4bf."),
                new Zeile(RangSatz.SCHAU_UNBEKANNT, 1L,
                        Einsatz.von("rang", "stifter").mit("gilt", "reisender"),
                        "&#d9564dEingetragen ist stifter - diese Stufe gibt es nicht mehr."
                                + " Es gilt reisender; bitte melde das dem Team."),
                new Zeile(RangSatz.SCHAU_NAECHSTE, 1L, Einsatz.von("rang", "buerger"),
                        "&#a5b4bfAls naechstes: &#edf1f3buerger&#a5b4bf. Dafuer zaehlt:"),
                new Zeile(RangSatz.SCHAU_STAND_ERFUELLT, 1L, Einsatz.von("stand", "12"),
                        "&#73bf96    du hast 12 - geschafft"),
                new Zeile(RangSatz.SCHAU_STAND_OFFEN, 1L, Einsatz.von("stand", "1"),
                        "&#a5b4bf    du hast 1"),
                new Zeile(RangSatz.SCHAU_FUSS, 1L, Einsatz.keine(),
                        "&#6e7a82/rang leiter zeigt alle Stufen."),
                new Zeile(RangSatz.LEITER_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie Rangleiter"),
                new Zeile(RangSatz.LEITER_ERREICHT, 1L,
                        Einsatz.von("rang", "reisender"),
                        "&#a5b4bf  reisender - erreicht"),
                new Zeile(RangSatz.LEITER_JETZT, 1L, Einsatz.von("rang", "siedler"),
                        "&#edf1f3  siedler - hier stehst du"),
                new Zeile(RangSatz.LEITER_OFFEN, 1L, Einsatz.von("rang", "buerger"),
                        "&#6e7a82  buerger - offen"),
                new Zeile(RangSatz.AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfAuf diesem Server gibt es keine Raenge."),
                new Zeile(RangSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDein Rang liess sich nicht lesen&#a5b4bf - versuche es noch"
                                + " einmal. Der Grund steht im Serverprotokoll."),
                new Zeile(RangSatz.KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/rang zeigt den Rang eines Spielers - auf der Konsole gibt"
                                + " es keinen."),



                // DIE REGELN UND DIE BEFEHLSLISTE [Schritt 13 Teil B]. Der
                // Regeltext ist der erste MEHRZEILIGE Satz des Projekts: Fuenf
                // Zeilen in einem Wert, getrennt durch die Umbruchmarke. Diese
                // Tafel haelt ihn als EIN Bild mit vier Umbruechen - genau das,
                // was der Spieler im Chat und als Bloecke im Fenster sieht.

                new Zeile(RegelnSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie Regeln des Freimarkenbundes"),
                new Zeile(RegelnSatz.TEXT, 1L, Einsatz.keine(),
                        "&#a5b4bf- Baue nur auf eigenem Grund. Eine Parzelle gehoert dem, der sie "
                        + "genommen hat.\n&#a5b4bf- Nimm nichts, was dir nicht gehoert. Diebstahl "
                        + "aus Kisten und Laeden wird geahndet.\n&#a5b4bf- Kein Angriff auf andere "
                        + "Spieler in den geschuetzten Welten.\n&#a5b4bf- Keine Hilfsmittel, die dir "
                        + "Vorteile verschaffen - kein Durchblick durch Stein, kein Fliegen, keine "
                        + "Makros.\n&#a5b4bf- Sei anstaendig im Chat. Beleidigung und fremde Werbung "
                        + "haben hier keinen Platz."),
                new Zeile(RegelnSatz.FUSS, 1L, Einsatz.keine(),
                        "&#6e7a82Wer dagegen handelt, verliert Rang, Grund oder den Zugang."),
                new Zeile(RegelnSatz.KNOPF, 1L, Einsatz.keine(),
                        "&#edf1f3Gelesen"),
                // DIE ANMELDUNG [Schritt 13 Teil C, 21.11.2026]. Der Regeltext steht
                // oben und nicht hier - das Formular zeigt jenen, und ein zweiter waere
                // derselbe Text an zwei Orten.
                new Zeile(AnmeldeSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bAufnahme in den Freimarkenbund"),
                new Zeile(AnmeldeSatz.FRAGE, 1L, Einsatz.keine(),
                        "&#e3c57eNimmst du diese Regeln an? Mit der Annahme wirst du "
                        + "Buerger des Bundes."),
                new Zeile(AnmeldeSatz.ANNEHMEN, 1L, Einsatz.keine(),
                        "&#73bf96Ich nehme an"),
                new Zeile(AnmeldeSatz.SPAETER, 1L, Einsatz.keine(),
                        "&#6e7a82Spaeter"),
                new Zeile(AnmeldeSatz.ANGENOMMEN, 1L, Einsatz.keine(),
                        "&#73bf96Angenommen - willkommen im Freimarkenbund!"
                        + "\n&#a5b4bfMit /parzelle nehmen bekommst du deine erste "
                        + "Parzelle, und sie ist gratis."),
                new Zeile(AnmeldeSatz.SCHON_ANGENOMMEN, 1L, Einsatz.keine(),
                        "&#a5b4bfDu hast die Regeln schon angenommen."),
                new Zeile(AnmeldeSatz.HINWEIS, 1L, Einsatz.keine(),
                        "&#e3c57eTippe /regeln annehmen, um die Regeln anzunehmen."),
                new Zeile(AnmeldeSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#a5b4bfAnnehmen kann nur ein Spieler - die Konsole stimmt fuer "
                        + "niemanden zu."),
                new Zeile(AnmeldeSatz.NICHT_VERLANGT, 1L, Einsatz.keine(),
                        "&#a5b4bfAuf diesem Server ist keine Anmeldung noetig."),
                // Die Absage am BUNDstand - sie steht bei den Handelssaetzen in der
                // Datei und darum hier bei den uebrigen Bescheiden.
                new Zeile(ShopSatz.SHOP_NICHT_ANGEMELDET, 1L, Einsatz.keine(),
                        "&#d9564dErst annehmen: /regeln"),
                // DER RUNDGANG [Schritt 13 Teil D]. Die Saetze der einzelnen Stationen
                // stehen hier nicht - welche es gibt, bestimmt der Betreiber, und ab
                // Werk gibt es keine.
                new Zeile(RundgangSatz.STATION, 1L,
                        Einsatz.von("station", "Das Zunfthaus").mit("gesehen", 2L)
                                .mit("alle", 6L),
                        "&#c6a15bDas Zunfthaus&#6e7a82 - Station 2 von 6"),
                new Zeile(RundgangSatz.ABGESCHLOSSEN, 1L, Einsatz.keine(),
                        "&#73bf96Rundgang geschafft - du kennst Altfurt!"
                        + "\n&#a5b4bfJetzt fehlt nur noch deine erste Parzelle:"
                        + " /parzelle nehmen, und sie ist gratis."),
                // DIE FUEHRUNG [05.12.2026]: Anzeige, Hinweis und /rundgang. Die Zahlen
                // sind VERSCHIEDEN voneinander, damit ein vertauschter Platzhalter auffaellt.
                new Zeile(RundgangSatz.BALKEN, 1L,
                        Einsatz.von("nummer", 3L).mit("alle", 13L)
                                .mit("station", "Das Osttor").mit("rest", 85L),
                        "&#c6a15bRundgang 3/13&#6e7a82 - &#edf1f3Das Osttor&#6e7a82 -"
                        + " noch 85 m"),
                new Zeile(RundgangSatz.WEITER, 1L, Einsatz.von("station", "Das Osttor"),
                        "&#a5b4bfWeiter zur naechsten Station: &#edf1f3Das"
                        + " Osttor&#6e7a82 - folge der Spur."),
                new Zeile(RundgangSatz.WEITER_OHNE_SPUR, 1L,
                        Einsatz.von("station", "Das Osttor"),
                        "&#a5b4bfWeiter zur naechsten Station: &#edf1f3Das Osttor"),
                new Zeile(RundgangSatz.RUNDE_FERTIG, 1L, Einsatz.keine(),
                        "&#73bf96Rundgang noch einmal geschafft - die Spur ruht."),
                new Zeile(RundgangSatz.RUNDE_ENDE, 1L, Einsatz.keine(),
                        "&#73bf96Ende der Runde - die Spur ruht."),
                new Zeile(RundgangSatz.STAND_KOPF, 1L,
                        Einsatz.von("gesehen", 2L).mit("alle", 13L),
                        "&#c6a15bDein Rundgang durch Altfurt&#6e7a82 - 2 von 13 Stationen"),
                new Zeile(RundgangSatz.STAND_ZIEL, 1L,
                        Einsatz.von("station", "Das Osttor").mit("nummer", 3L)
                                .mit("alle", 13L),
                        "&#a5b4bf  Naechstes Ziel: &#edf1f3Das Osttor&#6e7a82 (Station 3"
                        + " von 13)"),
                new Zeile(RundgangSatz.STAND_SPUR, 1L, Einsatz.von("rest", 85L),
                        "&#a5b4bf  Folge der Spur - noch 85 m."),
                new Zeile(RundgangSatz.STAND_ANDERSWO, 1L, Einsatz.keine(),
                        "&#a5b4bf  In Altfurt zeigt dir eine Spur den Weg."),
                new Zeile(RundgangSatz.STAND_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bf  Die Spur ist aus - /rundgang an schaltet sie wieder"
                        + " ein."),
                new Zeile(RundgangSatz.STAND_FERTIG, 1L, Einsatz.keine(),
                        "&#73bf96  Du kennst Altfurt.&#a5b4bf Noch einmal mit Spur:"
                        + " /rundgang neu"),
                new Zeile(RundgangSatz.STAND_FERTIG_OHNE_SPUR, 1L, Einsatz.keine(),
                        "&#73bf96  Du kennst Altfurt."),
                new Zeile(RundgangSatz.AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfSpur und Anzeige des Rundgangs sind aus. Wieder an:"
                        + " /rundgang an"),
                new Zeile(RundgangSatz.AN, 1L, Einsatz.keine(),
                        "&#73bf96Spur und Anzeige des Rundgangs sind an."),
                new Zeile(RundgangSatz.NEU, 1L, Einsatz.von("station", "Das Buergeramt"),
                        "&#73bf96Der Rundgang beginnt von vorn.&#a5b4bf Erste Station:"
                        + " &#edf1f3Das Buergeramt&#a5b4bf - folge der Spur. Was du schon"
                        + " gesehen hast, bleibt fuer deinen Rang gezaehlt."),
                new Zeile(RundgangSatz.ABGESCHALTET, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Spur des Rundgangs laeuft gerade nicht. Deinen"
                        + " Stand zeigt /rundgang."),
                new Zeile(RundgangSatz.KEINER, 1L, Einsatz.keine(),
                        "&#a5b4bfIn Altfurt gibt es noch keinen Rundgang."),
                new Zeile(RundgangSatz.KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/rundgang zeigt den Rundgang eines Spielers - auf der"
                        + " Konsole gibt es keinen."),
                new Zeile(RundgangSatz.NICHT_LESBAR, 1L, Einsatz.keine(),
                        "&#d9564dDer Rundgang hat gerade nicht geantwortet - versuch es"
                        + " gleich noch einmal."),
                // /weg [06.12.2026]: die Spur zu einem Ziel. Das Bild kommt aus dem Lauf.
                new Zeile(WegSatz.BALKEN, 1L, Einsatz.von("ziel", "Kornmark").mit("rest", 85L),
                        "&#c6a15bWeg&#6e7a82 - &#edf1f3Kornmark&#6e7a82 - noch 85 m"),
                new Zeile(WegSatz.LISTE_KOPF, 1L, Einsatz.keine(), "&#c6a15bWohin willst du?"),
                new Zeile(WegSatz.LISTE_ZEILE, 1L, Einsatz.von("schluessel", "kornmark")
                        .mit("ziel", "Kornmark"), "&#a5b4bf  /weg kornmark&#6e7a82 - &#edf1f3Kornmark"),
                new Zeile(WegSatz.LISTE_FUSS, 1L, Einsatz.keine(), "&#6e7a82Eine Spur zeigt dir den Weg, nur dir. Beenden: /weg aus"),
                new Zeile(WegSatz.LOS, 1L, Einsatz.von("ziel", "Kornmark"), "&#73bf96Die Spur zu &#edf1f3Kornmark&#73bf96 beginnt.&#a5b4bf Beenden: /weg aus"),
                new Zeile(WegSatz.SCHON_DA, 1L, Einsatz.von("ziel", "Kornmark"), "&#a5b4bfDu bist schon da: &#edf1f3Kornmark"),
                new Zeile(WegSatz.ANGEKOMMEN, 1L, Einsatz.von("ziel", "Kornmark"), "&#73bf96Angekommen: &#edf1f3Kornmark"),
                new Zeile(WegSatz.AUS, 1L, Einsatz.keine(), "&#a5b4bfDie Spur ist aus."),
                new Zeile(WegSatz.NICHTS_LAUFEND, 1L, Einsatz.keine(), "&#a5b4bfGerade zeigt dir keine Spur den Weg."),
                new Zeile(WegSatz.UNBEKANNT, 1L, Einsatz.von("eingabe", "mond"), "&#d9564dDieses Ziel kenne ich nicht: mond.&#a5b4bf Alle Ziele zeigt /weg."),
                new Zeile(WegSatz.ANDERE_WELT, 1L, Einsatz.keine(), "&#a5b4bfDie Spur gibt es nur in Altfurt."),
                new Zeile(WegSatz.KEINE, 1L, Einsatz.keine(), "&#a5b4bfEs gibt gerade keine Wege, denen eine Spur folgen koennte."),
                new Zeile(WegSatz.KEINE_KONSOLE, 1L, Einsatz.keine(), "&#a5b4bf/weg zeigt die Spur eines Spielers - auf der Konsole gibt es keine."),
                // SCHRITT 14: die Lotterie in Altfurt [22.11.2026]. Die Zahlen sind
                // klein und VERSCHIEDEN voneinander: Bei zweimal derselben Zahl waere
                // ein vertauschter Platzhalter nicht zu sehen.
                new Zeile(LotterieSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie Lotterie von Altfurt"),
                new Zeile(LotterieSatz.STAND_GRATIS, 1L,
                        Einsatz.von("gezogen", 0L).mit("hoechste", 20L),
                        "&#73bf96Dein naechstes Los ist gratis. &#6e7a82Heute gezogen: 0 von 20."),
                new Zeile(LotterieSatz.STAND_PREIS, 1L,
                        Einsatz.von("preis", "500 Mark").mit("gezogen", 1L)
                                .mit("hoechste", 20L),
                        "&#a5b4bfDein naechstes Los kostet &#c6a15b500 Mark&#a5b4bf. &#6e7a82Heute gezogen: 1 von 20."),
                new Zeile(LotterieSatz.STAND_GENUG, 1L,
                        Einsatz.von("hoechste", 20L),
                        "&#e3c57eDu hast heute alle 20 Lose gezogen - morgen ist wieder eines gratis."),
                new Zeile(LotterieSatz.STAND_STAFFEL, 1L,
                        Einsatz.von("staffel", "1. gratis - 2. 500 - 3. 1000"),
                        "&#6e7a82Die Staffel in Mark: 1. gratis - 2. 500 - 3. 1000"),
                new Zeile(LotterieSatz.STAND_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82Ziehen mit /lotterie ziehen"),
                new Zeile(LotterieSatz.GEZOGEN_MARK, 1L,
                        Einsatz.von("gewinn", "Handvoll Mark")
                                .mit("menge", "200 Mark")
                                .mit("preis", "500 Mark"),
                        "&#73bf96Handvoll Mark: &#c6a15b200 Mark&#73bf96 &#6e7a82(Los: 500 Mark)"),
                new Zeile(LotterieSatz.GEZOGEN_GEGENSTAND, 0L,
                        Einsatz.von("gewinn", "Diamant").mit("menge", 0L)
                                .mit("preis", "500 Mark"),
                        "&#73bf96Gewonnen: 0 x Diamant &#6e7a82(Los: 500 Mark)"),
                new Zeile(LotterieSatz.GEZOGEN_GEGENSTAND, 1L,
                        Einsatz.von("gewinn", "Fischerhut von Altfurt").mit("menge", 1L)
                                .mit("preis", "gratis"),
                        "&#73bf96Gewonnen: Fischerhut von Altfurt &#6e7a82(Los: gratis)"),
                new Zeile(LotterieSatz.GEZOGEN_GEGENSTAND, 2L,
                        Einsatz.von("gewinn", "Diamant").mit("menge", 2L)
                                .mit("preis", "500 Mark"),
                        "&#73bf96Gewonnen: 2 x Diamant &#6e7a82(Los: 500 Mark)"),
                new Zeile(LotterieSatz.ZU_WENIG, 1L,
                        Einsatz.von("preis", "1.000 Mark")
                                .mit("guthaben", "300 Mark"),
                        "&#d9564dDas naechste Los kostet 1.000 Mark - du hast 300 Mark."),
                new Zeile(LotterieSatz.HEUTE_GENUG, 1L,
                        Einsatz.von("hoechste", 20L),
                        "&#e3c57eDu hast heute alle 20 Lose gezogen - morgen ist wieder eines gratis."),
                new Zeile(LotterieSatz.KEIN_PLATZ, 0L, Einsatz.von("fehlt", 0L),
                        "&#d9564dIn deinem Rucksack fehlt Platz fuer 0 Stueck - dein Los ist nicht verbraucht."),
                new Zeile(LotterieSatz.KEIN_PLATZ, 1L, Einsatz.von("fehlt", 1L),
                        "&#d9564dIn deinem Rucksack fehlt Platz fuer 1 Stueck - dein Los ist nicht verbraucht."),
                new Zeile(LotterieSatz.KEIN_PLATZ, 2L, Einsatz.von("fehlt", 4L),
                        "&#d9564dIn deinem Rucksack fehlt Platz fuer 4 Stueck - dein Los ist nicht verbraucht."),
                new Zeile(LotterieSatz.ERSTATTET, 1L,
                        Einsatz.von("preis", "500 Mark"),
                        "&#d9564dDer Gewinn kam nicht an - deine 500 Mark hast du noch."),
                new Zeile(LotterieSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Lotterie antwortet gerade nicht - es ist nichts passiert."),
                new Zeile(LotterieSatz.AUS, 1L, Einsatz.keine(),
                        "&#e3c57eIn Altfurt wird gerade nicht gezogen."),
                new Zeile(LotterieSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dEin Los zieht ein Spieler. Von der Konsole geht das nicht."),
                // SCHRITT 14: der Angelwettbewerb [22.11.2026]. Die Geldwerte sind
                // TEXTE mit ihrer Einheit - genau so setzt der Befehl sie ein, naemlich
                // ueber sprache.betrag. Eine nackte Zahl hier waere eine Tafel, die ein
                // Bild festhaelt, das im Spiel nie entsteht.
                new Zeile(WettbewerbSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDer Angelwettbewerb von Altfurt"),
                new Zeile(WettbewerbSatz.OFFEN, 1L,
                        Einsatz.von("bis", "19:00").mit("topf", "2.000 Mark")
                                .mit("teilnehmer", 8L),
                        "&#73bf96Der Wettbewerb laeuft bis 19:00. &#a5b4bfIm Topf: &#c6a15b2.000 Mark&#a5b4bf von 8 Teilnehmern."),
                new Zeile(WettbewerbSatz.GESCHLOSSEN, 1L,
                        Einsatz.von("beginn", "18:00"),
                        "&#e3c57eGerade laeuft kein Wettbewerb. Der naechste beginnt um 18:00."),
                new Zeile(WettbewerbSatz.EIGENER_STAND, 0L,
                        Einsatz.von("punkte", 0L).mit("platz", 8L),
                        "&#a5b4bfDu hast 0 Punkte und liegst auf Platz 8."),
                new Zeile(WettbewerbSatz.EIGENER_STAND, 1L,
                        Einsatz.von("punkte", 1L).mit("platz", 7L),
                        "&#a5b4bfDu hast 1 Punkt und liegst auf Platz 7."),
                new Zeile(WettbewerbSatz.EIGENER_STAND, 2L,
                        Einsatz.von("punkte", 42L).mit("platz", 3L),
                        "&#a5b4bfDu hast 42 Punkte und liegst auf Platz 3."),
                new Zeile(WettbewerbSatz.MITMACHEN, 1L,
                        Einsatz.von("startgeld", "250 Mark"),
                        "&#6e7a82Mitmachen mit /wettbewerb anmelden (250 Mark)"),
                new Zeile(WettbewerbSatz.RANGLISTE_KOPF, 1L, Einsatz.keine(),
                        "&#edf1f3Die Rangliste"),
                new Zeile(WettbewerbSatz.PLATZ, 1L,
                        Einsatz.von("platz", 1L).mit("name", "Anna")
                                .mit("punkte", 120L),
                        "&#a5b4bf  1. Anna - 120"),
                new Zeile(WettbewerbSatz.RANGLISTE_LEER, 1L, Einsatz.keine(),
                        "&#6e7a82  Noch ist niemand dabei."),
                new Zeile(WettbewerbSatz.ANGEMELDET, 1L,
                        Einsatz.von("startgeld", "250 Mark")
                                .mit("topf", "1.250 Mark"),
                        "&#73bf96Du bist dabei - 250 Mark gezahlt. &#a5b4bfIm Topf: &#c6a15b1.250 Mark"),
                new Zeile(WettbewerbSatz.SCHON_DABEI, 1L, Einsatz.keine(),
                        "&#e3c57eDu bist schon angemeldet."),
                new Zeile(WettbewerbSatz.KEIN_LAUF, 1L,
                        Einsatz.von("beginn", "18:00 (Freitag/Samstag)"),
                        "&#e3c57eGerade laeuft kein Wettbewerb. Der naechste beginnt um 18:00 (Freitag/Samstag)."),
                new Zeile(WettbewerbSatz.ZU_WENIG, 1L,
                        Einsatz.von("startgeld", "250 Mark")
                                .mit("guthaben", "100 Mark"),
                        "&#d9564dDas Startgeld ist 250 Mark - du hast 100 Mark."),
                new Zeile(WettbewerbSatz.AUS, 1L, Einsatz.keine(),
                        "&#e3c57eIn Altfurt wird gerade nicht gewertet."),
                new Zeile(WettbewerbSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Wettbewerb antwortet gerade nicht - es ist nichts passiert."),
                new Zeile(WettbewerbSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dAnmelden kann ein Spieler. Von der Konsole geht das nicht."),
                new Zeile(WettbewerbSatz.ANSAGE_BEGINN, 1L,
                        Einsatz.von("bis", "19:00").mit("startgeld", "250 Mark"),
                        "&#c6a15bDer Angelwettbewerb hat begonnen! &#a5b4bfBis 19:00, Startgeld 250 Mark - /wettbewerb anmelden"),
                new Zeile(WettbewerbSatz.ANSAGE_ENDE, 1L,
                        Einsatz.von("teilnehmer", 8L).mit("topf", "2.000 Mark"),
                        "&#c6a15bDer Angelwettbewerb ist zu Ende. &#a5b4bf8 Teilnehmer, &#c6a15b2.000 Mark&#a5b4bf im Topf:"),
                new Zeile(WettbewerbSatz.ANSAGE_SIEGER, 1L,
                        Einsatz.von("platz", 1L).mit("name", "Anna")
                                .mit("punkte", 120L).mit("preis", "1.000 Mark"),
                        "&#a5b4bf  1. Anna - 120 Punkte, &#c6a15b1.000 Mark"),
                new Zeile(WettbewerbSatz.ANSAGE_NIEMAND, 1L, Einsatz.keine(),
                        "&#6e7a82Niemand war dabei."),
                new Zeile(WettbewerbSatz.GEWONNEN, 1L,
                        Einsatz.von("platz", 1L).mit("punkte", 120L)
                                .mit("preis", "1.000 Mark"),
                        "&#73bf96Platz 1 im Angelwettbewerb mit 120 Punkten: &#c6a15b1.000 Mark"),
                new Zeile(TerminSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie naechsten Termine"),
                new Zeile(TerminSatz.LEER, 1L, Einsatz.keine(),
                        "&#6e7a82Gerade steht nichts im Kalender."),
                new Zeile(TerminSatz.ZEILE, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("titel", "Adventsbauen"),
                        "&#a5b4bf  24.12. 19:00  &#edf1f3Adventsbauen&#a5b4bf  (Nr. 12)"),
                new Zeile(TerminSatz.ZEILE_ABGESAGT, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("titel", "Adventsbauen"),
                        "&#6e7a82  24.12. 19:00  Adventsbauen - abgesagt  (Nr. 12)"),
                new Zeile(TerminSatz.FUSS, 1L, Einsatz.von("nummer", "12"),
                        "&#6e7a82Mehr mit /termine zeigen 12 - anmelden mit /termine dabei"
                                + " 12"),
                new Zeile(TerminSatz.ZEIGEN_KOPF, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("bis", "24.12. 20:00").mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen &#a5b4bf24.12. 19:00 bis 24.12. 20:00  (Nr."
                                + " 12)"),
                new Zeile(TerminSatz.ZEIGEN_TEXT, 1L, Einsatz.von("text", "Thema Lebkuchenhaus"),
                        "&#a5b4bfThema Lebkuchenhaus"),
                new Zeile(TerminSatz.ZEIGEN_DABEI, 1L, Einsatz.von("anzahl", 1L),
                        "&#a5b4bf1 Spieler ist dabei."),
                new Zeile(TerminSatz.ZEIGEN_DABEI, 2L, Einsatz.von("anzahl", 2L),
                        "&#a5b4bf2 Spieler sind dabei."),
                new Zeile(TerminSatz.ZEIGEN_DABEI, 0L, Einsatz.von("anzahl", 0L),
                        "&#a5b4bf0 Spieler sind dabei."),
                new Zeile(TerminSatz.ZEIGEN_PREIS, 1L,
                        Einsatz.von("spieler", "Anna").mit("preis", "2.000 Mark"),
                        "&#a5b4bf  Anna gewann &#c6a15b2.000 Mark"),
                new Zeile(TerminSatz.DABEI, 1L,
                        Einsatz.von("zeit", "24.12. 19:00").mit("titel", "Adventsbauen"),
                        "&#73bf96Du bist dabei: &#a5b4bfAdventsbauen, 24.12. 19:00"),
                new Zeile(TerminSatz.SCHON_DABEI, 1L,
                        Einsatz.von("zeit", "24.12. 19:00").mit("titel", "Adventsbauen"),
                        "&#e3c57eDu bist schon angemeldet: Adventsbauen, 24.12. 19:00"),
                new Zeile(TerminSatz.DOCH_NICHT, 1L, Einsatz.von("titel", "Adventsbauen"),
                        "&#a5b4bfDu bist nicht mehr angemeldet: Adventsbauen"),
                new Zeile(TerminSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dAnmelden kann sich nur ein Spieler."),
                new Zeile(TerminSatz.DABEI_WETTBEWERB, 1L, Einsatz.keine(),
                        "&#e3c57eDiesen Termin fuehrt der Server selbst - wie man mitmacht,"
                                + " steht in seiner Beschreibung."),
                new Zeile(TerminSatz.LEITEN_HINWEIS, 1L, Einsatz.keine(),
                        "&#e3c57eSo legst du einen Termin an und aenderst"
                                + " ihn:\n&#a5b4bf/termine neu 24.12. 19:00"
                                + " Adventsbauen\n&#a5b4bf/termine beschreiben 12 Treffpunkt am"
                                + " Markt\n&#a5b4bf/termine dauer 12 2h\n&#a5b4bf/termine verschieben"
                                + " 12 25.12. 20:00\n&#a5b4bf/termine absagen 12"),
                new Zeile(TerminSatz.PREIS_HINWEIS, 1L, Einsatz.keine(),
                        "&#e3c57e/termine preis 12 Steve 2000 zahlt 2.000 Mark an Steve."),
                new Zeile(TerminSatz.ENTFERNEN_HINWEIS, 1L, Einsatz.keine(),
                        "&#e3c57e/termine entfernen 12 nimmt einen Termin samt Text und"
                                + " Gewinnern ganz weg."),
                new Zeile(TerminSatz.ANGELEGT, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("bis", "24.12. 20:00").mit("titel", "Adventsbauen"),
                        "&#73bf96Angelegt: &#a5b4bfAdventsbauen, 24.12. 19:00 bis 24.12."
                                + " 20:00  (Nr. 12)"),
                new Zeile(TerminSatz.GEAENDERT, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("bis", "24.12. 20:00").mit("titel", "Adventsbauen"),
                        "&#73bf96Geaendert: &#a5b4bfAdventsbauen, 24.12. 19:00 bis 24.12."
                                + " 20:00  (Nr. 12)"),
                new Zeile(TerminSatz.ABGESAGT, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("titel", "Adventsbauen"),
                        "&#e3c57eAbgesagt ist: Adventsbauen, 24.12. 19:00  (Nr. 12)"),
                new Zeile(TerminSatz.ENTFERNT, 1L, Einsatz.von("nummer", "12"),
                        "&#73bf96Termin Nr. 12 ist entfernt."),
                new Zeile(TerminSatz.ANGABE_TAG, 1L, Einsatz.keine(),
                        "&#d9564dWelcher Tag? Schreib heute, morgen, 24.12. oder"
                                + " 24.12.2027."),
                new Zeile(TerminSatz.ANGABE_UHRZEIT, 1L, Einsatz.keine(),
                        "&#d9564dNach dem Tag kommt die Uhrzeit, etwa 19:00."),
                new Zeile(TerminSatz.VERGANGEN, 1L, Einsatz.keine(),
                        "&#d9564dDieser Zeitpunkt ist schon vorbei."),
                new Zeile(TerminSatz.ZU_WEIT, 1L, Einsatz.keine(),
                        "&#d9564dSo weit voraus geht es nicht - hoechstens ein Jahr."),
                new Zeile(TerminSatz.OHNE_TITEL, 1L, Einsatz.keine(),
                        "&#d9564dNach der Uhrzeit fehlt noch der Titel."),
                new Zeile(TerminSatz.TEXT_UNBRAUCHBAR, 1L,
                        Einsatz.von("titellaenge", 48L).mit("textlaenge", 256L),
                        "&#d9564dDas passt nicht: Ein Titel hat hoechstens 48 Zeichen,"
                                + " eine Beschreibung 256, beide ohne Sonderzeichen, die man nicht"
                                + " sieht."),
                new Zeile(TerminSatz.DAUER_UNBRAUCHBAR, 1L, Einsatz.keine(),
                        "&#d9564dDie Dauer steht da wie 90m, 2h oder 3d - hoechstens 14"
                                + " Tage."),
                new Zeile(TerminSatz.ZU_VIELE, 1L, Einsatz.von("grenze", 1L),
                        "&#d9564dIm Kalender ist nur Platz fuer 1 Termin."),
                new Zeile(TerminSatz.ZU_VIELE, 2L, Einsatz.von("grenze", 2L),
                        "&#d9564dIm Kalender ist nur Platz fuer 2 Termine."),
                new Zeile(TerminSatz.ZU_VIELE, 0L, Einsatz.von("grenze", 0L),
                        "&#d9564dIm Kalender ist nur Platz fuer 0 Termine."),
                new Zeile(TerminSatz.UNBEKANNT, 1L, Einsatz.von("nummer", "12"),
                        "&#d9564dEinen Termin Nr. 12 gibt es nicht."),
                new Zeile(TerminSatz.SCHON_BEGONNEN, 1L, Einsatz.von("nummer", "12"),
                        "&#d9564dTermin Nr. 12 hat schon begonnen. Absagen und verschieben"
                                + " geht nur vorher."),
                new Zeile(TerminSatz.VORBEI, 1L, Einsatz.von("nummer", "12"),
                        "&#d9564dTermin Nr. 12 ist schon vorbei."),
                new Zeile(TerminSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Kalender antwortet gerade nicht - versuch es gleich"
                                + " noch einmal."),
                new Zeile(TerminSatz.ANSAGE, 1L,
                        Einsatz.von("minuten", 1L).mit("nummer", "12")
                                .mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen &#a5b4bfbeginnt in 1 Minute - /termine"
                                + " zeigen 12"),
                new Zeile(TerminSatz.ANSAGE, 2L,
                        Einsatz.von("minuten", 2L).mit("nummer", "12")
                                .mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen &#a5b4bfbeginnt in 2 Minuten - /termine"
                                + " zeigen 12"),
                new Zeile(TerminSatz.ANSAGE, 0L,
                        Einsatz.von("minuten", 0L).mit("nummer", "12")
                                .mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen &#a5b4bfbeginnt in 0 Minuten - /termine"
                                + " zeigen 12"),
                new Zeile(TerminSatz.ANSAGE_BEGINN, 1L,
                        Einsatz.von("nummer", "12").mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen &#a5b4bfbeginnt jetzt - /termine zeigen 12"),
                new Zeile(TerminSatz.BEITRITT, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12. 19:00")
                                .mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen &#a5b4bfbeginnt 24.12. 19:00 - /termine"
                                + " zeigen 12"),
                new Zeile(TerminSatz.PREIS_ANSAGE, 1L,
                        Einsatz.von("spieler", "Anna").mit("preis", "2.000 Mark")
                                .mit("titel", "Adventsbauen"),
                        "&#c6a15bAdventsbauen: &#edf1f3Anna&#c6a15b &#a5b4bfgewinnt"
                                + " &#c6a15b2.000 Mark"),
                new Zeile(TerminSatz.PREIS_AUS, 1L, Einsatz.keine(),
                        "&#e3c57ePreise sind ausgeschaltet - in der config.yml steht"
                                + " kalender.preisgeld-je-tag auf 0."),
                new Zeile(TerminSatz.PREIS_SELBST, 1L, Einsatz.keine(),
                        "&#d9564dDir selbst kannst du keinen Preis geben."),
                new Zeile(TerminSatz.PREIS_WER, 1L, Einsatz.von("name", "Stewe"),
                        "&#d9564dStewe hat hier noch nie gespielt."),
                new Zeile(TerminSatz.PREIS_FRIST, 1L, Einsatz.keine(),
                        "&#d9564dPreise gibt es vom Beginn bis einen Tag nach dem Ende."),
                new Zeile(TerminSatz.PREIS_DECKEL, 1L, Einsatz.von("rest", "500 Mark"),
                        "&#d9564dSo viel Preisgeld ist heute nicht mehr da - es bleiben"
                                + " 500 Mark."),
                new Zeile(TerminSatz.PREIS_UNGEWISS, 1L, Einsatz.von("nummer", "12"),
                        "&#d9564dOb der Preis gebucht ist, steht nicht fest. Sieh in einer"
                                + " Minute mit /termine zeigen 12 nach, bevor du es noch einmal"
                                + " versuchst."),
                new Zeile(ChronikSatz.KOPF, 1L,
                        Einsatz.von("seite", 1L).mit("seiten", 3L),
                        "&#c6a15bChronik &#a5b4bfSeite 1 von 3"),
                new Zeile(ChronikSatz.ZEILE, 1L,
                        Einsatz.von("nummer", "12").mit("zeit", "24.12.2026")
                                .mit("art", "Termin").mit("name", "Adventsbauen"),
                        "&#a5b4bf  24.12.2026  Termin: &#edf1f3Adventsbauen&#a5b4bf  (Nr. 12)"),
                new Zeile(ChronikSatz.FUSS, 1L, Einsatz.von("nummer", "12"),
                        "&#6e7a82Blaettern mit /freimarken chronik 2 - eine Zeile entfernen"
                                + " mit /freimarken chronik entfernen 12"),
                new Zeile(ChronikSatz.LEER, 1L, Einsatz.keine(),
                        "&#6e7a82In der Chronik steht noch nichts."),
                new Zeile(ChronikSatz.ENTFERNT, 1L, Einsatz.von("nummer", "12"),
                        "&#73bf96Zeile Nr. 12 ist aus der Chronik entfernt."),
                new Zeile(ChronikSatz.UNBEKANNT, 1L, Einsatz.von("nummer", "12"),
                        "&#d9564dEine Zeile Nr. 12 gibt es in der Chronik nicht."),
                new Zeile(ChronikSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Chronik antwortet gerade nicht - versuch es gleich noch"
                                + " einmal."),

                // DIE SCHNITZELJAGD [06.12.2026]: Startknopf, Stempel, /jagd, der Wochenbeste
                // und der Aushang am Markt - je Satz genau eine Zeile. Die Bilder stehen von
                // Hand aus der Vorlage gerechnet (Rolle je Teil, Werte eingesetzt).
                new Zeile(JagdSatz.GESTARTET, 1L, Einsatz.von("von", "5"),
                        "&#73bf96Die Schnitzeljagd beginnt!&#6e7a82 5 Stationen - die Uhr laeuft."),
                new Zeile(JagdSatz.NEU_BEGONNEN, 1L, Einsatz.von("von", "5"),
                        "&#e3c57eDein Zeitlimit war um - die Jagd beginnt von vorn.&#6e7a82 5 Stationen, die Uhr laeuft."),
                new Zeile(JagdSatz.ZWEITLAUF, 1L, Einsatz.von("betrag", "1.000 Mark"),
                        "&#e3c57eDieser Lauf zaehlt nicht fuer den Wochenbesten - du kanntest schon Stationen.&#6e7a82 Die 1.000 Mark fuers Ziel gibt es trotzdem."),
                new Zeile(JagdSatz.ZWEITLAUF_OHNE_BELOHNUNG, 1L, Einsatz.keine(),
                        "&#e3c57eDieser Lauf zaehlt nicht fuer den Wochenbesten - du kanntest schon Stationen."),
                new Zeile(JagdSatz.STEMPELPASS, 1L, Einsatz.von("stempel", "2").mit("von", "5"),
                        "&#c6a15bDein Stempelpass&#6e7a82 - 2/5 gestempelt"),
                new Zeile(JagdSatz.RAETSEL_KOPF, 1L, Einsatz.von("nummer", "3").mit("von", "5"),
                        "&#edf1f3Raetsel 3 von 5:"),
                new Zeile(JagdSatz.RAETSEL_ZEILE, 1L, Einsatz.von("zeile", "Wo das Wasser rauscht"),
                        "&#a5b4bf  Wo das Wasser rauscht"),
                new Zeile(JagdSatz.GESTEMPELT, 1L, Einsatz.von("ort", "Brunnen am Markt").mit("stempel", "2").mit("von", "5"),
                        "&#73bf96Gestempelt: &#edf1f3Brunnen am Markt&#6e7a82 (2/5)"),
                new Zeile(JagdSatz.GESCHAFFT, 1L, Einsatz.von("zeit", "12:34").mit("von", "5"),
                        "&#73bf96Geschafft! Alle 5 Stationen in &#edf1f312:34&#73bf96."),
                new Zeile(JagdSatz.BELOHNUNG, 1L, Einsatz.von("betrag", "250 Mark"),
                        "&#a5b4bf  Belohnung: &#c6a15b250 Mark"),
                new Zeile(JagdSatz.FREIGESCHALTET, 1L, Einsatz.von("name", "Spurensucher").mit("posten", "titel-spurensucher"),
                        "&#a5b4bf  Freigeschaltet: &#edf1f3Spurensucher&#a5b4bf - anlegen mit /mark muenzhaus tragen titel-spurensucher"),
                new Zeile(JagdSatz.SCHON_FERTIG, 1L, Einsatz.von("zeit", "12:34"),
                        "&#a5b4bfDiese Woche hast du die Jagd schon geschafft (12:34). Am Montag gibt es neue Stationen."),
                new Zeile(JagdSatz.ABGELAUFEN, 1L, Einsatz.keine(),
                        "&#e3c57eDein Zeitlimit ist um. Am Aushang auf dem Markt beginnst du neu."),
                new Zeile(JagdSatz.KEINE, 1L, Einsatz.keine(),
                        "&#a5b4bfDiese Woche gibt es keine Schnitzeljagd."),
                new Zeile(JagdSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Jagd hat gerade nicht geantwortet - versuch es gleich noch einmal. Doppelt bezahlt wird nie."),
                new Zeile(JagdSatz.KEIN_LAUF, 1L, Einsatz.keine(),
                        "&#a5b4bfDu jagst diese Woche noch nicht. Der Aushang mit dem Startschild steht auf dem Markt."),
                new Zeile(JagdSatz.KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/jagd zeigt den Stempelpass eines Spielers - auf der Konsole gibt es keinen. Die Liste: /jagd liste"),
                new Zeile(JagdSatz.TIPP, 1L, Einsatz.von("tipp", "Folge dem Wasser."),
                        "&#e3c57eTipp: &#a5b4bfFolge dem Wasser."),
                new Zeile(JagdSatz.TIPP_NOCH_NICHT, 1L, Einsatz.von("minuten", "7"),
                        "&#6e7a82Gib nicht so schnell auf - ein Tipp kommt in 7 Min."),
                new Zeile(JagdSatz.WOCHENBESTER, 1L, Einsatz.von("name", "Anna").mit("zeit", "12:34"),
                        "&#73bf96Faehrtenleser der Woche: &#edf1f3Anna&#6e7a82 - die Schnitzeljagd in 12:34"),
                new Zeile(JagdSatz.WOCHENBESTER_DU, 1L, Einsatz.von("zeit", "12:34").mit("betrag", "1.000 Mark"),
                        "&#73bf96Du warst der Schnellste der Schnitzeljagd (12:34): &#c6a15b1.000 Mark"),
                new Zeile(JagdSatz.LISTE_KOPF, 1L, Einsatz.von("alle", "47"),
                        "&#c6a15bSchnitzeljagd&#6e7a82 (47 Stationen im Vorrat) - diese Woche:"),
                new Zeile(JagdSatz.LISTE_WOCHE, 1L, Einsatz.von("nummer", "1").mit("name", "Brunnen").mit("ort", "12/64/-30").mit("block", "Heuballen"),
                        "&#a5b4bf  1. &#edf1f3Brunnen&#a5b4bf 12/64/-30 &#6e7a82- Heuballen"),
                new Zeile(JagdSatz.LISTE_ZEILE, 1L, Einsatz.von("name", "Brunnen").mit("ort", "12/64/-30").mit("bereich", "Umland").mit("block", "Heuballen"),
                        "&#a5b4bf  &#edf1f3Brunnen&#a5b4bf 12/64/-30 &#6e7a82- Umland - Heuballen"),
                new Zeile(JagdSatz.LISTE_STAND, 1L, Einsatz.von("fertige", "4").mit("name", "Anna").mit("zeit", "12:34"),
                        "&#6e7a82Diese Woche fertig: 4 - am schnellsten Anna in 12:34. Der Vorrat:"),
                new Zeile(JagdSatz.LISTE_STAND_LEER, 1L, Einsatz.keine(),
                        "&#6e7a82Diese Woche ist noch niemand fertig. Der Vorrat:"),
                new Zeile(JagdSatz.NEU_GEZOGEN, 1L, Einsatz.von("verfallen", "3").mit("von", "5"),
                        "&#73bf96Neu gezogen: 5 Stationen.\n&#e3c57e3 Laeufe dieser Woche sind verfallen. Wer schon bezahlt wurde, wird es diese Woche nicht noch einmal."),
                new Zeile(JagdSatz.ZURUECKSETZEN_WER, 1L, Einsatz.keine(),
                        "&#e3c57eWessen Lauf? Hinter /jagd zuruecksetzen gehoert der Name des Spielers."),
                new Zeile(JagdSatz.ZURUECKSETZEN_UNBEKANNT, 1L, Einsatz.von("spieler", "Anna"),
                        "&#d9564dEinen Spieler Anna kennt dieser Server nicht."),
                new Zeile(JagdSatz.ZURUECKSETZEN_NICHTS, 1L, Einsatz.von("spieler", "Anna"),
                        "&#a5b4bfAnna jagt diese Woche nicht - es gibt nichts zurueckzusetzen."),
                new Zeile(JagdSatz.ZURUECKGESETZT, 1L, Einsatz.von("spieler", "Anna"),
                        "&#73bf96Der Lauf von Anna ist zurueckgesetzt.\n&#e3c57eWer diese Woche schon bezahlt wurde, wird es nicht noch einmal. Der neue Lauf zaehlt fuer den Wochenbesten."),
                new Zeile(JagdSatz.ZURUECKGESETZT_ZWEITLAUF, 1L, Einsatz.von("spieler", "Anna"),
                        "&#73bf96Der Lauf von Anna ist zurueckgesetzt.\n&#e3c57eWer diese Woche schon bezahlt wurde, wird es nicht noch einmal. Der neue Lauf zaehlt nicht fuer den Wochenbesten - Anna kannte schon Stationen."),
                new Zeile(JagdSatz.NICHT_LESBAR, 1L, Einsatz.keine(),
                        "&#d9564dDie Jagd hat gerade nicht geantwortet - versuch es gleich noch einmal."),
                new Zeile(JagdSatz.TAFEL_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bSchnitzeljagd"),
                new Zeile(JagdSatz.TAFEL_TEXT, 1L, Einsatz.von("von", "5"),
                        "&#a5b4bf5 Stationen, jede Woche neue. Klick das Schild!"),
                new Zeile(JagdSatz.TAFEL_BELOHNUNG, 1L, Einsatz.von("geschafft", "250 Mark").mit("bester", "1.000 Mark"),
                        "&#6e7a82Geschafft: 250 Mark - der Schnellste: 1.000 Mark"),
                new Zeile(JagdSatz.TAFEL_FERTIGE, 1L, Einsatz.von("fertige", "4"),
                        "&#a5b4bfDiese Woche fertig: 4"),
                new Zeile(JagdSatz.TAFEL_BESTER, 1L, Einsatz.von("name", "Anna").mit("zeit", "12:34"),
                        "&#a5b4bfAm schnellsten: &#edf1f3Anna&#a5b4bf (12:34)"),
                new Zeile(JagdSatz.TAFEL_KEIN_BESTER, 1L, Einsatz.keine(),
                        "&#6e7a82Noch ist niemand fertig."),
                new Zeile(JagdSatz.TAFEL_AUS, 1L, Einsatz.keine(),
                        "&#6e7a82Diese Woche ruht die Jagd."),

                // DIE BUNDESPROJEKTE [07.12.2026, B2]: /spenden, Ansagen, Team, Tafel.
                new Zeile(SpendenSatz.LISTE_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bBundesprojekte"),
                new Zeile(SpendenSatz.LISTE_ZEILE, 1L, Einsatz.von("projekt", "turm").mit("name", "Leuchtturm").mit("stand", "312.500 Mark").mit("ziel", "500.000 Mark").mit("prozent", "62").mit("eigene", "1.000 Mark"),
                        "&#edf1f3Leuchtturm&#6e7a82 (turm)&#a5b4bf - &#c6a15b312.500 Mark&#a5b4bf von &#c6a15b500.000 Mark&#a5b4bf (62 %), von dir &#c6a15b1.000 Mark"),
                new Zeile(SpendenSatz.LISTE_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfGerade sammelt der Bund fuer kein Projekt."),
                new Zeile(SpendenSatz.LISTE_FUSS, 1L, Einsatz.von("mindest", "100 Mark"),
                        "&#6e7a82Spenden mit /spenden, dem Betrag und dem Projekt - ab 100 Mark."),
                new Zeile(SpendenSatz.GESPENDET, 1L, Einsatz.von("betrag", "1.000 Mark").mit("name", "Leuchtturm").mit("prozent", "62").mit("eigene", "1.000 Mark").mit("gesamt", "5.000 Mark"),
                        "&#73bf96Danke! &#c6a15b1.000 Mark&#73bf96 fuer Leuchtturm.&#6e7a82 Stand 62 % - von dir hier 1.000 Mark, insgesamt 5.000 Mark."),
                new Zeile(SpendenSatz.TITEL, 1L, Einsatz.von("posten", "titel-goenner"),
                        "&#e3c57eNeuer Titel freigeschaltet! &#a5b4bfAnlegen mit /mark muenzhaus tragen titel-goenner"),
                new Zeile(SpendenSatz.ANGEBOT, 1L, Einsatz.von("betrag", "1.000 Mark").mit("name", "Leuchtturm").mit("zahl", "25000").mit("projekt", "turm"),
                        "&#e3c57e1.000 Mark an Leuchtturm spenden?\n&#6e7a82Bestaetigen mit /spenden 25000 turm bestaetigen"),
                new Zeile(SpendenSatz.MEHRERE, 1L, Einsatz.keine(),
                        "&#d9564dDer Bund sammelt fuer mehrere Projekte - nenne eines."),
                new Zeile(SpendenSatz.KEINES, 1L, Einsatz.keine(),
                        "&#d9564dGerade sammelt der Bund fuer kein Projekt."),
                new Zeile(SpendenSatz.UNBEKANNT, 1L, Einsatz.von("projekt", "turm"),
                        "&#d9564dEin Projekt turm gibt es nicht.&#6e7a82 Die Liste zeigt /spenden."),
                new Zeile(SpendenSatz.NIMMT_NICHTS, 1L, Einsatz.von("name", "Leuchtturm"),
                        "&#d9564dLeuchtturm nimmt keine Spenden mehr."),
                new Zeile(SpendenSatz.UNTER_MINDEST, 1L, Einsatz.von("mindest", "100 Mark"),
                        "&#d9564dDie kleinste Spende ist 100 Mark."),
                new Zeile(SpendenSatz.BETRAG_UNGUELTIG, 1L, Einsatz.von("betrag", "1.000 Mark"),
                        "&#d9564d1.000 Mark ist kein Betrag.&#6e7a82 Erwartet wird eine ganze Zahl, etwa 1000."),
                new Zeile(SpendenSatz.ZU_WENIG, 1L, Einsatz.von("betrag", "1.000 Mark"),
                        "&#d9564dFuer 1.000 Mark reicht dein Guthaben nicht."),
                new Zeile(SpendenSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dSpenden sind gerade abgeschaltet."),
                new Zeile(SpendenSatz.KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#d9564dSpenden kann nur ein Spieler."),
                new Zeile(SpendenSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Spendenkasse antwortet gerade nicht - es ist nichts gebucht."),
                new Zeile(SpendenSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb deine Spende ankam, liess sich gerade nicht feststellen&#a5b4bf - sieh mit /mark verlauf oder /spenden nach, bevor du noch einmal spendest."),
                new Zeile(SpendenSatz.ERSTATTET, 1L, Einsatz.von("betrag", "1.000 Mark").mit("name", "Leuchtturm"),
                        "&#e3c57eLeuchtturm wurde abgebrochen - deine Spenden von &#c6a15b1.000 Mark&#e3c57e sind zurueck auf deinem Konto."),
                new Zeile(SpendenSatz.ANSAGE_NEU, 1L, Einsatz.von("name", "Leuchtturm").mit("ziel", "500.000 Mark"),
                        "&#c6a15bNeues Bundesprojekt: &#edf1f3Leuchtturm&#a5b4bf - der Bund sammelt 500.000 Mark. Spenden mit /spenden."),
                new Zeile(SpendenSatz.ANSAGE_MEILENSTEIN, 1L, Einsatz.von("name", "Leuchtturm").mit("prozent", "62").mit("spieler", "Anna"),
                        "&#edf1f3Leuchtturm&#a5b4bf ist zu 62 % finanziert - Dank an Anna!"),
                new Zeile(SpendenSatz.ANSAGE_ERREICHT, 1L, Einsatz.von("name", "Leuchtturm").mit("spieler", "Anna"),
                        "&#c6a15bZiel erreicht! &#edf1f3Leuchtturm&#a5b4bf ist finanziert - Dank an Anna und alle Spender. Der Bund baut."),
                new Zeile(SpendenSatz.ANSAGE_GEBAUT, 1L, Einsatz.von("name", "Leuchtturm"),
                        "&#c6a15bLeuchtturm steht!&#a5b4bf Danke an alle Spender."),
                new Zeile(SpendenSatz.ANSAGE_GESCHLOSSEN, 1L, Einsatz.von("name", "Leuchtturm"),
                        "&#e3c57eLeuchtturm wurde abgebrochen - alle Spenden gehen zurueck."),
                new Zeile(SpendenSatz.TEAM_WIE, 1L, Einsatz.keine(),
                        "&#a5b4bf/bundesprojekt neu, Schluessel, Ziel und Name - oder beschreibung, schliessen, gebaut je mit dem Schluessel - oder liste."),
                new Zeile(SpendenSatz.TEAM_NEU, 1L, Einsatz.von("projekt", "turm").mit("name", "Leuchtturm").mit("ziel", "500.000 Mark"),
                        "&#73bf96Bundesprojekt Leuchtturm (turm) angelegt - Ziel 500.000 Mark."),
                new Zeile(SpendenSatz.TEAM_SCHLUESSEL, 1L, Einsatz.von("projekt", "turm"),
                        "&#d9564dturm geht nicht als Schluessel.&#6e7a82 Erlaubt sind a-z, Ziffern und -, hoechstens 32 Zeichen."),
                new Zeile(SpendenSatz.TEAM_VERGEBEN, 1L, Einsatz.von("projekt", "turm"),
                        "&#d9564dDen Schluessel turm gibt es schon."),
                new Zeile(SpendenSatz.TEAM_NAME, 1L, Einsatz.von("hoechstens", "3"),
                        "&#d9564dDer Name fehlt oder ist laenger als 3 Zeichen."),
                new Zeile(SpendenSatz.TEAM_ZIEL, 1L, Einsatz.von("von", "250.000 Mark").mit("bis", "2.000.000 Mark"),
                        "&#d9564dDas Ziel liegt zwischen 250.000 Mark und 2.000.000 Mark."),
                new Zeile(SpendenSatz.TEAM_ZU_VIELE, 1L, Einsatz.von("hoechstens", "3"),
                        "&#d9564dEs sammeln schon 3 Projekte - erst eines bauen oder schliessen."),
                new Zeile(SpendenSatz.TEAM_BESCHRIEBEN, 1L, Einsatz.von("projekt", "turm"),
                        "&#73bf96Beschreibung von turm gesetzt."),
                new Zeile(SpendenSatz.TEAM_SCHLIESSEN_FRAGE, 1L, Einsatz.von("name", "Leuchtturm").mit("projekt", "turm").mit("spender", "4").mit("stand", "312.500 Mark"),
                        "&#d9564dLeuchtturm schliessen? 4 Spender bekommen zusammen 312.500 Mark zurueck.\n&#6e7a82Bestaetigen mit /bundesprojekt schliessen turm bestaetigen"),
                new Zeile(SpendenSatz.TEAM_GESCHLOSSEN, 1L, Einsatz.von("name", "Leuchtturm").mit("spender", "4").mit("stand", "312.500 Mark"),
                        "&#73bf96Leuchtturm geschlossen - 312.500 Mark an 4 Spender zurueckgebucht."),
                new Zeile(SpendenSatz.TEAM_GEBAUT, 1L, Einsatz.von("name", "Leuchtturm"),
                        "&#73bf96Leuchtturm ist als gebaut markiert."),
                new Zeile(SpendenSatz.TEAM_FALSCHER_ZUSTAND, 1L, Einsatz.von("name", "Leuchtturm").mit("zustand", "offen"),
                        "&#d9564dLeuchtturm ist offen - das geht so nicht."),
                new Zeile(SpendenSatz.TEAM_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das geklappt hat, liess sich gerade nicht feststellen&#a5b4bf - sieh mit /bundesprojekt liste nach, bevor du es noch einmal versuchst."),
                new Zeile(SpendenSatz.TEAM_LISTE_ZEILE, 1L, Einsatz.von("projekt", "turm").mit("name", "Leuchtturm").mit("zustand", "offen").mit("stand", "312.500 Mark").mit("ziel", "500.000 Mark").mit("prozent", "62").mit("spender", "4"),
                        "&#edf1f3turm&#a5b4bf Leuchtturm - offen, &#c6a15b312.500 Mark&#a5b4bf von &#c6a15b500.000 Mark&#a5b4bf (62 %), 4 Spender"),
                new Zeile(SpendenSatz.TAFEL_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bBundesprojekte - Spendenstock"),
                new Zeile(SpendenSatz.TAFEL_PROJEKT, 1L, Einsatz.von("name", "Leuchtturm").mit("stand", "312.500 Mark").mit("ziel", "500.000 Mark").mit("prozent", "62"),
                        "&#edf1f3Leuchtturm&#a5b4bf 312.500 Mark / 500.000 Mark (62 %)"),
                new Zeile(SpendenSatz.TAFEL_BALKEN, 1L, Einsatz.von("voll", "||||").mit("leer", "||"),
                        "&#c6a15b||||&#6e7a82||"),
                new Zeile(SpendenSatz.TAFEL_ERREICHT, 1L, Einsatz.keine(),
                        "&#73bf96Erreicht - der Bund baut. Spenden gehen weiter."),
                new Zeile(SpendenSatz.TAFEL_SPENDER, 1L, Einsatz.von("platz", "1").mit("name", "Leuchtturm").mit("summe", "900 Mark"),
                        "&#6e7a821. Leuchtturm 900 Mark"),
                new Zeile(SpendenSatz.TAFEL_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfGerade sammelt der Bund fuer kein Projekt."),
                new Zeile(SpendenSatz.TAFEL_FUSS, 1L, Einsatz.von("mindest", "100 Mark"),
                        "&#6e7a82/spenden - ab 100 Mark"),
                new Zeile(SpendenSatz.KNOPF, 1L, Einsatz.von("betrag", "1.000 Mark"),
                        "&#e3c57e[1.000 Mark]"),
                new Zeile(SpendenSatz.BOSSBAR, 1L, Einsatz.von("name", "Leuchtturm").mit("prozent", "150"),
                        "&#edf1f3Leuchtturm&#a5b4bf - 150 %"),

                // DER SCHMIED [07.12.2026, C2]: Chatkarte, /schmied und Preistafel.
                new Zeile(SchmiedSatz.KARTE_KOPF, 1L, Einsatz.von("art", "diamond_pickaxe").mit("schaden", "1561").mit("hoechst", "1561"),
                        "&#c6a15bSchmied&#a5b4bf - diamond_pickaxe: 1561 von 1561 Haltbarkeit fehlen."),
                new Zeile(SchmiedSatz.KNOPF_REPARIEREN, 1L, Einsatz.von("preis", "3.122 Mark"),
                        "&#e3c57e[Reparieren fuer 3.122 Mark]"),
                new Zeile(SchmiedSatz.KNOPF_ZAEHLER, 1L, Einsatz.von("preis", "3.122 Mark").mit("zaehler", "39"),
                        "&#e3c57e[Zaehler 39 zuruecksetzen fuer 3.122 Mark]"),
                new Zeile(SchmiedSatz.PREISE, 1L, Einsatz.von("jepunkt", "2 Mark").mit("mindest", "10 Mark").mit("zaehler", "39").mit("radius", "6"),
                        "&#c6a15bSchmied&#a5b4bf - Reparatur 2 Mark je fehlendem Haltbarkeitspunkt, mindestens 10 Mark. \"Zu teuer\"-Zaehler zuruecksetzen: 39.\n&#6e7a82Gegenstand in die Hand, dann Rechtsklick auf den Amboss im Schmiedehof oder /schmied reparieren bzw. /schmied zaehler - bis 6 Bloecke vor der Theke."),
                new Zeile(SchmiedSatz.AUFSCHLAG, 1L, Einsatz.von("muster", "netherite_*").mit("prozent", "150"),
                        "&#6e7a82  netherite_*: 150 % des Preises"),
                new Zeile(SchmiedSatz.ANGEBOT_REPARATUR, 1L, Einsatz.von("art", "diamond_pickaxe").mit("schaden", "1561").mit("preis", "3.122 Mark"),
                        "&#e3c57ediamond_pickaxe reparieren (1561 Punkte) fuer 3.122 Mark?\n&#6e7a82Bestaetigen mit /schmied reparieren bestaetigen - den Gegenstand in der Hand lassen."),
                new Zeile(SchmiedSatz.ANGEBOT_ZAEHLER, 1L, Einsatz.von("art", "diamond_pickaxe").mit("zaehler", "39").mit("preis", "3.122 Mark"),
                        "&#e3c57eDen Zaehler von diamond_pickaxe (39) zuruecksetzen fuer 3.122 Mark?\n&#6e7a82Bestaetigen mit /schmied zaehler bestaetigen - den Gegenstand in der Hand lassen."),
                new Zeile(SchmiedSatz.REPARIERT, 1L, Einsatz.von("art", "diamond_pickaxe").mit("preis", "3.122 Mark"),
                        "&#73bf96diamond_pickaxe ist wieder heil.&#6e7a82 Bezahlt: 3.122 Mark."),
                new Zeile(SchmiedSatz.ZAEHLER_ZURUECK, 1L, Einsatz.von("art", "diamond_pickaxe").mit("preis", "3.122 Mark"),
                        "&#73bf96Der Zaehler von diamond_pickaxe steht wieder auf 0.&#6e7a82 Bezahlt: 3.122 Mark."),
                new Zeile(SchmiedSatz.ZU_WENIG, 1L, Einsatz.von("preis", "3.122 Mark"),
                        "&#d9564dFuer 3.122 Mark reicht dein Guthaben nicht."),
                new Zeile(SchmiedSatz.NEUES_ANGEBOT, 1L, Einsatz.keine(),
                        "&#d9564dDer Gegenstand in deiner Hand oder sein Preis hat sich geaendert - es ist nichts gebucht.&#6e7a82 Hier das neue Angebot:"),
                new Zeile(SchmiedSatz.KEIN_GEGENSTAND, 1L, Einsatz.keine(),
                        "&#d9564dNimm den Gegenstand in die Hand, den der Schmied richten soll."),
                new Zeile(SchmiedSatz.OHNE_HALTBARKEIT, 1L, Einsatz.von("art", "diamond_pickaxe"),
                        "&#d9564ddiamond_pickaxe nutzt sich nicht ab - da gibt es nichts zu reparieren."),
                new Zeile(SchmiedSatz.UNZERBRECHLICH, 1L, Einsatz.von("art", "diamond_pickaxe"),
                        "&#d9564ddiamond_pickaxe ist unzerbrechlich - da gibt es nichts zu reparieren."),
                new Zeile(SchmiedSatz.UNBESCHAEDIGT, 1L, Einsatz.von("art", "diamond_pickaxe"),
                        "&#d9564ddiamond_pickaxe ist unbeschaedigt."),
                new Zeile(SchmiedSatz.OHNE_ZAEHLER, 1L, Einsatz.von("art", "diamond_pickaxe"),
                        "&#d9564ddiamond_pickaxe hat keinen Zaehler - da gibt es nichts zurueckzusetzen."),
                new Zeile(SchmiedSatz.LEIHGABE, 1L, Einsatz.keine(),
                        "&#d9564dLeihgaben richtet der Schmied nicht."),
                new Zeile(SchmiedSatz.SPEZIALWERKZEUG, 1L, Einsatz.keine(),
                        "&#d9564dSpezialwerkzeuge repariert der Werkzeugschmied eigens.&#6e7a82 Im Menue unter Spezialwerkzeuge oder mit /schmied werkzeug."),
                new Zeile(SchmiedSatz.ZU_WEIT, 1L, Einsatz.von("radius", "6"),
                        "&#d9564dDer Schmied hoert dich nicht.&#6e7a82 Stell dich bis 6 Bloecke vor seine Theke im Schmiedehof von Altfurt."),
                new Zeile(SchmiedSatz.KEIN_SCHMIED, 1L, Einsatz.keine(),
                        "&#d9564dDer Schmied hat gerade keine Theke."),
                new Zeile(SchmiedSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dDer Schmied arbeitet gerade nicht."),
                new Zeile(SchmiedSatz.KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#d9564dZum Schmied kann nur ein Spieler."),
                new Zeile(SchmiedSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Kasse antwortet gerade nicht - es ist nichts gebucht."),
                new Zeile(SchmiedSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb bezahlt wurde, liess sich gerade nicht feststellen&#a5b4bf - der Gegenstand ist unveraendert. Sieh mit /mark verlauf (Mark) bzw. /mark muenzhaus verlauf (Goldmark) nach und melde dich beim Team, bevor du noch einmal bezahlst."),
                // Die Spezialwerkzeuge [08.12.2026, E3, J5a].
                new Zeile(SchmiedSatz.WZ_STUMPF, 1L, Einsatz.keine(),
                        "&#d9564dDieses Werkzeug ist stumpf und tut nichts mehr.&#6e7a82 Der Werkzeugschmied repariert es."),
                new Zeile(SchmiedSatz.WZ_KOPF, 1L, Einsatz.von("radius", "6"),
                        "&#c6a15bSpezialwerkzeuge&#6e7a82 - je Art eines, an dich gebunden. Kaufen beim Werkzeugschmied (bis 6 Bloecke)."),
                new Zeile(SchmiedSatz.WZ_ZEILE_NEU, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("text", "leuchtet").mit("preis", "20.000 Mark").mit("art", "laterne"),
                        "&#a5b4bfLaterne des Wanderers&#6e7a82: leuchtet - 20.000 Mark, /schmied werkzeug kaufen laterne"),
                new Zeile(SchmiedSatz.WZ_ZEILE_HAT, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("abnutzung", "12").mit("haltbarkeit", "600").mit("ersatz", "5.000 Mark").mit("art", "laterne"),
                        "&#a5b4bfLaterne des Wanderers&#6e7a82: deins, Abnutzung 12 von 600; Ersatz 5.000 Mark, /schmied werkzeug ersatz laterne"),
                new Zeile(SchmiedSatz.WZ_ANGEBOT_KAUF, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("preis", "20.000 Mark").mit("art", "laterne"),
                        "&#a5b4bfLaterne des Wanderers fuer 20.000 Mark.&#6e7a82 Bestaetigen: /schmied werkzeug kaufen laterne bestaetigen"),
                new Zeile(SchmiedSatz.WZ_ANGEBOT_ERSATZ, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("preis", "5.000 Mark").mit("art", "laterne"),
                        "&#a5b4bfErsatz fuer Laterne des Wanderers: 5.000 Mark. Dein altes Stueck erlischt.&#6e7a82 Bestaetigen: /schmied werkzeug ersatz laterne bestaetigen"),
                new Zeile(SchmiedSatz.WZ_ANGEBOT_REPARATUR, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("abnutzung", "12").mit("preis", "120 Mark").mit("art", "laterne"),
                        "&#a5b4bfLaterne des Wanderers reparieren (12 Punkte): 120 Mark.&#6e7a82 Bestaetigen: /schmied werkzeug reparieren laterne bestaetigen"),
                new Zeile(SchmiedSatz.WZ_GEKAUFT, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("preis", "20.000 Mark"),
                        "&#73bf96Laterne des Wanderers gehoert jetzt dir&#a5b4bf - 20.000 Mark bezahlt."),
                new Zeile(SchmiedSatz.WZ_ERSETZT, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("preis", "5.000 Mark"),
                        "&#73bf96Neue Laterne des Wanderers&#a5b4bf - 5.000 Mark bezahlt. Das alte Stueck gilt nicht mehr."),
                new Zeile(SchmiedSatz.WZ_REPARIERT, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("preis", "120 Mark"),
                        "&#73bf96Laterne des Wanderers ist wieder wie neu&#a5b4bf - 120 Mark bezahlt."),
                new Zeile(SchmiedSatz.WZ_TEAM_GEGEBEN, 1L, Einsatz.von("name", "Laterne des Wanderers"),
                        "&#73bf96Das Team hat dir Laterne des Wanderers gegeben."),
                new Zeile(SchmiedSatz.WZ_TEAM_ERSETZT, 1L, Einsatz.von("name", "Laterne des Wanderers"),
                        "&#73bf96Das Team hat dir Laterne des Wanderers ersetzt&#a5b4bf - das alte Stueck ist erloschen."),
                new Zeile(SchmiedSatz.WZ_SCHON, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("art", "laterne"),
                        "&#d9564dDu hast schon eine Laterne des Wanderers.&#6e7a82 Verloren? /schmied werkzeug ersatz laterne"),
                new Zeile(SchmiedSatz.WZ_NICHT_GEKAUFT, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("art", "laterne"),
                        "&#d9564dDu hast keine Laterne des Wanderers.&#6e7a82 Kaufen: /schmied werkzeug kaufen laterne"),
                new Zeile(SchmiedSatz.WZ_UNBESCHAEDIGT, 1L, Einsatz.von("name", "Laterne des Wanderers"),
                        "&#d9564dLaterne des Wanderers ist nicht abgenutzt."),
                new Zeile(SchmiedSatz.WZ_UNBEKANNT, 1L, Einsatz.von("liste", "laterne, sammelbeutel"),
                        "&#d9564dDieses Werkzeug fuehrt der Schmied nicht.&#6e7a82 Es gibt: laterne, sammelbeutel"),
                new Zeile(SchmiedSatz.WZ_AUS, 1L, Einsatz.keine(),
                        "&#d9564dSpezialwerkzeuge gibt es gerade nicht."),
                new Zeile(SchmiedSatz.WZ_KEIN_PLATZ, 1L, Einsatz.keine(),
                        "&#d9564dMach erst einen Platz im Rucksack frei&#a5b4bf - es ist nichts gebucht."),
                new Zeile(SchmiedSatz.WZ_ERLOSCHEN, 1L, Einsatz.von("name", "Laterne des Wanderers"),
                        "&#d9564dDiese Laterne des Wanderers ist ersetzt worden und zerfaellt."),
                new Zeile(SchmiedSatz.WZ_NICHT_HIER, 1L, Einsatz.von("name", "Werkzeugschmied Konrad"),
                        "&#d9564dSpezialwerkzeuge fuehrt &#c6a15bWerkzeugschmied Konrad&#d9564d - geh zu ihm."),
                new Zeile(SchmiedSatz.MENUE_WERKZEUGE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bSpezialwerkzeuge"),
                new Zeile(SchmiedSatz.MENUE_WERKZEUGE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKaufen, ersetzen, reparieren"),
                new Zeile(SchmiedSatz.MENUE_WZ_NEU_NAME, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("preis", "20.000 Mark"),
                        "&#73bf96Laterne des Wanderers - 20.000 Mark"),
                new Zeile(SchmiedSatz.MENUE_WZ_TEXT, 1L, Einsatz.von("text", "leuchtet"),
                        "&#a5b4bfleuchtet"),
                new Zeile(SchmiedSatz.MENUE_WZ_HAT_NAME, 1L, Einsatz.von("name", "Laterne des Wanderers").mit("abnutzung", "12").mit("haltbarkeit", "600"),
                        "&#c6a15bLaterne des Wanderers&#6e7a82 - Abnutzung 12 von 600"),
                new Zeile(SchmiedSatz.MENUE_WZ_ERSATZ_NAME, 1L, Einsatz.von("preis", "5.000 Mark"),
                        "&#73bf96Ersatz - 5.000 Mark"),
                new Zeile(SchmiedSatz.MENUE_WZ_ERSATZ_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfNeues Stueck; das alte erlischt"),
                new Zeile(SchmiedSatz.MENUE_WZ_REPARATUR_NAME, 1L, Einsatz.von("preis", "120 Mark"),
                        "&#73bf96Reparieren - 120 Mark"),
                new Zeile(SchmiedSatz.MENUE_WZ_REPARATUR_ERKLAERUNG, 1L, Einsatz.von("abnutzung", "12").mit("haltbarkeit", "600"),
                        "&#a5b4bfAbnutzung 12 von 600 wieder auf 0"),
                new Zeile(SchmiedSatz.WARTE, 1L, Einsatz.von("sekunden", 42L),
                        "&#d9564dDer Schmied prueft noch deine letzte Zahlung.&#6e7a82 Versuch es in 42 Sek. wieder - und sieh vorher mit /mark verlauf (Mark) bzw. /mark muenzhaus verlauf (Goldmark) nach."),
                // Die Gravur [07.12.2026, E5] - der Text als Klartext: eine spitze Klammer
                // darin bleibt ein Zeichen.
                new Zeile(SchmiedSatz.KNOPF_GRAVIEREN, 1L, Einsatz.keine(),
                        "&#e3c57e[Gravieren]"),
                new Zeile(SchmiedSatz.KNOPF_GRAVUR_ENTFERNEN, 1L, Einsatz.von("preis", "300 Mark"),
                        "&#e3c57e[Gravur entfernen fuer 300 Mark]"),
                new Zeile(SchmiedSatz.GRAVUR_HILFE, 1L, Einsatz.von("liste", "white, gold (+300 Mark)").mit("preis", "1.000 Mark").mit("entfernen", "200 Mark").mit("laenge", 32L),
                        "&#a5b4bf/schmied gravur, Farbe, Text - dann dasselbe mit bestaetigen am Ende. Entfernen mit /schmied gravur entfernen.\n&#6e7a82Farben: white, gold (+300 Mark). Gravieren 1.000 Mark plus Aufpreis der Farbe, entfernen 200 Mark. Hoechstens 32 Zeichen: Buchstaben, Ziffern, Leerzeichen und - ' . ! ?"),
                new Zeile(SchmiedSatz.GRAVUR_ANGEBOT, 1L, Einsatz.von("art", "iron_sword").mit("farbe", "gold").mit("text", "<red>Klinge").mit("preis", "1.300 Mark"),
                        "&#e3c57eiron_sword gravieren mit \"<red>Klinge\" in gold fuer 1.300 Mark?\n&#6e7a82Bestaetigen: denselben Befehl mit bestaetigen am Ende - den Gegenstand in der Hand lassen."),
                new Zeile(SchmiedSatz.GRAVUR_ANGEBOT_ENTFERNEN, 1L, Einsatz.von("art", "iron_sword").mit("preis", "300 Mark"),
                        "&#e3c57eDie Gravur von iron_sword entfernen fuer 300 Mark?\n&#6e7a82Bestaetigen mit /schmied gravur entfernen bestaetigen - den Gegenstand in der Hand lassen."),
                new Zeile(SchmiedSatz.GRAVIERT, 1L, Einsatz.von("art", "iron_sword").mit("preis", "1.300 Mark"),
                        "&#73bf96iron_sword ist graviert.&#6e7a82 Bezahlt: 1.300 Mark."),
                new Zeile(SchmiedSatz.GRAVUR_ENTFERNT, 1L, Einsatz.von("art", "iron_sword").mit("preis", "300 Mark"),
                        "&#73bf96Die Gravur von iron_sword ist ab.&#6e7a82 Bezahlt: 300 Mark."),
                new Zeile(SchmiedSatz.GRAVUR_NICHT_GRAVIERBAR, 1L, Einsatz.von("art", "stone"),
                        "&#d9564dstone graviert der Schmied nicht - nur Werkzeug, Waffen und Ruestung."),
                new Zeile(SchmiedSatz.GRAVUR_FREMD, 1L, Einsatz.von("art", "iron_sword"),
                        "&#d9564diron_sword traegt schon eine Beschreibung - die graviert der Schmied nicht ueber."),
                new Zeile(SchmiedSatz.GRAVUR_UNGRAVIERT, 1L, Einsatz.von("art", "iron_sword"),
                        "&#d9564diron_sword traegt keine Gravur."),
                new Zeile(SchmiedSatz.GRAVUR_FARBE, 1L, Einsatz.von("farbe", "purple").mit("liste", "white, gold"),
                        "&#d9564dDie Farbe purple hat der Schmied nicht.&#6e7a82 Moeglich: white, gold."),
                new Zeile(SchmiedSatz.GRAVUR_ZU_LANG, 1L, Einsatz.von("laenge", 32L),
                        "&#d9564dDer Text ist zu lang - hoechstens 32 Zeichen."),
                new Zeile(SchmiedSatz.GRAVUR_ZEICHEN, 1L, Einsatz.keine(),
                        "&#d9564dDer Text enthaelt Zeichen, die der Schmied nicht graviert.&#6e7a82 Erlaubt sind Buchstaben, Ziffern, Leerzeichen und - ' . ! ?"),
                new Zeile(SchmiedSatz.GRAVUR_ZEILE, 1L, Einsatz.von("spieler", "Anna"),
                        "&#6e7a82Geschmiedet von Anna"),
                new Zeile(SchmiedSatz.TAFEL_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bSchmied - Preise"),
                new Zeile(SchmiedSatz.TAFEL_JE_PUNKT, 1L, Einsatz.von("jepunkt", "2 Mark").mit("mindest", "10 Mark"),
                        "&#a5b4bfReparatur: 2 Mark je Haltbarkeitspunkt, mindestens 10 Mark"),
                new Zeile(SchmiedSatz.TAFEL_AUFSCHLAG, 1L, Einsatz.von("muster", "netherite_*").mit("prozent", "150"),
                        "&#6e7a82netherite_*: 150 %"),
                new Zeile(SchmiedSatz.TAFEL_ZAEHLER, 1L, Einsatz.von("zaehler", "39"),
                        "&#a5b4bf\"Zu teuer\"-Zaehler zuruecksetzen: 39"),
                new Zeile(SchmiedSatz.TAFEL_FUSS, 1L, Einsatz.keine(),
                        "&#6e7a82Gegenstand in die Hand, Rechtsklick auf den Amboss"),
                // Die Verzierungen [07.12.2026, E4].
                new Zeile(SchmiedSatz.KNOPF_VERZIEREN, 1L, Einsatz.keine(),
                        "&#e3c57e[Verzieren]"),
                new Zeile(SchmiedSatz.KNOPF_ENTFERNEN, 1L, Einsatz.von("preis", "3.122 Mark"),
                        "&#e3c57e[Verzierung entfernen fuer 3.122 Mark]"),
                new Zeile(SchmiedSatz.ZU_WENIG_GOLDMARK, 1L, Einsatz.von("preis", "9 Goldmark"),
                        "&#d9564dFuer 9 Goldmark reicht deine Goldmark nicht.&#6e7a82 Goldmark gibt es im Muenzhaus."),
                new Zeile(SchmiedSatz.MUSTER_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bSchmied - Verzierungsmuster"),
                new Zeile(SchmiedSatz.MUSTER_FREI, 1L, Einsatz.von("muster", "dune"),
                        "&#73bf96  dune&#6e7a82 - frei"),
                new Zeile(SchmiedSatz.MUSTER_MARK, 1L, Einsatz.von("muster", "dune").mit("preis", "3.122 Mark"),
                        "&#a5b4bf  dune&#6e7a82 - freischalten fuer 3.122 Mark"),
                new Zeile(SchmiedSatz.MUSTER_GOLDMARK, 1L, Einsatz.von("muster", "vex").mit("preis", "9 Goldmark"),
                        "&#a5b4bf  vex&#6e7a82 - freischalten fuer 9 Goldmark"),
                new Zeile(SchmiedSatz.MUSTER_MITGLIED, 1L, Einsatz.von("muster", "eye"),
                        "&#a5b4bf  eye&#6e7a82 - nur fuer Mitglieder"),
                new Zeile(SchmiedSatz.MATERIALIEN, 1L, Einsatz.von("liste", "iron, diamond (+250 Mark)").mit("anwenden", "250 Mark").mit("entfernen", "100 Mark"),
                        "&#6e7a82Materialien: iron, diamond (+250 Mark). Anbringen 250 Mark plus Aufpreis des Materials und ein Stueck davon aus dem Inventar, entfernen 100 Mark.\n&#6e7a82/schmied muster freischalten, Muster - dann /schmied verzieren, Muster, Material."),
                new Zeile(SchmiedSatz.FREI_ANGEBOT_MARK, 1L, Einsatz.von("muster", "dune").mit("preis", "3.122 Mark"),
                        "&#e3c57eDas Muster dune freischalten fuer 3.122 Mark?\n&#6e7a82Bestaetigen mit /schmied muster freischalten dune bestaetigen."),
                new Zeile(SchmiedSatz.FREI_ANGEBOT_GOLDMARK, 1L, Einsatz.von("muster", "vex").mit("preis", "9 Goldmark"),
                        "&#e3c57eDas Muster vex freischalten fuer 9 Goldmark?\n&#6e7a82Bestaetigen mit /schmied muster freischalten vex bestaetigen."),
                new Zeile(SchmiedSatz.FREIGESCHALTET, 1L, Einsatz.von("muster", "dune"),
                        "&#73bf96Das Muster dune ist fuer dich freigeschaltet.&#6e7a82 Anbringen mit /schmied verzieren dune und dem Material."),
                new Zeile(SchmiedSatz.SCHON_FREI, 1L, Einsatz.von("muster", "dune"),
                        "&#e3c57eDas Muster dune ist fuer dich schon frei."),
                new Zeile(SchmiedSatz.MITGLIEDSMUSTER, 1L, Einsatz.von("muster", "eye"),
                        "&#e3c57eDas Muster eye gehoert zur Mitgliedschaft - Mitglieder bringen es ohne Freischalten an."),
                new Zeile(SchmiedSatz.FREI_OHNE_NAME, 1L, Einsatz.keine(),
                        "&#d9564dWelches Muster? Die Liste zeigt /schmied muster."),
                new Zeile(SchmiedSatz.UNBEKANNTES_MUSTER, 1L, Einsatz.von("muster", "dune"),
                        "&#d9564dEin Muster dune kennt der Schmied nicht.&#6e7a82 Die Liste zeigt /schmied muster."),
                new Zeile(SchmiedSatz.UNBEKANNTES_MATERIAL, 1L, Einsatz.von("material", "kohle"),
                        "&#d9564dMit kohle verziert der Schmied nicht.&#6e7a82 Die Materialien zeigt /schmied muster."),
                new Zeile(SchmiedSatz.NUR_MITGLIED, 1L, Einsatz.von("muster", "eye"),
                        "&#d9564dDas Muster eye bringt der Schmied nur fuer Mitglieder an."),
                new Zeile(SchmiedSatz.NICHT_FREI, 1L, Einsatz.von("muster", "dune"),
                        "&#d9564dDas Muster dune hast du noch nicht freigeschaltet.&#6e7a82 Mit /schmied muster freischalten dune."),
                new Zeile(SchmiedSatz.KEINE_RUESTUNG, 1L, Einsatz.von("art", "diamond_pickaxe"),
                        "&#d9564ddiamond_pickaxe laesst sich nicht verzieren - nur Ruestung."),
                new Zeile(SchmiedSatz.SCHON_SO, 1L, Einsatz.von("art", "iron_helmet"),
                        "&#e3c57eiron_helmet traegt genau diese Verzierung schon."),
                new Zeile(SchmiedSatz.UNVERZIERT, 1L, Einsatz.von("art", "iron_helmet"),
                        "&#d9564diron_helmet traegt keine Verzierung."),
                new Zeile(SchmiedSatz.KEIN_MATERIAL, 1L, Einsatz.von("gegenstand", "diamond"),
                        "&#d9564dDafuer braucht der Schmied ein Stueck diamond aus deinem Inventar."),
                new Zeile(SchmiedSatz.OHNE_MATERIAL, 1L, Einsatz.keine(),
                        "&#d9564dMit welchem Material? Zum Beispiel /schmied verzieren dune iron."),
                new Zeile(SchmiedSatz.VERZIEREN_HILFE, 1L, Einsatz.keine(),
                        "&#a5b4bf/schmied verzieren, Muster, Material - oder /schmied verzieren entfernen.&#6e7a82 Die Liste zeigt /schmied muster."),
                new Zeile(SchmiedSatz.ANGEBOT_VERZIEREN, 1L, Einsatz.von("art", "iron_helmet").mit("muster", "dune").mit("material", "diamond").mit("gegenstand", "diamond").mit("preis", "3.122 Mark"),
                        "&#e3c57eiron_helmet mit dune in diamond verzieren fuer 3.122 Mark und ein Stueck diamond?\n&#6e7a82Bestaetigen mit /schmied verzieren dune diamond bestaetigen - die Ruestung in der Hand lassen."),
                new Zeile(SchmiedSatz.ANGEBOT_ENTFERNEN, 1L, Einsatz.von("art", "iron_helmet").mit("preis", "3.122 Mark"),
                        "&#e3c57eDie Verzierung von iron_helmet entfernen fuer 3.122 Mark?\n&#6e7a82Bestaetigen mit /schmied verzieren entfernen bestaetigen - die Ruestung in der Hand lassen."),
                new Zeile(SchmiedSatz.VERZIERT, 1L, Einsatz.von("art", "iron_helmet").mit("muster", "dune").mit("material", "diamond").mit("preis", "3.122 Mark"),
                        "&#73bf96iron_helmet traegt jetzt dune in diamond.&#6e7a82 Bezahlt: 3.122 Mark."),
                new Zeile(SchmiedSatz.ENTFERNT, 1L, Einsatz.von("art", "iron_helmet").mit("preis", "3.122 Mark"),
                        "&#73bf96Die Verzierung von iron_helmet ist ab.&#6e7a82 Bezahlt: 3.122 Mark."),
                // Die Schmied-Figuren und ihr Menue [07.12.2026, O1].
                new Zeile(SchmiedSatz.VERWEIS, 1L, Einsatz.von("art", "elytra").mit("name", "Ruestungsschmied Gerhard"),
                        "&#a5b4bfelytra repariert hier &#c6a15bRuestungsschmied Gerhard&#a5b4bf - geh zu ihm."),
                new Zeile(SchmiedSatz.NIEMAND, 1L, Einsatz.von("art", "stick"),
                        "&#a5b4bfstick repariert hier niemand."),
                new Zeile(SchmiedSatz.MENUE_TITEL, 1L, Einsatz.von("name", "Waffenschmied Heinrich"),
                        "&#c6a15bWaffenschmied Heinrich"),
                new Zeile(SchmiedSatz.MENUE_STUECK_NAME, 1L, Einsatz.von("art", "diamond_sword"),
                        "&#c6a15bdiamond_sword"),
                new Zeile(SchmiedSatz.MENUE_STUECK_ERKLAERUNG, 1L, Einsatz.von("schaden", 300).mit("hoechst", 1561).mit("zaehler", 4),
                        "&#a5b4bfSchaden 300 von 1.561, Zaehler 4"),
                new Zeile(SchmiedSatz.MENUE_LEER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bNimm ein Stueck in die Hand"),
                new Zeile(SchmiedSatz.MENUE_LEER_ERKLAERUNG, 1L, Einsatz.von("arten", "*_sword, bow"),
                        "&#6e7a82Ich repariere: *_sword, bow"),
                new Zeile(SchmiedSatz.MENUE_REPARIEREN_NAME, 1L, Einsatz.von("preis", "600 Mark"),
                        "&#73bf96Reparieren - 600 Mark"),
                new Zeile(SchmiedSatz.MENUE_REPARIEREN_ERKLAERUNG, 1L, Einsatz.von("preis", "600 Mark"),
                        "&#a5b4bfHaltbarkeit wieder voll, fuer 600 Mark"),
                new Zeile(SchmiedSatz.MENUE_REPARIEREN_NICHT, 1L, Einsatz.keine(),
                        "&#6e7a82Reparieren geht nicht"),
                new Zeile(SchmiedSatz.MENUE_ZAEHLER_NAME, 1L, Einsatz.von("preis", "5.000 Mark").mit("zaehler", 4),
                        "&#73bf96Zaehler 4 zuruecksetzen - 5.000 Mark"),
                new Zeile(SchmiedSatz.MENUE_ZAEHLER_ERKLAERUNG, 1L, Einsatz.von("preis", "5.000 Mark"),
                        "&#a5b4bfDer Amboss-Zaehler (Zu teuer) auf 0, fuer 5.000 Mark"),
                new Zeile(SchmiedSatz.MENUE_ZAEHLER_NICHT, 1L, Einsatz.keine(),
                        "&#6e7a82Zaehler zuruecksetzen geht nicht"),
                new Zeile(SchmiedSatz.MENUE_NICHT_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Klick: der Schmied sagt dir, warum"),
                new Zeile(SchmiedSatz.MENUE_VERWEIS_NAME, 1L, Einsatz.von("name", "Ruestungsschmied Gerhard"),
                        "&#d9564dDas repariert Ruestungsschmied Gerhard"),
                new Zeile(SchmiedSatz.MENUE_NIEMAND_NAME, 1L, Einsatz.keine(),
                        "&#d9564dDas repariert hier niemand"),
                new Zeile(SchmiedSatz.MENUE_VERWEIS_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Geh zu ihm in den Schmiedehof"),
                new Zeile(SchmiedSatz.MENUE_GRAVIEREN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bGravieren"),
                new Zeile(SchmiedSatz.MENUE_GRAVIEREN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfFarbe waehlen, Text eingeben, Vorschau ansehen"),
                new Zeile(SchmiedSatz.MENUE_GRAVUR_WEG_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bGravur entfernen"),
                new Zeile(SchmiedSatz.MENUE_GRAVUR_WEG_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfName und Zeile kommen ab - mit Bestaetigung"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bVerzierungen"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfMuster freischalten und Ruestung verzieren"),
                new Zeile(SchmiedSatz.MENUE_ZIER_WEG_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bVerzierung entfernen"),
                new Zeile(SchmiedSatz.MENUE_ZIER_WEG_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDas Muster kommt ab - mit Bestaetigung"),
                // GRAVUR UND VERZIERUNGEN IM MENUE [07.12.2026, O1b].
                new Zeile(SchmiedSatz.MENUE_ZURUECK_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bZurueck"),
                new Zeile(SchmiedSatz.MENUE_ZURUECK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Zur ersten Seite des Schmieds"),
                new Zeile(SchmiedSatz.MENUE_FARBE_NAME, 1L, Einsatz.von("farbe", "gold"),
                        "&#c6a15bgold"),
                new Zeile(SchmiedSatz.MENUE_FARBE_ERKLAERUNG, 1L, Einsatz.von("preis", "1.750 Mark"),
                        "&#a5b4bfGravieren in dieser Farbe: 1.750 Mark"),
                new Zeile(SchmiedSatz.MENUE_GRAVUR_TITEL, 1L, Einsatz.von("farbe", "gold"),
                        "&#c6a15bGravur (gold)"),
                new Zeile(SchmiedSatz.MENUE_GRAVUR_FELD, 1L, Einsatz.von("laenge", "32"),
                        "&#a5b4bfDein Text, hoechstens 32 Zeichen"),
                new Zeile(SchmiedSatz.MENUE_GRAVUR_VORSCHAU, 1L, Einsatz.von("text", "Die Klinge"),
                        "&#c6a15bDie Klinge"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_FREI_NAME, 1L, Einsatz.von("muster", "coast"),
                        "&#73bf96coast"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_FREI_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfFreigeschaltet - Klick: Material waehlen"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_MITGLIED_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfFuer Mitglieder frei - Klick: Material waehlen"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_KAUF_NAME, 1L, Einsatz.von("muster", "wild"),
                        "&#c6a15bwild"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_KAUF_ERKLAERUNG, 1L, Einsatz.von("preis", "6 Goldmark"),
                        "&#a5b4bfFreischalten fuer 6 Goldmark"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_GESPERRT_NAME, 1L, Einsatz.von("muster", "eye"),
                        "&#6e7a82eye"),
                new Zeile(SchmiedSatz.MENUE_MUSTER_GESPERRT_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Nur fuer Mitglieder"),
                new Zeile(SchmiedSatz.MENUE_BLAETTERN_ZURUECK, 1L, Einsatz.keine(),
                        "&#c6a15bVorige Seite"),
                new Zeile(SchmiedSatz.MENUE_BLAETTERN_VOR, 1L, Einsatz.keine(),
                        "&#c6a15bNaechste Seite"),
                new Zeile(SchmiedSatz.MENUE_BLAETTERN_ERKLAERUNG, 1L, Einsatz.von("seite", "1").mit("seiten", "2"),
                        "&#6e7a82Seite 1 von 2"),
                new Zeile(SchmiedSatz.MENUE_MATERIAL_NAME, 1L, Einsatz.von("material", "iron"),
                        "&#c6a15biron"),
                new Zeile(SchmiedSatz.MENUE_MATERIAL_ERKLAERUNG, 1L, Einsatz.von("anzahl", "3").mit("aufpreis", "0 Mark"),
                        "&#a5b4bfDabei: 3, Aufpreis 0 Mark"),
                new Zeile(SchmiedSatz.MENUE_KEIN_MATERIAL_NAME, 1L, Einsatz.keine(),
                        "&#d9564dKein Material dabei"),
                new Zeile(SchmiedSatz.MENUE_KEIN_MATERIAL_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Ein Stueck des Materials muss im Rucksack liegen"),
                new Zeile(SchmiedSatz.MENUE_ZU_DEN_MUSTERN, 1L, Einsatz.keine(),
                        "&#c6a15bZu den Mustern"),
                new Zeile(SchmiedSatz.MENUE_ZU_DEN_MUSTERN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Ein anderes Muster waehlen"),
                new Zeile(SchmiedSatz.MENUE_ZIER_VORSCHAU_NAME, 1L, Einsatz.von("art", "iron_helmet"),
                        "&#c6a15biron_helmet"),
                new Zeile(SchmiedSatz.MENUE_ZIER_VORSCHAU_ERKLAERUNG, 1L, Einsatz.von("muster", "coast").mit("material", "iron"),
                        "&#a5b4bfMuster coast, Material iron"),
                new Zeile(SchmiedSatz.MENUE_FREI_VORSCHAU_NAME, 1L, Einsatz.von("muster", "wild"),
                        "&#c6a15bMuster wild freischalten"),
                new Zeile(SchmiedSatz.MENUE_FREI_VORSCHAU_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDanach verzierst du jederzeit - nur die Gebuehr je Stueck"),
                new Zeile(MenueSatz.EINGABE_WEITER, 1L, Einsatz.keine(),
                        "&#73bf96Weiter"),
                new Zeile(MenueSatz.EINGABE_ABBRECHEN, 1L, Einsatz.keine(),
                        "&#d9564dAbbrechen"),
                new Zeile(MenueSatz.EINGABE_ZU_LANG, 1L, Einsatz.von("laenge", "32"),
                        "&#d9564dZu lang - hoechstens 32 Zeichen."),
                new Zeile(MenueSatz.EINGABE_ZEICHEN, 1L, Einsatz.keine(),
                        "&#d9564dErlaubt sind Buchstaben, Ziffern, Leerzeichen und - ' . ! ?"),

                // DIE FUNDSTUECKE [05.12.2026]: die Fundmeldung und /funde.
                new Zeile(FundSatz.GEFUNDEN, 1L,
                        Einsatz.von("titel", "Ein Ei im Brunnen").mit("stufe", "leicht")
                                .mit("gefunden", 3L).mit("alle", 25L),
                        "&#73bf96Fundstueck entdeckt: &#edf1f3Ein Ei im Brunnen&#6e7a82 (leicht"
                                + ", 3 von 25)"),
                new Zeile(FundSatz.BELOHNUNG, 1L,
                        Einsatz.von("betrag", "250 Mark"),
                        "&#a5b4bf  Belohnung: &#c6a15b250 Mark"),
                new Zeile(FundSatz.FREIGESCHALTET, 1L,
                        Einsatz.von("name", "Spurensucher").mit("posten", "titel-spurensucher"),
                        "&#a5b4bf  Freigeschaltet: &#edf1f3Spurensucher&#a5b4bf - anlegen mit /"
                                + "mark muenzhaus tragen titel-spurensucher"),
                new Zeile(FundSatz.ALLE_GEFUNDEN, 1L,
                        Einsatz.von("alle", 25L),
                        "&#73bf96Du hast alle 25 Fundstuecke von Altfurt gefunden!"),
                new Zeile(FundSatz.SCHON_GEFUNDEN, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Dieses Fundstueck hast du schon."),
                new Zeile(FundSatz.GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas Fundbuch hat gerade nicht geantwortet - versuch es gleich "
                                + "noch einmal. Ob der Fund eingetragen ist, zeigt /funde."),
                new Zeile(FundSatz.KOPF, 1L,
                        Einsatz.von("gefunden", 3L).mit("alle", 25L),
                        "&#c6a15bDeine Fundstuecke&#6e7a82 - 3 von 25 gefunden"),
                new Zeile(FundSatz.ZEILE, 1L,
                        Einsatz.von("was", "leicht").mit("gefunden", 2L).mit("alle", 10L),
                        "&#a5b4bf  leicht: 2 von 10"),
                new Zeile(FundSatz.FUSS, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Wo sie liegen, verraet hier niemand - halte in Altfurt die Aug"
                                + "en offen."),
                new Zeile(FundSatz.KEINE, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfIn Altfurt ist noch kein Fundstueck versteckt."),
                new Zeile(FundSatz.KEINE_KONSOLE, 1L,
                        Einsatz.keine(),
                        "&#a5b4bf/funde zeigt die eigenen Fundstuecke eines Spielers - auf der "
                                + "Konsole gibt es keine. Die Liste aller: /funde liste"),
                new Zeile(FundSatz.NICHT_LESBAR, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas Fundbuch hat gerade nicht geantwortet - versuch es gleich "
                                + "noch einmal."),
                new Zeile(FundSatz.LISTE_KOPF, 1L,
                        Einsatz.von("alle", 25L),
                        "&#c6a15bAlle Fundstuecke&#6e7a82 (25)"),
                new Zeile(FundSatz.LISTE_ZEILE, 1L,
                        Einsatz.von("name", "brunnenei").mit("titel", "Ein Ei im Brunnen")
                                .mit("art", "Klick").mit("stufe", "leicht").mit("bereich", "Stadt")
                                .mit("ort", "23 -57 0").mit("status", "offen"),
                        "&#a5b4bf  &#edf1f3brunnenei&#a5b4bf Ein Ei im Brunnen &#6e7a82- Klick,"
                                + " leicht, Stadt - 23 -57 0 - offen"),
                new Zeile(FundSatz.LISTE_ZEILE_KONSOLE, 1L,
                        Einsatz.von("name", "brunnenei").mit("titel", "Ein Ei im Brunnen")
                                .mit("art", "Klick").mit("stufe", "leicht").mit("bereich", "Stadt")
                                .mit("ort", "23 -57 0"),
                        "&#a5b4bf  &#edf1f3brunnenei&#a5b4bf Ein Ei im Brunnen &#6e7a82- Klick,"
                                + " leicht, Stadt - 23 -57 0"),
                new Zeile(FundSatz.ZURUECKSETZEN_WER, 1L,
                        Einsatz.keine(),
                        "&#e3c57eWessen Fundstuecke? Hinter /funde zuruecksetzen gehoert der Na"
                                + "me des Spielers."),
                new Zeile(FundSatz.ZURUECKSETZEN_UNBEKANNT, 1L,
                        Einsatz.von("spieler", "Bert"),
                        "&#d9564dEinen Spieler Bert kennt dieser Server nicht."),
                new Zeile(FundSatz.ZURUECKSETZEN_NICHTS, 1L,
                        Einsatz.von("spieler", "Bert"),
                        "&#a5b4bfBert hat noch kein Fundstueck gefunden - es gibt nichts zuruec"
                                + "kzusetzen."),
                new Zeile(FundSatz.ZURUECKGESETZT, 1L,
                        Einsatz.von("spieler", "Bert").mit("anzahl", 4L),
                        "&#73bf96Die Fundstuecke von Bert sind zurueckgesetzt (4 Eintraege).\n&"
                                + "#e3c57eFindet er sie wieder, gibt es die Belohnung erneut - Kosmetik, "
                                + "die er schon hat, bleibt."),
                // DIE RENNEN [05.12.2026]: Zeitfahren, Bestzeiten, Wochenbester und das
                // geplante Bootsrennen.
                new Zeile(RennSatz.UEBERSICHT_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie Rennen von Altfurt"),
                new Zeile(RennSatz.UEBERSICHT_ZEILE, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("name", "turm")
                                .mit("art", "Jump and Run").mit("zeit", "1:00,23"),
                        "&#a5b4bf  &#edf1f3Gauklerturm&#a5b4bf &#6e7a82(Jump and Run, /rennen s"
                                + "tart turm)&#a5b4bf - deine Bestzeit: 1:00,23"),
                new Zeile(RennSatz.UEBERSICHT_ZEILE_OHNE, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("name", "turm")
                                .mit("art", "Jump and Run"),
                        "&#a5b4bf  &#edf1f3Gauklerturm&#a5b4bf &#6e7a82(Jump and Run, /rennen s"
                                + "tart turm) - noch keine Zeit"),
                new Zeile(RennSatz.UEBERSICHT_REGATTA, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("wann", "05.12. 19:00")
                                .mit("ab", "05.12. 18:30").mit("startgeld", "250 Mark"),
                        "&#e3c57eNaechstes Bootsrennen auf Gauklerturm: 05.12. 19:00 - Anmeldun"
                                + "g ab 05.12. 18:30 mit /rennen anmelden, Startgeld 250 Mark"),
                new Zeile(RennSatz.UEBERSICHT_FUSS, 1L, Einsatz.keine(),
                        "&#6e7a82Bestzeiten: /rennen bestzeiten und der Name der Strecke. Abbre"
                                + "chen: /rennen stop. Nach dem Ziel: /rennen nochmal oder /rennen zur"
                                + "ueck"),
                new Zeile(RennSatz.KEINE, 1L, Einsatz.keine(),
                        "&#a5b4bfIn Altfurt gibt es noch keine Rennstrecke."),
                new Zeile(RennSatz.UNBEKANNT, 1L, Einsatz.von("name", "turm"),
                        "&#d9564dEine Strecke turm gibt es nicht. Alle Strecken zeigt /rennen."),
                new Zeile(RennSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dFahren und anmelden kann ein Spieler. Von der Konsole geht das"
                                + " nicht."),
                new Zeile(RennSatz.NICHT_LESBAR, 1L, Einsatz.keine(),
                        "&#d9564dDie Rennleitung hat gerade nicht geantwortet - versuch es glei"
                                + "ch noch einmal."),
                new Zeile(RennSatz.START_WER, 1L, Einsatz.keine(),
                        "&#e3c57eWelche Strecke? Hinter /rennen start gehoert ihr Name - alle z"
                                + "eigt /rennen."),
                new Zeile(RennSatz.NICHT_IM_START, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dGestartet wird am Start von Gauklerturm - geh dorthin und vers"
                                + "uch es dort."),
                new Zeile(RennSatz.SCHON_UNTERWEGS, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dDu bist schon auf Gauklerturm unterwegs. Aufhoeren: /rennen st"
                                + "op"),
                new Zeile(RennSatz.KEIN_PLATZ, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dAuf Gauklerturm ist gerade kein Liegeplatz frei - versuch es g"
                                + "leich noch einmal."),
                new Zeile(RennSatz.REGATTA_BELEGT, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#e3c57eAuf Gauklerturm beginnt gleich ein Bootsrennen - Zeitfahren ge"
                                + "ht erst danach wieder."),
                new Zeile(RennSatz.START_FLIEGEN, 1L, Einsatz.keine(),
                        "&#d9564dZum Start stehst du auf eigenen Fuessen - nicht fliegend, nich"
                                + "t gleitend und nicht auf einem Reittier."),
                new Zeile(RennSatz.WELT_FEHLT, 1L, Einsatz.keine(),
                        "&#d9564dDie Welt der Rennen ist gerade nicht geladen."),
                new Zeile(RennSatz.BEREIT_BOOT, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("tore", 8L),
                        "&#73bf96Gauklerturm: Dein Boot liegt bereit. &#a5b4bfDie Zeit laeuft, "
                                + "sobald du den Anleger verlaesst - 8 Tore in ihrer Reihenfolge, dann in"
                                + "s Ziel. Wer aussteigt, hat aufgegeben."),
                new Zeile(RennSatz.BEREIT_LAUF, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("tore", 8L),
                        "&#73bf96Gauklerturm: Bereit! &#a5b4bfDie Zeit laeuft, sobald du den St"
                                + "art verlaesst - 8 Kontrollpunkte, dann ins Ziel. Wer faellt, macht am "
                                + "letzten Kontrollpunkt weiter."),
                new Zeile(RennSatz.BEREIT_PFERD, 1L,
                        Einsatz.von("titel", "Koppel").mit("tore", 6L),
                        "&#73bf96Koppel: Dein Leihpferd steht bereit. &#a5b4bfDie Zeit laeuft, "
                                + "sobald du den Start verlaesst - 6 Tore in ihrer Reihenfolge, dann ins"
                                + " Ziel. Wer absteigt, hat aufgegeben, und das Pferd geht zurueck in de"
                                + "n Stall."),
                new Zeile(RennSatz.BEREIT_FLUG, 1L,
                        Einsatz.von("titel", "Ringflug").mit("tore", 10L).mit("schuebe", 3L),
                        "&#73bf96Ringflug: Die Leih-Elytra sitzt. &#a5b4bfSpring ab und gleite "
                                + "- die Zeit laeuft ab dem Start. 10 Ringe in ihrer Reihenfolge, dann a"
                                + "uf die Landewiese. F = Schub, noch 3. Aufwinde (Wolken) tragen dich h"
                                + "och, Schubringe beschleunigen. Wer vorher landet, gleitet ab dem letz"
                                + "ten Ring weiter - die Zeit laeuft."),
                new Zeile(RennSatz.BEREIT_SCHIESSEN, 1L,
                        Einsatz.von("titel", "Schiessstand").mit("tore", 9L),
                        "&#73bf96Schiessstand: Leihbogen und Pfeil sind bei dir. &#a5b4bfNach d"
                                + "em Countdown laeuft die Zeit - triff alle 9 Scheiben, in beliebiger R"
                                + "eihenfolge. Wer den Stand verlaesst, hoert auf."),
                new Zeile(RennSatz.START_SPIELMODUS, 1L, Einsatz.keine(),
                        "&#d9564dGeliehen wird nur im Ueberlebens- oder Abenteuermodus."),
                new Zeile(RennSatz.START_BRUSTPLATZ, 1L, Einsatz.keine(),
                        "&#d9564dLeg erst deinen Brustpanzer ab - die Leih-Elytra braucht einen"
                                + " leeren Brustplatz."),
                new Zeile(RennSatz.START_RUCKSACK, 1L, Einsatz.keine(),
                        "&#d9564dFuer Leihbogen und Pfeil brauchst du zwei freie Plaetze im Ruc"
                                + "ksack."),
                new Zeile(RennSatz.HINWEIS_START, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("name", "turm"),
                        "&#6e7a82Gauklerturm - starten mit /rennen start turm"),
                // Training oder Wertungslauf [07.12.2026, B4].
                new Zeile(RennSatz.START_WAHL, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#a5b4bfGauklerturm: Training (gratis, zaehlt nicht) oder Wertungslauf"
                                + " (zaehlt fuer Bestenliste und Wochenbesten)?"),
                new Zeile(RennSatz.WAHL_TRAINING, 1L, Einsatz.keine(), "&#e3c57e[Training]"),
                new Zeile(RennSatz.WAHL_WERTUNG, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#e3c57e[Wertungslauf - 100 Mark]"),
                new Zeile(RennSatz.START_TRAINING, 1L, Einsatz.keine(),
                        "&#6e7a82Trainingslauf - zaehlt nicht fuer Bestenliste und Wochenbesten."),
                new Zeile(RennSatz.START_WERTUNG, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#6e7a82Wertungslauf - Startgeld &#c6a15b100 Mark&#6e7a82 bezahlt."),
                new Zeile(RennSatz.START_ZU_WENIG, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#d9564dEin Wertungslauf kostet &#c6a15b100 Mark&#d9564d - so viel hast"
                                + " du nicht. Training ist gratis."),
                new Zeile(RennSatz.START_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Startgeld liess sich gerade nicht abbuchen - der Lauf beginn"
                                + "t nicht."),
                new Zeile(RennSatz.START_ERSTATTET, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#d9564dDer Lauf konnte nicht beginnen - dein Startgeld von &#c6a15b100"
                                + " Mark&#d9564d ist zurueck."),
                new Zeile(RennSatz.START_NICHT_BEGONNEN, 1L, Einsatz.keine(),
                        "&#d9564dDer Lauf konnte nicht beginnen - versuch es gleich noch einmal."),
                new Zeile(RennSatz.ERSTATTUNG_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDein Startgeld liess sich gerade nicht zurueckbuchen - die Leitu"
                                + "ng ist informiert."),
                new Zeile(RennSatz.LAUF_ERSTATTET, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#e3c57eDein Wertungslauf wurde vom Server beendet - das Startgeld von "
                                + "&#c6a15b100 Mark&#e3c57e ist zurueck."),
                new Zeile(RennSatz.ZIEL_TRAINING, 1L, Einsatz.keine(),
                        "&#6e7a82  Trainingslauf - nicht gewertet."),
                new Zeile(RennSatz.HANDBALKEN_BEREIT, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#e3c57eGauklerturm - die Zeit laeuft ab dem Start"),
                new Zeile(RennSatz.HANDBALKEN_BOOT, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("zeit", "1:00,23").mit("tor", 3L)
                                .mit("tore", 8L),
                        "&#edf1f31:00,23 &#6e7a82Gauklerturm - Tor 3 von 8"),
                new Zeile(RennSatz.HANDBALKEN_LAUF, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("zeit", "1:00,23").mit("tor", 3L)
                                .mit("tore", 8L).mit("abschnitt", 2L),
                        "&#edf1f31:00,23 &#6e7a82Gauklerturm - Abschnitt 2, Kontrollpunkt 3 von"
                                + " 8"),
                new Zeile(RennSatz.HANDBALKEN_FLUG, 1L,
                        Einsatz.von("titel", "Ringflug").mit("zeit", "1:00,23").mit("tor", 3L)
                                .mit("tore", 10L).mit("schuebe", 2L),
                        "&#edf1f31:00,23 &#6e7a82Ringflug - Ring 3 von 10 - F-Schub: 2"),
                new Zeile(RennSatz.HANDBALKEN_FLUG_ZURUECK, 1L, Einsatz.von("schuebe", 2L),
                        "&#d9564dGelandet - weiter ab dem letzten Ring, F-Schub: 2, die Zeit la"
                                + "euft"),
                new Zeile(RennSatz.HANDBALKEN_FLUG_NEU, 1L, Einsatz.keine(),
                        "&#d9564dGelandet - zurueck zum Start, der Flug beginnt neu"),
                new Zeile(RennSatz.HANDBALKEN_SCHUB, 1L, Einsatz.von("schuebe", 2L),
                        "&#73bf96Schub! Noch 2"),
                new Zeile(RennSatz.HANDBALKEN_SCHUB_LEER, 1L, Einsatz.keine(),
                        "&#d9564dKein Schub mehr in diesem Flug"),
                new Zeile(RennSatz.RUECKWEG_NOCHMAL, 1L, Einsatz.keine(),
                        "&#e3c57e[Nochmal]"),
                new Zeile(RennSatz.RUECKWEG_NOCHMAL_WERTUNG, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#e3c57e[Nochmal - 100 Mark]"),
                new Zeile(RennSatz.RUECKWEG_ZURUECK, 1L, Einsatz.keine(),
                        "&#e3c57e[Zurueck zum Start]"),
                new Zeile(RennSatz.RUECKWEG_KEINER, 1L, Einsatz.keine(),
                        "&#e3c57eNochmal und Zurueck gehen nur eine Weile nach dem Ziel einer St"
                                + "recke - starten kannst du jederzeit am Start mit /rennen start."),
                new Zeile(RennSatz.RUECKWEG_DA, 1L,
                        Einsatz.von("titel", "Ringflug").mit("name", "ringflug"),
                        "&#a5b4bfAm Start von &#edf1f3Ringflug&#a5b4bf - nochmal mit /rennen sta"
                                + "rt ringflug"),
                new Zeile(RennSatz.HANDBALKEN_SCHIESSEN, 1L,
                        Einsatz.von("titel", "Schiessstand").mit("zeit", "0:12,50").mit("tor", 4L)
                                .mit("tore", 9L),
                        "&#edf1f30:12,50 &#6e7a82Schiessstand - Scheibe 4 von 9 getroffen"),
                new Zeile(RennSatz.HANDBALKEN_ZURUECK, 1L, Einsatz.keine(),
                        "&#d9564dAbgestuerzt - weiter am letzten Kontrollpunkt"),
                new Zeile(RennSatz.BEREIT_IRRGARTEN, 1L, Einsatz.von("titel", "Heckenlabyrinth"),
                        "&#73bf96Heckenlabyrinth: Bereit! &#a5b4bfDie Zeit laeuft, sobald du durch den Torbogen gehst - finde den Weg zum Mittelplatz."),
                new Zeile(RennSatz.BEREIT_KLAPP, 1L,
                        Einsatz.von("titel", "Schiessstand").mit("tore", 5L).mit("fenster", 3L).mit("strafe", 2L),
                        "&#73bf96Schiessstand: Leihbogen und Pfeil sind bei dir. &#a5b4bfNach dem Countdown leuchtet immer eine der 5 Scheiben 3 Sekunden lang auf - nur sie zaehlt. Daneben oder eine dunkle Scheibe kostet 2 Strafsekunden."),
                new Zeile(RennSatz.HANDBALKEN_KLAPP, 1L,
                        Einsatz.von("titel", "Schiessstand").mit("zeit", "0:12,50").mit("tor", 4L)
                                .mit("tore", 9L).mit("strafe", 2L),
                        "&#edf1f30:12,50 &#6e7a82Schiessstand - Scheibe 4 von 9, nur die leuchtende zaehlt (Strafe 2 s)"),
                new Zeile(RennSatz.HANDBALKEN_STRAFE, 1L, Einsatz.von("sekunden", 2L),
                        "&#d9564dDaneben - 2 Strafsekunden"),
                new Zeile(RennSatz.HANDBALKEN_IRRGARTEN, 1L,
                        Einsatz.von("titel", "Heckenlabyrinth").mit("zeit", "0:42,10"),
                        "&#edf1f30:42,10 &#6e7a82Heckenlabyrinth - finde den Weg zur Mitte"),
                new Zeile(RennSatz.TAFEL_KOPF, 1L, Einsatz.von("titel", "Ringflug"),
                        "&#c6a15bRingflug"),
                new Zeile(RennSatz.TAFEL_WOCHE, 1L, Einsatz.keine(),
                        "&#6e7a82Wochenbeste"),
                new Zeile(RennSatz.TAFEL_ZEILE, 1L,
                        Einsatz.von("platz", 1L).mit("name", "Anna").mit("zeit", "1:02,30"),
                        "&#a5b4bf1. Anna - 1:02,30"),
                new Zeile(RennSatz.TAFEL_LEER, 1L, Einsatz.keine(),
                        "&#6e7a82Diese Woche noch niemand im Ziel"),
                new Zeile(RennSatz.TAFEL_REKORD, 1L,
                        Einsatz.von("name", "Anna").mit("zeit", "0:59,00"),
                        "&#edf1f3Rekord: Anna - 0:59,00"),
                new Zeile(RennSatz.TAFEL_KEIN_REKORD, 1L, Einsatz.keine(),
                        "&#6e7a82Noch kein Rekord"),
                new Zeile(WacheSatz.FRIEDEN_GESPERRT, 1L, Einsatz.keine(),
                        "&#e3c57eHier im Stadtfrieden nicht moeglich"),
                new Zeile(WacheSatz.WERKSTATT_REPARATUR, 1L, Einsatz.keine(),
                        "&#e3c57eReparieren kann hier nur der Schmied in Altfurt"),
                new Zeile(WacheSatz.WERKSTATT_MENDING, 1L, Einsatz.keine(),
                        "&#e3c57eMending wirkt hier nicht - der Schmied in Altfurt repariert"),
                new Zeile(WacheSatz.WERKSTATT_VERZIERUNG, 1L, Einsatz.keine(),
                        "&#e3c57eVerzierungen bringt der Schmied in Altfurt an"),
                new Zeile(WacheSatz.WERKSTATT_GRAVUR, 1L, Einsatz.keine(),
                        "&#e3c57eEin graviertes Stueck behaelt seinen Namen - der Schmied"
                                + " nimmt die Gravur ab"),
                new Zeile(RennSatz.HANDBALKEN_ABSCHNITT, 1L, Einsatz.von("abschnitt", 2L),
                        "&#73bf96Abschnitt 2 erreicht!"),
                new Zeile(RennSatz.ZIEL, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("zeit", "1:00,23"),
                        "&#73bf96Im Ziel! &#edf1f3Gauklerturm&#a5b4bf in 1:00,23"),
                new Zeile(RennSatz.ZIEL_BESTZEIT, 1L, Einsatz.von("vorher", "1:05,00"),
                        "&#73bf96  Neue Bestzeit! &#6e7a82(vorher 1:05,00)"),
                new Zeile(RennSatz.ZIEL_KEINE_BESTZEIT, 1L, Einsatz.von("bestzeit", "0:58,10"),
                        "&#6e7a82  Deine Bestzeit bleibt 0:58,10."),
                new Zeile(RennSatz.ZIEL_PLATZ, 1L, Einsatz.von("platz", 2L).mit("fahrer", 17L),
                        "&#a5b4bf  Platz 2 von 17 auf der Bestenliste"),
                new Zeile(RennSatz.ZIEL_BELOHNUNG, 1L, Einsatz.von("betrag", "750 Mark"),
                        "&#a5b4bf  Erstes Ziel auf dieser Strecke: &#c6a15b750 Mark"),
                new Zeile(RennSatz.FREIGESCHALTET, 1L,
                        Einsatz.von("name", "Turmlaeufer").mit("posten", "titel-turmlaeufer"),
                        "&#a5b4bf  Freigeschaltet: &#edf1f3Turmlaeufer&#a5b4bf - anlegen mit /m"
                                + "ark muenzhaus tragen titel-turmlaeufer"),
                new Zeile(RennSatz.ZIEL_GESTOERT, 1L, Einsatz.von("zeit", "1:00,23"),
                        "&#d9564dIm Ziel in 1:00,23 - aber die Rennleitung hat nicht geantworte"
                                + "t, und die Zeit ist nicht eingetragen. Bezahlt wird nie doppelt."),
                new Zeile(RennSatz.ABBRUCH_BEFEHL, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#a5b4bfGauklerturm: abgebrochen."),
                new Zeile(RennSatz.ABBRUCH_AUSGESTIEGEN, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dGauklerturm: Du bist ausgestiegen - die Fahrt ist vorbei."),
                new Zeile(RennSatz.ABBRUCH_VERLASSEN, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dGauklerturm: Du hast die Strecke verlassen - der Lauf ist vorb"
                                + "ei."),
                new Zeile(RennSatz.ABBRUCH_ZEITLIMIT, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("minuten", 20L),
                        "&#d9564dGauklerturm: Nach 20 Minuten ist Schluss - der Lauf ist vorbei"
                                + "."),
                new Zeile(RennSatz.ABBRUCH_FLIEGEN, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dGauklerturm: Fliegen und Gleiten gilt nicht - der Lauf ist vor"
                                + "bei."),
                new Zeile(RennSatz.ABBRUCH_SCHWUNG, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#d9564dGauklerturm: Dreizack-Sog und Windladungen gelten nicht - der"
                                + " Lauf ist vorbei."),
                new Zeile(RennSatz.ABBRUCH_GELANDET, 1L, Einsatz.von("titel", "Ringflug"),
                        "&#d9564dRingflug: Gelandet, bevor du durch alle Ringe warst - der Flug"
                                + " ist vorbei."),
                new Zeile(RennSatz.ABBRUCH_STAND, 1L, Einsatz.von("titel", "Schiessstand"),
                        "&#d9564dSchiessstand: Du hast den Schuetzenstand verlassen - der Durch"
                                + "gang ist vorbei."),
                new Zeile(RennSatz.NICHTS_ABZUBRECHEN, 1L, Einsatz.keine(),
                        "&#e3c57eDu bist gerade auf keiner Strecke unterwegs."),
                new Zeile(RennSatz.BESTZEITEN_WER, 1L, Einsatz.keine(),
                        "&#e3c57eWelche Strecke? Hinter /rennen bestzeiten gehoert ihr Name - a"
                                + "lle zeigt /rennen."),
                new Zeile(RennSatz.BESTZEITEN_KOPF, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#c6a15bBestzeiten: Gauklerturm"),
                new Zeile(RennSatz.BESTZEITEN_ZEILE, 1L,
                        Einsatz.von("platz", 2L).mit("name", "Bert").mit("zeit", "1:00,23"),
                        "&#a5b4bf  2. Bert - 1:00,23"),
                new Zeile(RennSatz.BESTZEITEN_LEER, 1L, Einsatz.keine(),
                        "&#6e7a82  Noch ist niemand ins Ziel gekommen."),
                new Zeile(RennSatz.BESTZEITEN_EIGENE, 1L,
                        Einsatz.von("platz", 2L).mit("fahrer", 17L).mit("zeit", "1:00,23"),
                        "&#a5b4bfDu: Platz 2 von 17 mit 1:00,23"),
                new Zeile(RennSatz.BESTZEITEN_KEINE_EIGENE, 1L, Einsatz.keine(),
                        "&#6e7a82Du hast hier noch keine Zeit."),
                new Zeile(RennSatz.BESTZEITEN_WOCHE, 1L,
                        Einsatz.von("name", "Bert").mit("zeit", "1:00,23"),
                        "&#e3c57eDiese Woche vorn: Bert mit 1:00,23 - der Wochenbeste bekommt a"
                                + "m Montag einen Preis."),
                new Zeile(RennSatz.WOCHENBESTER, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("name", "Bert")
                                .mit("zeit", "1:00,23"),
                        "&#c6a15bWochenbester auf Gauklerturm: &#a5b4bfBert mit 1:00,23"),
                new Zeile(RennSatz.WOCHENBESTER_DU, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("zeit", "1:00,23")
                                .mit("betrag", "750 Mark"),
                        "&#73bf96Du warst diese Woche der Schnellste auf Gauklerturm (1:00,23):"
                                + " &#c6a15b750 Mark"),
                new Zeile(RennSatz.ANMELDEN_OK, 1L,
                        Einsatz.von("startgeld", "250 Mark").mit("topf", "500 Mark")
                                .mit("wann", "05.12. 19:00"),
                        "&#73bf96Du bist dabei - 250 Mark gezahlt. &#a5b4bfStart 05.12. 19:00, "
                                + "im Topf: &#c6a15b500 Mark&#a5b4bf. Die Liegeplaetze werden ausgelost."
                                + " Sei dann online - wer fehlt, dessen Startgeld bleibt im Topf."),
                new Zeile(RennSatz.ANMELDEN_SCHON, 1L, Einsatz.von("wann", "05.12. 19:00"),
                        "&#e3c57eDu bist schon angemeldet - Start 05.12. 19:00."),
                new Zeile(RennSatz.ANMELDEN_GESCHLOSSEN, 1L,
                        Einsatz.von("wann", "05.12. 19:00").mit("ab", "05.12. 18:30"),
                        "&#e3c57eDie Anmeldung ist gerade nicht offen. Naechstes Bootsrennen 05"
                                + ".12. 19:00, Anmeldung ab 05.12. 18:30."),
                new Zeile(RennSatz.ANMELDEN_KEINES, 1L, Einsatz.keine(),
                        "&#e3c57eGerade ist kein Bootsrennen geplant."),
                new Zeile(RennSatz.ANMELDEN_VOLL, 1L, Einsatz.von("plaetze", 8L),
                        "&#e3c57eAlle 8 Boote sind vergeben - beim naechsten Mal frueher anmeld"
                                + "en."),
                new Zeile(RennSatz.ANMELDEN_ZU_WENIG, 1L,
                        Einsatz.von("startgeld", "250 Mark").mit("guthaben", "100 Mark"),
                        "&#d9564dDas Startgeld ist 250 Mark - du hast 100 Mark."),
                new Zeile(RennSatz.ANMELDEN_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Anmeldung hat nicht geantwortet - es ist nichts passiert."),
                new Zeile(RennSatz.ANSAGE_ANMELDUNG, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("wann", "05.12. 19:00")
                                .mit("startgeld", "250 Mark"),
                        "&#c6a15bBootsrennen auf Gauklerturm! &#a5b4bfStart 05.12. 19:00, Start"
                                + "geld 250 Mark - anmelden mit /rennen anmelden"),
                new Zeile(RennSatz.REGATTA_AUFRUF, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("sekunden", 5L),
                        "&#73bf96Gauklerturm: Du sitzt im Boot. &#a5b4bfStart in 5 Sekunden - b"
                                + "leib am Liegeplatz. Deine Uhr laeuft ab der Startlinie, gewertet"
                                + " wird die Zeit. Aussteigen heisst aufgeben."),
                new Zeile(RennSatz.REGATTA_COUNTDOWN, 1L, Einsatz.von("sekunden", 5L),
                        "&#edf1f3Start in 5"),
                new Zeile(RennSatz.REGATTA_LOS, 1L, Einsatz.keine(),
                        "&#73bf96LOS!"),
                new Zeile(RennSatz.REGATTA_FEHLSTART, 1L, Einsatz.keine(),
                        "&#d9564dFehlstart - zurueck an den Liegeplatz"),
                new Zeile(RennSatz.REGATTA_ABGESAGT, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("mindestens", 2L),
                        "&#e3c57eDas Bootsrennen auf Gauklerturm faellt aus - es braucht mindes"
                                + "tens 2 Starter. Jedes Startgeld ist zurueck."),
                new Zeile(RennSatz.REGATTA_KEIN_BOOT, 1L, Einsatz.von("betrag", "750 Mark"),
                        "&#d9564dFuer dich war beim Start kein Boot frei - du faehrst nicht mit."
                                + " &#a5b4bfDein Startgeld ist zurueck: &#c6a15b750 Mark"),
                new Zeile(RennSatz.REGATTA_ERSTATTET, 1L, Einsatz.von("betrag", "750 Mark"),
                        "&#a5b4bfDein Startgeld fuer das Bootsrennen ist zurueck: &#c6a15b750 M"
                                + "ark"),
                new Zeile(RennSatz.REGATTA_ERGEBNIS, 1L,
                        Einsatz.von("titel", "Gauklerturm").mit("topf", "500 Mark"),
                        "&#c6a15bDas Bootsrennen auf Gauklerturm ist entschieden! &#a5b4bfIm To"
                                + "pf: &#c6a15b500 Mark"),
                new Zeile(RennSatz.REGATTA_PLATZ, 1L,
                        Einsatz.von("platz", 2L).mit("name", "Bert").mit("zeit", "1:00,23")
                                .mit("preis", "250 Mark"),
                        "&#a5b4bf  2. Bert - 1:00,23, &#c6a15b250 Mark"),
                new Zeile(RennSatz.REGATTA_NIEMAND, 1L, Einsatz.von("titel", "Gauklerturm"),
                        "&#e3c57eBeim Bootsrennen auf Gauklerturm ist niemand ins Ziel gekommen"
                                + " - jedes Startgeld ist zurueck."),
                new Zeile(RennSatz.REGATTA_GEWONNEN, 1L,
                        Einsatz.von("platz", 2L).mit("preis", "250 Mark"),
                        "&#73bf96Platz 2 im Bootsrennen: &#c6a15b250 Mark"),
                new Zeile(RennSatz.ZURUECKSETZEN_WER, 1L, Einsatz.keine(),
                        "&#e3c57eWessen Zeiten? Hinter /rennen zuruecksetzen gehoert der Name d"
                                + "es Spielers, auf Wunsch dahinter die Strecke."),
                new Zeile(RennSatz.ZURUECKSETZEN_UNBEKANNT, 1L, Einsatz.von("spieler", "Bert"),
                        "&#d9564dEinen Spieler Bert kennt dieser Server nicht."),
                new Zeile(RennSatz.ZURUECKSETZEN_NICHTS, 1L, Einsatz.von("spieler", "Bert"),
                        "&#a5b4bfBert hat hier keine Zeit - es gibt nichts zurueckzusetzen."),
                new Zeile(RennSatz.ZURUECKGESETZT, 1L, Einsatz.von("spieler", "Bert")
                        .mit("anzahl", 3L).mit("strecke", "Gauklerturm"),
                        "&#73bf96Die Rennzeiten von Bert sind zurueckgesetzt (Gauklerturm, 3"
                                + " Eintraege).\n&#e3c57eKommt er wieder ins Ziel, gibt es die"
                                + " Belohnung fuer das erste Ziel erneut - Kosmetik und"
                                + " Wochenpreise bleiben."),
                new Zeile(MenueSatz.TERMINE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bTermine"),
                new Zeile(MenueSatz.TERMINE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWas geplant ist, und wann"),
                // Das Ortsmenue und die Figuren [07.12.2026, O1].
                new Zeile(MenueSatz.ORT_SCHLIESSEN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bSchliessen"),
                new Zeile(MenueSatz.ORT_SCHLIESSEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Nichts tun und gehen"),
                new Zeile(MenueSatz.ORT_JA_NAME, 1L, Einsatz.von("preis", "600 Mark"),
                        "&#73bf96Ja, fuer 600 Mark"),
                new Zeile(MenueSatz.ORT_JA_ERKLAERUNG, 1L, Einsatz.von("preis", "600 Mark"),
                        "&#a5b4bfBezahlt wird genau 600 Mark. Liegt beim Klick ein anderes Stueck in der Hand, wird nichts gebucht."),
                new Zeile(MenueSatz.ORT_NEIN_NAME, 1L, Einsatz.keine(),
                        "&#d9564dNein, zurueck"),
                new Zeile(MenueSatz.ORT_NEIN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Es wird nichts gebucht"),
                new Zeile(MenueSatz.ORT_VORSCHLAG, 1L, Einsatz.von("befehl", "schmied gravur"),
                        "&#e3c57e[Klick: /schmied gravur ...]&#6e7a82 - ergaenzen und abschicken"),
                new Zeile(MenueSatz.FIGUR_BALD, 1L, Einsatz.von("name", "Stallmeister Ulrich"),
                        "&#c6a15bStallmeister Ulrich&#a5b4bf: Hier gibt es bald mehr - komm wieder!"),
                new Zeile(MenueSatz.FIGUR_PLAUSCH, 1L, Einsatz.von("name", "Bote Kuno").mit("zeile", "Guten Tag!"),
                        "&#c6a15bBote Kuno&#a5b4bf: Guten Tag!"),
                new Zeile(MenueSatz.FIGUREN_NEU, 1L, Einsatz.von("anzahl", 3).mit("klagen", 0),
                        "&#a5b4bfFiguren neu gestellt: 3. Klagen beim Lesen: 0 (Serverprotokoll)."),
                new Zeile(MenueSatz.FG_TITEL, 1L, Einsatz.von("name", "Brunnen"),
                        "&#c6a15bBrunnen"),
                new Zeile(MenueSatz.FG_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas ist gerade nicht lesbar - versuch es gleich noch einmal."),
                new Zeile(MenueSatz.FG_ZURUECK_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bZurueck"),
                new Zeile(MenueSatz.FG_ZURUECK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Zur ersten Seite"),
                new Zeile(MenueSatz.SP_PROJEKT_NAME, 1L, Einsatz.von("name", "Brunnen").mit("prozent", "24"),
                        "&#c6a15bBrunnen&#6e7a82 - 24 %"),
                new Zeile(MenueSatz.SP_PROJEKT_ERKLAERUNG, 1L, Einsatz.von("stand", "1.200 Mark").mit("ziel", "5.000 Mark").mit("voll", "||").mit("leer", "||||||||").mit("eigene", "300 Mark"),
                        "&#a5b4bf1.200 Mark von 5.000 Mark &#73bf96||&#6e7a82|||||||| - von dir 300 Mark"),
                new Zeile(MenueSatz.SP_LEER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bGerade kein Projekt"),
                new Zeile(MenueSatz.SP_LEER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Der Bund sammelt im Moment fuer nichts - komm spaeter wieder"),
                new Zeile(MenueSatz.SP_INFO_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDer Spendenstock"),
                new Zeile(MenueSatz.SP_INFO_ERKLAERUNG, 1L, Einsatz.von("mindest", "10 Mark").mit("ab", "10.000 Mark"),
                        "&#a5b4bfMindestens 10 Mark; ab 10.000 Mark fragt der Stock noch einmal nach"),
                new Zeile(MenueSatz.SP_BETRAG_NAME, 1L, Einsatz.von("betrag", "500 Mark"),
                        "&#c6a15b500 Mark spenden"),
                new Zeile(MenueSatz.SP_BETRAG_ERKLAERUNG, 1L, Einsatz.von("name", "Brunnen"),
                        "&#a5b4bfEin Klick spendet sofort an Brunnen"),
                new Zeile(MenueSatz.SP_BETRAG_FRAGE, 1L, Einsatz.von("name", "Brunnen"),
                        "&#a5b4bfAn Brunnen - mit Rueckfrage"),
                new Zeile(MenueSatz.SP_EIGEN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bEigener Betrag"),
                new Zeile(MenueSatz.SP_EIGEN_ERKLAERUNG, 1L, Einsatz.von("mindest", "10 Mark"),
                        "&#a5b4bfBetrag selbst eintippen, mindestens 10 Mark"),
                new Zeile(MenueSatz.SP_SPENDER_NAME, 1L, Einsatz.von("platz", "1").mit("spieler", "Ulrich"),
                        "&#c6a15b1. Ulrich"),
                new Zeile(MenueSatz.SP_SPENDER_ERKLAERUNG, 1L, Einsatz.von("betrag", "500 Mark"),
                        "&#a5b4bfhat 500 Mark gespendet"),
                new Zeile(MenueSatz.SP_JA_NAME, 1L, Einsatz.von("betrag", "500 Mark"),
                        "&#73bf96Ja, 500 Mark spenden"),
                new Zeile(MenueSatz.SP_JA_ERKLAERUNG, 1L, Einsatz.von("betrag", "500 Mark").mit("name", "Brunnen"),
                        "&#a5b4bfGebucht wird genau 500 Mark fuer Brunnen"),
                new Zeile(MenueSatz.SP_EINGABE_TITEL, 1L, Einsatz.von("name", "Brunnen"),
                        "&#c6a15bSpende fuer Brunnen"),
                new Zeile(MenueSatz.SP_EINGABE_FELD, 1L, Einsatz.von("mindest", "10 Mark"),
                        "&#a5b4bfBetrag in Mark (mindestens 10 Mark)"),
                new Zeile(MenueSatz.JG_PASS_NAME, 1L, Einsatz.von("stempel", "2").mit("von", "5"),
                        "&#c6a15bStempelpass 2/5"),
                new Zeile(MenueSatz.JG_PASS_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: Stand, Zeit und das naechste Raetsel im Chat"),
                new Zeile(MenueSatz.JG_START_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Jagd beginnen"),
                new Zeile(MenueSatz.JG_START_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWie das Startschild am Aushang - die Uhr laeuft ab dem ersten Klick"),
                new Zeile(MenueSatz.JG_TIPP_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bTipp"),
                new Zeile(MenueSatz.JG_TIPP_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfEin Hinweis, sobald er faellig ist - sonst die Restzeit"),
                new Zeile(MenueSatz.JG_BESTE_NAME, 1L, Einsatz.von("name", "Brunnen").mit("zeit", "1:02.300"),
                        "&#c6a15bWochenbester: Brunnen&#6e7a82 (1:02.300)"),
                new Zeile(MenueSatz.JG_BESTE_LEER, 1L, Einsatz.keine(),
                        "&#c6a15bWochenbester: noch niemand"),
                new Zeile(MenueSatz.JG_BESTE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Die schnellste Jagd dieser Woche"),
                new Zeile(MenueSatz.JG_REGELN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bRegeln"),
                new Zeile(MenueSatz.JG_REGELN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfFuenf Stationen je Woche, in der Reihenfolge der Raetsel stempeln"),
                new Zeile(MenueSatz.RN_INFO_NAME, 1L, Einsatz.von("titel", "Koppelrennen"),
                        "&#c6a15bKoppelrennen"),
                new Zeile(MenueSatz.RN_INFO_ERKLAERUNG, 1L, Einsatz.von("zeit", "1:02.300"),
                        "&#a5b4bfDeine Bestzeit: 1:02.300"),
                new Zeile(MenueSatz.RN_INFO_OHNE, 1L, Einsatz.keine(),
                        "&#6e7a82Noch keine Bestzeit - fahr einen Wertungslauf"),
                new Zeile(MenueSatz.RN_TRAINING_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bTraining"),
                new Zeile(MenueSatz.RN_TRAINING_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfGratis und ohne Wertung - bringt dich an den Start"),
                new Zeile(MenueSatz.RN_WERTUNG_NAME, 1L, Einsatz.von("betrag", "500 Mark"),
                        "&#c6a15bWertungslauf&#6e7a82 (500 Mark)"),
                new Zeile(MenueSatz.RN_WERTUNG_ERKLAERUNG, 1L, Einsatz.von("betrag", "500 Mark"),
                        "&#a5b4bfStartgeld 500 Mark, zaehlt fuer Bestenliste und Wochenpreis"),
                new Zeile(MenueSatz.RN_NOCHMAL_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bNochmal"),
                new Zeile(MenueSatz.RN_NOCHMAL_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDieselbe Strecke, dieselbe Art wie eben"),
                new Zeile(MenueSatz.RN_START_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bZum Start"),
                new Zeile(MenueSatz.RN_START_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfAn den Start der zuletzt gefahrenen Strecke"),
                new Zeile(MenueSatz.RN_PLATZ_NAME, 1L, Einsatz.von("platz", "1").mit("name", "Brunnen"),
                        "&#c6a15b1. Brunnen"),
                new Zeile(MenueSatz.RN_PLATZ_ERKLAERUNG, 1L, Einsatz.von("zeit", "1:02.300"),
                        "&#a5b4bf1:02.300"),
                new Zeile(MenueSatz.RN_WOCHE_NAME, 1L, Einsatz.von("name", "Brunnen"),
                        "&#c6a15bWochenbester: Brunnen"),
                new Zeile(MenueSatz.RN_WOCHE_LEER, 1L, Einsatz.keine(),
                        "&#c6a15bWochenbester: noch niemand"),
                new Zeile(MenueSatz.RN_WOCHE_ERKLAERUNG, 1L, Einsatz.von("zeit", "1:02.300"),
                        "&#a5b4bf1:02.300"),
                new Zeile(MenueSatz.RN_STOP_NAME, 1L, Einsatz.keine(),
                        "&#d9564dLauf abbrechen"),
                new Zeile(MenueSatz.RN_STOP_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWie /rennen stop - ein Wertungslauf zaehlt dann nicht"),
                new Zeile(MenueSatz.RN_REGELN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bRegeln"),
                new Zeile(MenueSatz.RN_REGELN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfAlle Tore der Reihe nach; /rennen stop bricht jederzeit ab"),
                new Zeile(MenueSatz.RN_LOS_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Los - Training"),
                new Zeile(MenueSatz.RN_LOS_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDu stehst am Start; kostet nichts"),
                new Zeile(MenueSatz.RN_JA_ERKLAERUNG, 1L, Einsatz.von("preis", "100 Mark"),
                        "&#a5b4bfDas Startgeld 100 Mark wird erst beim Start gebucht"),
                new Zeile(MenueSatz.RG_STAND_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bWie weit bin ich?"),
                new Zeile(MenueSatz.RG_STAND_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfStand und naechste Station im Chat"),
                new Zeile(MenueSatz.RG_AN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Rundgang starten oder fortsetzen"),
                new Zeile(MenueSatz.RG_AN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Spur fuehrt dich zur naechsten Station"),
                new Zeile(MenueSatz.RG_AUS_NAME, 1L, Einsatz.keine(),
                        "&#d9564dPause"),
                new Zeile(MenueSatz.RG_AUS_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Spur ausblenden; der Stand bleibt"),
                new Zeile(MenueSatz.RG_NEU_NAME, 1L, Einsatz.keine(),
                        "&#d9564dVon vorn beginnen"),
                new Zeile(MenueSatz.RG_NEU_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfAlle Stationen wieder offen"),
                new Zeile(MenueSatz.RG_JA_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Ja, von vorn"),
                new Zeile(MenueSatz.RG_JA_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDein bisheriger Stand wird geloescht"),
                // Die Bankfaecher [07.12.2026, C3]: /bankfach, Wache und Kaemmerer.
                new Zeile(MarkSatz.BANKFACH_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDeine Bankfaecher im Muenzhaus"),
                new Zeile(MarkSatz.BANKFACH_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfDu hast kein Bankfach. Mieten beim Kaemmerer im Muenzhaus oder mit /bankfach mieten und der Groesse."),
                new Zeile(MarkSatz.BANKFACH_FACH, 1L, Einsatz.von("nr", 1).mit("groesse", "klein").mit("plaetze", 27).mit("miete", sprache.betrag(1_500L)).mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfFach 1 (klein, 27 Plaetze): &#c6a15b1.500 Mark&#a5b4bf je Woche, bezahlt bis 13.12.2026"),
                new Zeile(MarkSatz.BANKFACH_FACH_GESPERRT, 1L, Einsatz.von("nr", 1).mit("groesse", "klein").mit("schuld", sprache.betrag(3_000L)),
                        "&#d9564dFach 1 (klein) ist GESPERRT - offene Miete 3.000 Mark.&#a5b4bf Begleichen: /bankfach zahlen"),
                new Zeile(MarkSatz.BANKFACH_PREIS, 1L, Einsatz.von("groesse", "klein").mit("plaetze", 27).mit("miete", sprache.betrag(1_500L)),
                        "&#a5b4bf  klein: 27 Plaetze, &#c6a15b1.500 Mark&#a5b4bf je Woche"),
                new Zeile(MarkSatz.BANKFACH_PREISE_KOPF, 1L, Einsatz.keine(),
                        "&#a5b4bfZu mieten (die erste Woche gleich, dann jede Woche aus dem Guthaben):"),
                new Zeile(MarkSatz.BANKFACH_AUS, 1L, Einsatz.keine(),
                        "&#d9564dBankfaecher werden gerade nicht vermietet."),
                new Zeile(MarkSatz.BANKFACH_ANGEBOT, 1L, Einsatz.von("groesse", "klein").mit("plaetze", 27).mit("miete", sprache.betrag(1_500L)),
                        "&#a5b4bfEin Bankfach klein mit 27 Plaetzen kostet &#c6a15b1.500 Mark&#a5b4bf je Woche - die erste sofort. Bestaetigen: /bankfach mieten klein bestaetigen"),
                new Zeile(MarkSatz.BANKFACH_GEMIETET, 1L, Einsatz.von("nr", 1).mit("groesse", "klein").mit("miete", sprache.betrag(1_500L)).mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#73bf96Bankfach 1 (klein) gemietet - 1.500 Mark bezahlt bis 13.12.2026. Danach bucht der Wochenlauf die Miete aus deinem Guthaben."),
                new Zeile(MarkSatz.BANKFACH_UNBEKANNT, 1L, Einsatz.von("liste", "klein, gross"),
                        "&#d9564dDiese Groesse gibt es nicht - zur Wahl: klein, gross"),
                new Zeile(MarkSatz.BANKFACH_HOECHSTZAHL, 1L, Einsatz.von("anzahl", 2),
                        "&#d9564dMehr Bankfaecher gehen nicht - die Hoechstzahl je Spieler ist 2."),
                new Zeile(MarkSatz.BANKFACH_GESPERRT_MIETEN, 1L, Einsatz.von("schuld", sprache.betrag(3_000L)),
                        "&#d9564dErst die offene Miete zahlen (3.000 Mark) - solange mietest du kein neues Fach.&#a5b4bf /bankfach zahlen"),
                new Zeile(MarkSatz.BANKFACH_ZU_WENIG, 1L, Einsatz.von("betrag", sprache.betrag(1_500L)),
                        "&#d9564dDein Guthaben reicht nicht - noetig sind 1.500 Mark."),
                new Zeile(MarkSatz.BANKFACH_NEUES_ANGEBOT, 1L, Einsatz.von("betrag", sprache.betrag(1_500L)),
                        "&#d9564dDer Preis hat sich geaendert: jetzt 1.500 Mark. Bitte noch einmal bestaetigen."),
                new Zeile(MarkSatz.BANKFACH_VERALTET, 1L, Einsatz.keine(),
                        "&#d9564dDas Fach hat sich gerade geaendert - schau mit /bankfach nach und versuche es noch einmal."),
                new Zeile(MarkSatz.BANKFACH_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - schau mit /bankfach nach, bevor du es wiederholst."),
                new Zeile(MarkSatz.BANKFACH_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDie Bankfaecher sind gerade nicht erreichbar - versuche es gleich noch einmal."),
                new Zeile(MarkSatz.BANKFACH_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/bankfach gehoert einem Spieler - auf der Konsole gibt es keine Faecher."),
                new Zeile(MarkSatz.BANKFACH_ZAHLEN_NICHTS, 1L, Einsatz.keine(),
                        "&#a5b4bfKeine offene Bankfachmiete."),
                new Zeile(MarkSatz.BANKFACH_ZAHLEN_BEZAHLT, 1L, Einsatz.von("betrag", sprache.betrag(1_500L)),
                        "&#73bf96Offene Bankfachmiete bezahlt: 1.500 Mark. Deine Faecher sind wieder offen."),
                new Zeile(MarkSatz.BANKFACH_ZAHLEN_REST, 1L, Einsatz.von("betrag", sprache.betrag(1_500L)).mit("rest", sprache.betrag(4_000L)),
                        "&#a5b4bfBezahlt: 1.500 Mark.&#d9564d Offen bleiben 4.000 Mark - dafuer reicht dein Guthaben nicht, diese Faecher bleiben gesperrt."),
                new Zeile(MarkSatz.BANKFACH_ZAHLEN_LEER, 1L, Einsatz.von("rest", sprache.betrag(4_000L)),
                        "&#d9564dDein Guthaben reicht nicht - offen bleiben 4.000 Mark, die Faecher bleiben gesperrt."),
                new Zeile(MarkSatz.BANKFACH_KUENDIGEN_FRAGE, 1L, Einsatz.von("nr", 1),
                        "&#a5b4bfBankfach 1 kuendigen? Der Inhalt liegt danach beim Kaemmerer zum Abholen, die laufende Woche wird nicht erstattet. Bestaetigen: /bankfach kuendigen 1 bestaetigen"),
                new Zeile(MarkSatz.BANKFACH_GEKUENDIGT, 1L, Einsatz.von("nr", 1).mit("stapel", 5),
                        "&#73bf96Bankfach 1 gekuendigt. Beim Kaemmerer abzuholen: 5 Stapel."),
                new Zeile(MarkSatz.BANKFACH_KEIN_FACH, 1L, Einsatz.von("nr", 1),
                        "&#d9564dDu hast kein Bankfach 1."),
                new Zeile(MarkSatz.BANKFACH_ZU_FRUEH, 1L, Einsatz.von("nr", 1).mit("tage", 3L),
                        "&#d9564dBankfach 1 ist noch in der Mindestlaufzeit - kuendbar in 3 Tagen."),
                new Zeile(MarkSatz.BANKFACH_KUENDIGEN_GESPERRT, 1L, Einsatz.von("nr", 1).mit("schuld", sprache.betrag(3_000L)),
                        "&#d9564dBankfach 1 ist gesperrt - erst die offene Miete zahlen (3.000 Mark), dann kuendigen."),
                new Zeile(MarkSatz.BANKFACH_UNLESBAR, 1L, Einsatz.von("nr", 1),
                        "&#d9564dDer Inhalt von Bankfach 1 ist gerade nicht lesbar - es bleibt, wie es ist, nichts geht verloren. Sag dem Team Bescheid."),
                new Zeile(MarkSatz.BANKFACH_GERAEUMT_BEITRITT, 1L, Einsatz.von("nr", 1).mit("wochen", 3),
                        "&#d9564dDein Bankfach 1 wurde nach 3 Wochen ohne Miete geraeumt und ist beendet - die offene Miete bleibt stehen."),
                new Zeile(MarkSatz.BANKFACH_GESPERRT_BEITRITT, 1L, Einsatz.von("schuld", sprache.betrag(3_000L)),
                        "&#d9564dOffene Bankfachmiete: 3.000 Mark - gesperrte Faecher bleiben zu, und ein neues Fach gibt es erst danach.&#a5b4bf Begleichen beim Kaemmerer im Muenzhaus oder mit /bankfach zahlen"),
                new Zeile(MarkSatz.BANKFACH_FENSTER_BELEGT, 1L, Einsatz.von("nr", 1),
                        "&#d9564dBankfach 1 ist schon offen - erst dort schliessen."),
                new Zeile(MarkSatz.BANKFACH_FENSTER_FERN, 1L, Einsatz.keine(),
                        "&#d9564dDas Bankfach oeffnet nur beim Kaemmerer - geh naeher heran."),
                new Zeile(MenueSatz.KF_INFO_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bBankfaecher"),
                new Zeile(MenueSatz.KF_INFO_ERKLAERUNG, 1L, Einsatz.von("wochen", 3),
                        "&#a5b4bfMiete je Woche aus dem Guthaben; reicht es nicht, ist das Fach gesperrt - nach 3 Wochen liegt der Inhalt hier zum Abholen"),
                new Zeile(MenueSatz.KF_FACH_NAME, 1L, Einsatz.von("nr", 1).mit("groesse", "klein"),
                        "&#c6a15bFach 1 (klein)"),
                new Zeile(MenueSatz.KF_FACH_ERKLAERUNG, 1L, Einsatz.von("plaetze", 27).mit("miete", sprache.betrag(1_500L)).mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bf27 Plaetze, 1.500 Mark je Woche, bezahlt bis 13.12.2026"),
                new Zeile(MenueSatz.KF_FACH_GESPERRT, 1L, Einsatz.von("schuld", sprache.betrag(3_000L)),
                        "&#d9564dGesperrt - offene Miete 3.000 Mark"),
                new Zeile(MenueSatz.KF_MIETEN_NAME, 1L, Einsatz.von("groesse", "klein"),
                        "&#73bf96Fach mieten: klein"),
                new Zeile(MenueSatz.KF_MIETEN_ERKLAERUNG, 1L, Einsatz.von("plaetze", 27).mit("miete", sprache.betrag(1_500L)),
                        "&#a5b4bf27 Plaetze, 1.500 Mark je Woche"),
                new Zeile(MenueSatz.KF_ZAHLEN_NAME, 1L, Einsatz.keine(),
                        "&#d9564dOffene Miete zahlen"),
                new Zeile(MenueSatz.KF_ZAHLEN_ERKLAERUNG, 1L, Einsatz.von("schuld", sprache.betrag(3_000L)),
                        "&#a5b4bf3.000 Mark aus dem Guthaben - danach ist das Fach wieder offen"),
                new Zeile(MenueSatz.KF_ABHOLEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Bankfach-Ware abholen"),
                new Zeile(MenueSatz.KF_ABHOLEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWas aus gekuendigten oder geraeumten Faechern stammt und Hausrat aus Haeusern - nur hier beim Kaemmerer"),
                new Zeile(MenueSatz.KF_OEFFNEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Fach oeffnen"),
                new Zeile(MenueSatz.KF_OEFFNEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfHineinlegen und herausnehmen - nur hier beim Kaemmerer"),
                new Zeile(MenueSatz.KF_KUENDIGEN_NAME, 1L, Einsatz.von("nr", 1),
                        "&#d9564dFach 1 kuendigen"),
                new Zeile(MenueSatz.KF_KUENDIGEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Inhalt liegt danach hier beim Kaemmerer zum Abholen; keine Erstattung"),
                new Zeile(MenueSatz.KF_JA_MIETEN, 1L, Einsatz.von("groesse", "klein").mit("preis", sprache.betrag(1_500L)),
                        "&#a5b4bfFach klein fuer 1.500 Mark - die erste Woche sofort"),
                new Zeile(MenueSatz.KF_JA_KUENDIGEN_NAME, 1L, Einsatz.von("nr", 1),
                        "&#d9564dJa, Fach 1 kuendigen"),
                new Zeile(MenueSatz.KF_JA_KUENDIGEN, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Inhalt liegt danach hier beim Kaemmerer zum Abholen, die laufende Woche wird nicht erstattet"),
                // Die Marktwerbung [07.12.2026, C4]: /werbung, Werbeaushang und Marktvogt.
                new Zeile(MarkSatz.WERBUNG_KOPF, 1L, Einsatz.von("markt", sprache.betrag(1_000L)).mit("aushang", sprache.betrag(2_500L)),
                        "&#c6a15bMarktwerbung&#a5b4bf - Hervorhebung in /markt &#c6a15b1.000 Mark&#a5b4bf je Tag, Zeile am Aushang im Kontor &#c6a15b2.500 Mark&#a5b4bf je Woche. Bequemer beim Marktvogt."),
                new Zeile(MarkSatz.WERBUNG_AUS, 1L, Einsatz.keine(),
                        "&#d9564dMarktwerbung ist zur Zeit abgeschaltet - laufende Werbung laeuft zu Ende."),
                new Zeile(MarkSatz.WERBUNG_KEINE_SHOPS, 1L, Einsatz.keine(),
                        "&#a5b4bfDu hast keinen eigenen Kistenshop - erst einer, dann kann er hervorgehoben werden."),
                new Zeile(MarkSatz.WERBUNG_SHOP, 1L, Einsatz.von("nr", 1).mit("ort", "12 -60 56"),
                        "&#a5b4bfShop 1 bei 12 -60 56 - hervorheben: /werbung markt 1 und die Tage"),
                new Zeile(MarkSatz.WERBUNG_LAUFEND_MARKT, 1L, Einsatz.von("ort", "12 -60 56").mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#73bf96Hervorgehoben: Shop bei 12 -60 56 bis 13.12.2026"),
                new Zeile(MarkSatz.WERBUNG_LAUFEND_AUSHANG, 1L, Einsatz.von("id", 7).mit("text", "Frische Fische bei Anna").mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#73bf96Aushang 7: \"Frische Fische bei Anna\" bis 13.12.2026&#a5b4bf - verlaengern: /werbung verlaengern 7 und die Wochen"),
                new Zeile(MarkSatz.WERBUNG_TEAM_ZEILE, 1L, Einsatz.von("id", 7).mit("name", "Anna").mit("text", "Frische Fische bei Anna"),
                        "&#a5b4bfAushang 7 von Anna: \"Frische Fische bei Anna\" - entfernen: /werbung entfernen 7"),
                new Zeile(MarkSatz.WERBUNG_ANGEBOT_MARKT, 1L, Einsatz.von("nr", 1).mit("tage", 3).mit("preis", sprache.betrag(2_500L)).mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfShop 1 fuer 3 Tage hervorheben kostet &#c6a15b2.500 Mark&#a5b4bf - bis 13.12.2026. Bestaetigen: /werbung markt 1 3 bestaetigen"),
                new Zeile(MarkSatz.WERBUNG_ANGEBOT_AUSHANG, 1L, Einsatz.von("wochen", 2).mit("preis", sprache.betrag(2_500L)).mit("text", "Frische Fische bei Anna").mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfDie Zeile \"Frische Fische bei Anna\" fuer 2 Wochen kostet &#c6a15b2.500 Mark&#a5b4bf - bis 13.12.2026. Bestaetigen: denselben Befehl mit bestaetigen am Ende."),
                new Zeile(MarkSatz.WERBUNG_ANGEBOT_VERLAENGERN, 1L, Einsatz.von("id", 7).mit("wochen", 2).mit("preis", sprache.betrag(2_500L)).mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfAushang 7 um 2 Wochen verlaengern kostet &#c6a15b2.500 Mark&#a5b4bf - bis 13.12.2026. Bestaetigen: /werbung verlaengern 7 2 bestaetigen"),
                new Zeile(MarkSatz.WERBUNG_GEBUCHT, 1L, Einsatz.von("preis", sprache.betrag(2_500L)).mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#73bf96Werbung gebucht - 2.500 Mark bezahlt, sie laeuft bis 13.12.2026."),
                new Zeile(MarkSatz.WERBUNG_DAUER, 1L, Einsatz.von("tage", 3).mit("wochen", 2),
                        "&#d9564dDiese Dauer geht nicht - Hervorhebung hoechstens 3 Tage, Aushang hoechstens 2 Wochen im Voraus."),
                new Zeile(MarkSatz.WERBUNG_KEIN_SHOP, 1L, Einsatz.von("nr", 1),
                        "&#d9564dShop 1 ist nicht dein eigener, stehender Kistenshop - schau mit /werbung nach."),
                new Zeile(MarkSatz.WERBUNG_TAFEL_VOLL, 1L, Einsatz.von("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#d9564dDer Aushang ist voll - der naechste Platz wird am 13.12.2026 frei."),
                new Zeile(MarkSatz.UMBENENNEN_ANGEBOT, 1L, Einsatz.von("name", "nordkap").mit("preis", sprache.betrag(10_000L)).mit("befehl", "/werder name nordkap bestaetigen"), 
                        "&#a5b4bfNeuer Name &#edf1f3nordkap&#a5b4bf fuer &#c6a15b10.000 Mark&#a5b4bf vom Konto. Bestaetigen: /werder name nordkap bestaetigen"),
                new Zeile(MarkSatz.UMBENENNEN_FREI, 1L, Einsatz.von("name", "nordkap").mit("befehl", "/werder name nordkap bestaetigen"), 
                        "&#a5b4bfDer erste Name &#edf1f3nordkap&#a5b4bf ist frei. Bestaetigen: /werder name nordkap bestaetigen"),
                new Zeile(MarkSatz.UMBENENNEN_NEUES_ANGEBOT, 1L, Einsatz.von("name", "nordkap").mit("preis", sprache.betrag(10_000L)).mit("befehl", "/werder name nordkap bestaetigen"), 
                        "&#d9564dName oder Preis haben sich geaendert - jetzt nordkap fuer 10.000 Mark. Bestaetigen: /werder name nordkap bestaetigen"),
                new Zeile(MarkSatz.UMBENENNEN_FERTIG, 1L, Einsatz.von("name", "nordkap").mit("preis", sprache.betrag(10_000L)), 
                        "&#73bf96Der Name ist jetzt nordkap - 10.000 Mark bezahlt."),
                new Zeile(MarkSatz.UMBENENNEN_LAENGE, 1L, Einsatz.von("von", 3).mit("bis", 32), 
                        "&#d9564dDer Name braucht 3 bis 32 Zeichen."),
                new Zeile(MarkSatz.UMBENENNEN_ZEICHEN, 1L, Einsatz.keine(), 
                        "&#d9564dErlaubt sind a-z, 0-9 und der Bindestrich, vorne ein Buchstabe."),
                new Zeile(MarkSatz.UMBENENNEN_RESERVIERT, 1L, Einsatz.von("name", "kornmark"), 
                        "&#d9564dkornmark heisst wie ein Reiseziel - nimm einen anderen Namen."),
                new Zeile(MarkSatz.UMBENENNEN_VERGEBEN, 1L, Einsatz.von("name", "nordkap"), 
                        "&#d9564dnordkap ist schon vergeben - nichts wurde gebucht."),
                new Zeile(MarkSatz.UMBENENNEN_SCHON_SO, 1L, Einsatz.von("name", "nordkap"), 
                        "&#d9564dDer Name ist schon nordkap."),
                new Zeile(MarkSatz.UMBENENNEN_KEIN_ANGEBOT, 1L, Einsatz.keine(), 
                        "&#d9564dKein offenes Angebot mehr - erst ohne bestaetigen fragen."),
                new Zeile(MarkSatz.UMBENENNEN_ZU_WENIG, 1L, Einsatz.von("preis", sprache.betrag(10_000L)), 
                        "&#d9564dDafuer fehlen Mark - es kostet 10.000 Mark. Der Name bleibt, wie er war."),
                new Zeile(MarkSatz.UMBENENNEN_UNGEWISS, 1L, Einsatz.keine(), 
                        "&#d9564dOb der neue Name ankam, ist ungewiss - schau nach, bevor du es noch einmal versuchst."),
                new Zeile(MarkSatz.UMBENENNEN_GESTOERT, 1L, Einsatz.keine(), 
                        "&#d9564dDer Name laesst sich gerade nicht aendern - die Ablage antwortet nicht."),
                new Zeile(MarkSatz.UMBENENNEN_KEIN_BESITZ, 1L, Einsatz.keine(), 
                        "&#d9564dHier ist nichts, das dir gehoert - stell dich auf deine Insel oder in deine Stadt."),
                new Zeile(MarkSatz.WERBUNG_ZU_VIELE, 1L, Einsatz.von("anzahl", 2),
                        "&#d9564dDu hast schon 2 Zeilen am Aushang - mehr gibt es je Spieler nicht. Verlaengern geht."),
                new Zeile(MarkSatz.WERBUNG_TEXT, 1L, Einsatz.von("laenge", 40),
                        "&#d9564dDer Text geht so nicht - hoechstens 40 Zeichen, Buchstaben, Ziffern und einfache Satzzeichen."),
                new Zeile(MarkSatz.WERBUNG_KEINE, 1L, Einsatz.von("id", 7),
                        "&#d9564dDu hast keine laufende Aushangzeile 7."),
                new Zeile(MarkSatz.WERBUNG_NEUES_ANGEBOT, 1L, Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#d9564dDer Preis hat sich geaendert - jetzt 2.500 Mark. Noch einmal bestaetigen, wenn es recht ist."),
                new Zeile(MarkSatz.WERBUNG_ZU_WENIG, 1L, Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#d9564dDafuer reicht dein Guthaben nicht - es kostet 2.500 Mark."),
                new Zeile(MarkSatz.WERBUNG_VERALTET, 1L, Einsatz.keine(),
                        "&#d9564dDie Werbung hat sich gerade geaendert - schau mit /werbung nach und versuche es noch einmal."),
                new Zeile(MarkSatz.WERBUNG_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - schau mit /werbung nach, bevor du es wiederholst."),
                new Zeile(MarkSatz.WERBUNG_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDie Marktwerbung ist gerade nicht erreichbar - versuche es gleich noch einmal."),
                new Zeile(MarkSatz.WERBUNG_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/werbung gehoert einem Spieler - auf der Konsole gibt es keine Shops."),
                new Zeile(MarkSatz.WERBUNG_ENTFERNT, 1L, Einsatz.von("id", 7),
                        "&#73bf96Aushangzeile 7 entfernt - ohne Erstattung."),
                new Zeile(MarkSatz.WERBUNG_NICHT_ENTFERNT, 1L, Einsatz.von("id", 7),
                        "&#d9564dAushangzeile 7 steht nicht (mehr) am Aushang."),
                new Zeile(MarkSatz.WERBUNG_TAFEL_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bMarktaushang"),
                new Zeile(MarkSatz.WERBUNG_TAFEL_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfNoch haengt nichts aus - beim Marktvogt eine Zeile buchen."),
                new Zeile(MarkSatz.WERBUNG_TAFEL_ZEILE, 1L, Einsatz.von("name", "Anna").mit("text", "Frische Fische bei Anna"),
                        "&#c6a15bAnna:&#a5b4bf Frische Fische bei Anna"),
                new Zeile(MarkSatz.WERBUNG_TAFEL_FUSS, 1L, Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#a5b4bfEine Zeile 2.500 Mark je Woche - beim Marktvogt"),
                new Zeile(MenueSatz.WB_INFO_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bMarktwerbung"),
                new Zeile(MenueSatz.WB_INFO_ERKLAERUNG, 1L, Einsatz.von("markt", sprache.betrag(1_000L)).mit("aushang", sprache.betrag(2_500L)),
                        "&#a5b4bfHervorhebung in /markt 1.000 Mark je Tag, Aushangzeile 2.500 Mark je Woche - Vorkasse, keine Erstattung"),
                new Zeile(MenueSatz.WB_MARKT_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Shop hervorheben"),
                new Zeile(MenueSatz.WB_MARKT_ERKLAERUNG, 1L, Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#a5b4bfGanz oben in /markt als Haendler-Tipp, 2.500 Mark je Tag"),
                new Zeile(MenueSatz.WB_AUSHANG_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Zeile am Aushang"),
                new Zeile(MenueSatz.WB_AUSHANG_ERKLAERUNG, 1L, Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#a5b4bfEine Zeile auf der Tafel im Kontor, 2.500 Mark je Woche"),
                new Zeile(MenueSatz.WB_ECKSTAND_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bEckstand"),
                new Zeile(MenueSatz.WB_ECKSTAND_ERKLAERUNG, 1L, Einsatz.von("preis", "1.000 Mark"),
                        "&#a5b4bfDie Eckstaende der Markthalle sieht jeder zuerst - mieten wie"
                                + " jeden Laden, fuer 1.000 Mark je Tag"),
                new Zeile(MenueSatz.WB_SHOP_NAME, 1L, Einsatz.von("nr", 1),
                        "&#c6a15bShop 1"),
                new Zeile(MenueSatz.WB_SHOP_ERKLAERUNG, 1L, Einsatz.von("ort", "12 -60 56"),
                        "&#a5b4bfSchild bei 12 -60 56"),
                new Zeile(MenueSatz.WB_LEER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bKein eigener Shop"),
                new Zeile(MenueSatz.WB_LEER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfErst einen Kistenshop aufstellen"),
                new Zeile(MenueSatz.WB_TAGE_NAME, 1L, Einsatz.von("tage", 3),
                        "&#73bf963 Tage"),
                new Zeile(MenueSatz.WB_WOCHEN_NAME, 1L, Einsatz.von("wochen", 2),
                        "&#73bf962 Wochen"),
                new Zeile(MenueSatz.WB_DAUER_ERKLAERUNG, 1L, Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#a5b4bfKostet 2.500 Mark"),
                new Zeile(MenueSatz.WB_LAUFEND_MARKT_NAME, 1L, Einsatz.von("ort", "12 -60 56"),
                        "&#c6a15bHervorgehoben: 12 -60 56"),
                new Zeile(MenueSatz.WB_LAUFEND_ERKLAERUNG, 1L, Einsatz.von("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfLaeuft bis 13.12.2026 - klicken zum Verlaengern"),
                new Zeile(MenueSatz.WB_LAUFEND_AUSHANG_NAME, 1L, Einsatz.von("id", 7),
                        "&#c6a15bAushang 7"),
                new Zeile(MenueSatz.WB_LAUFEND_AUSHANG_ERKLAERUNG, 1L, Einsatz.von("text", "Frische Fische bei Anna").mit("tag", sprache.muster(MarkSatz.BANKFACH_TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfFrische Fische bei Anna - bis 13.12.2026, klicken zum Verlaengern"),
                new Zeile(MenueSatz.WB_VORSCHAU_ERKLAERUNG, 1L, Einsatz.von("text", "Frische Fische bei Anna").mit("wochen", 2),
                        "&#a5b4bfFrische Fische bei Anna - 2 Wochen"),
                new Zeile(MenueSatz.WB_JA_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfVorkasse aus dem Guthaben, keine Erstattung"),
                new Zeile(MenueSatz.WB_TEAM_NAME, 1L, Einsatz.keine(),
                        "&#d9564dAushang verwalten"),
                new Zeile(MenueSatz.WB_TEAM_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfAnstoessige Zeilen abnehmen - ohne Erstattung"),
                new Zeile(MenueSatz.WB_ENTFERNEN_NAME, 1L, Einsatz.von("id", 7),
                        "&#d9564dAushang 7 entfernen"),
                new Zeile(MenueSatz.WB_ENTFERNEN_ERKLAERUNG, 1L, Einsatz.von("name", "Anna").mit("text", "Frische Fische bei Anna"),
                        "&#a5b4bfAnna: Frische Fische bei Anna"),
                new Zeile(MenueSatz.WB_EINGABE_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bZeile fuer den Aushang"),
                new Zeile(MenueSatz.WB_EINGABE_FELD, 1L, Einsatz.von("laenge", 40),
                        "&#a5b4bfDein Text, hoechstens 40 Zeichen"),
                // Das Meisterbuch am Zunftmeister [08.12.2026, J1-Rest].
                new Zeile(BerufSatz.STUFE_TAFEL_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bMeisterbuch der Zunft"),
                new Zeile(BerufSatz.STUFE_TAFEL_ZEILE, 1L, Einsatz.von("nr", 1).mit("stufe", "Geselle").mit("preis", sprache.betrag(25_000L)).mit("lohn", 5),
                        "&#a5b4bf1. Geselle: &#c6a15b25.000 Mark&#a5b4bf - +5 % Lohn"),
                new Zeile(BerufSatz.STUFE_TAFEL_FUSS, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Reihe nach, je Grundberuf - beim Zunftmeister"),
                new Zeile(MenueSatz.MB_INFO_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bMeisterbuch der Zunft"),
                new Zeile(MenueSatz.MB_INFO_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfJe Grundberuf drei Stufen, der Reihe nach: mehr Lohn und je Stufe eine Faehigkeit"),
                new Zeile(MenueSatz.MB_BERUF_NAME, 1L, Einsatz.von("name", "Bergmann").mit("stufe", "Geselle").mit("prozent", 5),
                        "&#c6a15bBergmann: Geselle (+5 %)"),
                new Zeile(MenueSatz.MB_BERUF_ERKLAERUNG, 1L, Einsatz.von("naechste", "Meister").mit("preis", sprache.betrag(60_000L)).mit("lohn", 10),
                        "&#a5b4bfNaechste: Meister fuer 60.000 Mark, dann +10 % Lohn"),
                new Zeile(MenueSatz.MB_BERUF_HOECHSTE, 1L, Einsatz.keine(),
                        "&#a5b4bfHoechste Stufe erreicht"),
                new Zeile(MenueSatz.MB_KEINER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bKein Grundberuf"),
                new Zeile(MenueSatz.MB_KEINER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfStufen gibt es fuer Grundberufe - waehlen mit /beruf waehlen"),
                new Zeile(MenueSatz.MB_STUFE_NAME, 1L, Einsatz.von("nr", 3).mit("stufe", "Altmeister").mit("preis", sprache.betrag(120_000L)),
                        "&#c6a15bStufe 3: Altmeister (120.000 Mark)"),
                new Zeile(MenueSatz.MB_STUFE_ERKLAERUNG, 1L, Einsatz.von("lohn", 15).mit("faehigkeit", "Grubenlicht: Nachtsicht und Eile II unter Tage"),
                        "&#a5b4bf+15 % Lohn - Grubenlicht: Nachtsicht und Eile II unter Tage (kommt bald)"),
                new Zeile(MenueSatz.MB_STUFE_GEBAUT, 1L, Einsatz.von("lohn", 5).mit("faehigkeit", "Erzspuersinn: zeigt Erze in der Naehe"),
                        "&#a5b4bf+5 % Lohn - Erzspuersinn: zeigt Erze in der Naehe"),
                new Zeile(MenueSatz.MB_STUFE_OHNE, 1L, Einsatz.von("lohn", 15),
                        "&#a5b4bf+15 % Lohn"),
                new Zeile(MenueSatz.MB_KAUFEN_NAME, 1L, Einsatz.von("naechste", "Geselle").mit("preis", sprache.betrag(25_000L)),
                        "&#73bf96Geselle werden fuer 25.000 Mark"),
                new Zeile(MenueSatz.MB_KAUFEN_ERKLAERUNG, 1L, Einsatz.von("lohn", 5),
                        "&#a5b4bfDanach +5 % Lohn in diesem Beruf und seiner Spezialisierung"),
                new Zeile(MenueSatz.MB_JA_ERKLAERUNG, 1L, Einsatz.von("name", "Bergmann").mit("naechste", "Geselle").mit("lohn", 5),
                        "&#a5b4bfGeselle Bergmann: +5 % Lohn, sofort gebucht"),
                new Zeile(HilfeSatz.GRUPPE_SPIELE, 1L, Einsatz.keine(),
                        "&#edf1f3Kleine Spiele in Altfurt"),
                new Zeile(HilfeSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bAlle Befehle des Freimarkenbundes"),
                new Zeile(HilfeSatz.GRUPPE_GRUND, 1L, Einsatz.keine(),
                        "&#edf1f3Grund und Bauen"),
                new Zeile(HilfeSatz.GRUPPE_GELD, 1L, Einsatz.keine(),
                        "&#edf1f3Geld und Handel"),
                new Zeile(HilfeSatz.GRUPPE_SELBST, 1L, Einsatz.keine(),
                        "&#edf1f3Rang und Beruf"),
                new Zeile(HilfeSatz.GRUPPE_REISEN, 1L, Einsatz.keine(),
                        "&#edf1f3Reisen und Treffen"),
                new Zeile(HilfeSatz.GRUPPE_WELTEN, 1L, Einsatz.keine(),
                        "&#edf1f3Eigene Welten"),
                new Zeile(HilfeSatz.GRUPPE_BUND, 1L, Einsatz.keine(),
                        "&#edf1f3Der Bund"),
                new Zeile(HilfeSatz.ZEILE, 1L, Einsatz.von("befehl", "parzelle")
                        .mit("beschreibung", "Parzellen nehmen, ansehen und verwalten"),
                        "&#e3c57e/parzelle&#6e7a82 - &#a5b4bfParzellen nehmen, ansehen und verwalten"),
                new Zeile(HilfeSatz.FUSS, 1L, Einsatz.keine(),
                        "&#6e7a82Jeder Befehl ohne Zusatz zeigt, was er kann."),
                // Das Mini-Wiki und /wiki [10.12.2026, F32].
                new Zeile(HilfeSatz.WIKI_LINK, 1L, Einsatz.von("adresse", "https://w.example/wiki"),
                        "&#c6a15bDas Wiki des Freimarkenbundes: &#edf1f3https://w.example/wiki"),
                new Zeile(HilfeSatz.WIKI_SEITE, 1L, Einsatz.von("name", "Reisen")
                        .mit("adresse", "https://w.example/wiki/reisen"),
                        "&#c6a15bReisen im Wiki: &#edf1f3https://w.example/wiki/reisen"),
                new Zeile(HilfeSatz.UNBEKANNT, 1L, Einsatz.von("themen", "geld, reisen"),
                        "&#d9564dDieses Thema gibt es nicht.&#a5b4bf Themen: geld, reisen"),
                new Zeile(HilfeSatz.KLICK_OEFFNEN, 1L, Einsatz.keine(),
                        "&#6e7a82Anklicken oeffnet die Seite im Browser"),
                new Zeile(HilfeSatz.KLICK_THEMA, 1L, Einsatz.keine(),
                        "&#6e7a82Anklicken zeigt es hier im Chat"),
                new Zeile(HilfeSatz.KLICK_BEFEHL, 1L, Einsatz.keine(),
                        "&#6e7a82Anklicken setzt den Befehl in die Eingabe"),
                new Zeile(HilfeSatz.UEBERSICHT_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bHilfe - klick ein Thema an"),
                new Zeile(HilfeSatz.UEBERSICHT_THEMA, 1L, Einsatz.von("name", "Reisen"),
                        "&#6e7a82 - &#e3c57eReisen"),
                new Zeile(HilfeSatz.UEBERSICHT_WIKI, 1L, Einsatz.von("adresse", "https://w.example/wiki"),
                        "&#a5b4bfAlles ausfuehrlich: &#edf1f3https://w.example/wiki"),
                new Zeile(HilfeSatz.UEBERSICHT_BEFEHLE, 1L, Einsatz.keine(),
                        "&#6e7a82Alle Befehle auf einen Blick: &#e3c57e/hilfe befehle"),
                new Zeile(HilfeSatz.THEMA_KOPF, 1L, Einsatz.von("name", "Reisen"),
                        "&#c6a15bReisen"),
                new Zeile(HilfeSatz.THEMA_WIKI, 1L, Einsatz.von("adresse", "https://w.example/wiki/reisen"),
                        "&#a5b4bfMehr im Wiki: &#edf1f3https://w.example/wiki/reisen"),

                // DAS HAUPTMENUE [Schritt 13 Teil B]. Jeder dieser Saetze geht
                // in einen GEGENSTAND und nicht in den Chat - der Anzeigename
                // und die Zeile darunter. Das Bild ist trotzdem dasselbe: Es
                // ist derselbe Component, nur an einer anderen Stelle des
                // Fensters. Paper uebersetzt Gegenstandsnamen nicht (Plan
                // 11.3), darum loest Menuehand jeden hier auf.

                new Zeile(MenueSatz.TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bDer Freimarkenbund"),
                new Zeile(MenueSatz.KLICK, 1L, Einsatz.von("befehl", "parzelle"),
                        "&#6e7a82Klick: /parzelle"),
                new Zeile(MenueSatz.KEINE_KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/menu zeigt ein Menue - auf der Konsole gibt es keines."),
                new Zeile(MenueSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Menue liess sich nicht oeffnen&#a5b4bf - der Grund steht im "
                        + "Serverprotokoll."),
                new Zeile(MenueSatz.PARZELLE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDeine Parzellen"),
                new Zeile(MenueSatz.PARZELLE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfGrund nehmen, ansehen, Mitbauer eintragen"),
                new Zeile(MenueSatz.MARK_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDein Guthaben"),
                new Zeile(MenueSatz.MARK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKontostand, Verlauf, Goldmark tauschen"),
                new Zeile(MenueSatz.RANG_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDein Rang"),
                new Zeile(MenueSatz.RANG_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWelche Stufe du hast - und was zur naechsten fehlt"),
                new Zeile(MenueSatz.BERUF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDein Beruf"),
                new Zeile(MenueSatz.BERUF_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfBeruf waehlen, ansehen, aufgeben"),
                new Zeile(MenueSatz.MARKT_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDer Bundesmarkt"),
                new Zeile(MenueSatz.MARKT_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWas der Bund ankauft, und zu welchem Preis"),
                new Zeile(MenueSatz.LADEN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDie Markthalle"),
                new Zeile(MenueSatz.LADEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfEinen Laden mieten, verlaengern, kuendigen"),
                new Zeile(MenueSatz.FREISTADT_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDie Freistaedte"),
                new Zeile(MenueSatz.FREISTADT_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfStaedte ansehen, gruenden, Grundstuecke kaufen"),
                new Zeile(MenueSatz.WERDER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bHafenwerder"),
                new Zeile(MenueSatz.WERDER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfEine Meerinsel nehmen und sichern"),
                new Zeile(MenueSatz.WOLKE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bWolkenwerder"),
                new Zeile(MenueSatz.WOLKE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDeine Wolkeninsel, ihr Biom und die Herausforderungen"),
                new Zeile(MenueSatz.HILFE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bHilfe"),
                new Zeile(MenueSatz.HILFE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfThemen zum Anklicken, dazu alle Befehle"),
                new Zeile(MenueSatz.REGELN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDie Regeln"),
                new Zeile(MenueSatz.REGELN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWas auf diesem Server gilt"),
                new Zeile(MenueSatz.WIKI_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDas Wiki"),
                new Zeile(MenueSatz.WIKI_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Link auf das Spieler-Wiki im Chat"),

                // DIE WECHSELSTUBE [Schritt 12 Teil F]. Die Betraege kommen ueber
                // sprache.betrag und sprache.goldmark aus der Datei - und das ist hier
                // mehr als Bequemlichkeit: Die zwei Waehrungen sind im Programm beide
                // ein long, und eine verwechselte Zeile zeigte "12 Mark", wo einer 12
                // Goldmark hat. Steht in einem Bild unten die falsche Einheit, ist diese
                // Probe rot.
                new Zeile(MarkSatz.TAUSCH_KOPF, 1L, Einsatz.keine(), "&#c6a15bWechselstube"),
                new Zeile(MarkSatz.TAUSCH_STAND, 1L,
                        Einsatz.von("betrag", sprache.goldmark(12L)), "&#a5b4bfDu hast &#c6a15b12 Goldmark&#a5b4bf."),
                new Zeile(MarkSatz.TAUSCH_KURSE, 1L,
                        Einsatz.von("kauf", sprache.betrag(1_000L))
                                .mit("verkauf", sprache.betrag(800L)), "&#a5b4bfEine Goldmark kostet &#c6a15b1.000 Mark&#a5b4bf und bringt &#c6a15b800 Mark&#a5b4bf zurueck."),
                new Zeile(MarkSatz.TAUSCH_FREI, 1L,
                        Einsatz.von("anzahl", sprache.goldmark(12L))
                                .mit("betrag", sprache.betrag(10_000L)), "&#a5b4bfHeute kannst du noch &#c6a15b12 Goldmark&#a5b4bf zurueckwechseln (10.000 Mark)."),
                new Zeile(MarkSatz.TAUSCH_ZU, 1L, Einsatz.keine(), "&#a5b4bfDer Rueckweg in Mark ist geschlossen."),
                new Zeile(MarkSatz.TAUSCH_HILFE, 1L, Einsatz.keine(), "&#6e7a82/mark tauschen kaufen 5 oder /mark tauschen verkaufen 5"),
                new Zeile(MarkSatz.TAUSCH_GEKAUFT, 1L,
                        Einsatz.von("goldmark", sprache.goldmark(3L))
                                .mit("mark", sprache.betrag(3_000L))
                                .mit("stand", sprache.goldmark(3L)), "&#73bf963 Goldmark fuer 3.000 Mark gekauft. Du hast jetzt 3 Goldmark."),
                new Zeile(MarkSatz.TAUSCH_VERKAUFT, 1L,
                        Einsatz.von("goldmark", sprache.goldmark(5L))
                                .mit("mark", sprache.betrag(4_000L))
                                .mit("stand", sprache.goldmark(0L)), "&#73bf965 Goldmark fuer 4.000 Mark zurueckgewechselt. Du hast jetzt 0 Goldmark."),
                new Zeile(MarkSatz.TAUSCH_ZU_WENIG_MARK, 1L,
                        Einsatz.von("preis", sprache.betrag(3_000L))
                                .mit("fehlt", sprache.betrag(1L)), "&#d9564dDas kostet 3.000 Mark - dir fehlen 1 Mark."),
                new Zeile(MarkSatz.TAUSCH_ZU_WENIG_GOLDMARK, 1L,
                        Einsatz.von("anzahl", sprache.goldmark(3L))
                                .mit("stand", sprache.goldmark(2L)), "&#d9564d3 Goldmark hast du nicht - du hast 2 Goldmark."),
                new Zeile(MarkSatz.TAUSCH_DECKEL_ERREICHT, 1L,
                        Einsatz.von("anzahl", sprache.goldmark(12L))
                                .mit("betrag", sprache.betrag(9_600L)), "&#d9564dHeute gehen nur noch 12 Goldmark (9.600 Mark) - der Wechseldeckel."),
                new Zeile(MarkSatz.TAUSCH_DECKEL_VOLL, 1L,
                        Einsatz.von("betrag", sprache.betrag(10_000L)), "&#d9564dHeute ist der Wechseldeckel von 10.000 Mark erreicht. Morgen wieder."),
                new Zeile(MarkSatz.TAUSCH_GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Kasse hat nicht geantwortet. Es ist nichts passiert."),

                // DAS MUENZHAUS [Schritt 12 Teil G]. Dieselbe Strenge wie bei der
                // Wechselstube darueber, und aus demselben Grund: Die Preise sind
                // GOLDMARK, die Kurse sind MARK, und beides ist im Programm ein long.
                // Steht in einem Bild unten die falsche Einheit, ist diese Probe rot.
                //
                // Die NAMEN der Posten kommen ueber Muenzname aus der Datei - sie sind
                // der dritte Satz, der keinen Platz in einer Aufzaehlung hat, und damit
                // haengt auch die offene Familie an einer Bildprobe.
                //
                // Die GEZAEHLTEN Saetze stehen dreimal: mit 1, mit 2 und mit 0. Die Null
                // ist dabei kein Zierrat - sie waehlt die viele-Zeile, und ein Satz, der
                // nur mit 1 geprueft waere, koennte in seiner zweiten Zeile alles sagen.,
                new Zeile(MarkSatz.MUENZHAUS_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bMuenzhaus"),
                new Zeile(MarkSatz.MUENZHAUS_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfIm Muenzhaus wird gerade nichts verkauft."),
                new Zeile(MarkSatz.MUENZHAUS_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Katalog ist leer."),
                new Zeile(MarkSatz.MUENZHAUS_ZEILE, 1L,
                        Einsatz.von("name", sprache.wort(new Muenzname("kuerbishut"), Einsatz.keine()))
                                .mit("preis", sprache.goldmark(2L))
                                .mit("inhalt", "1x carved_pumpkin"), "&#a5b4bf- &#edf1f3Kuerbishut&#a5b4bf fuer &#c6a15b2 Goldmark&#a5b4bf: 1x carved_pumpkin"),
                new Zeile(MarkSatz.MUENZHAUS_ZEILE_ZU_TEUER, 1L,
                        Einsatz.von("name", sprache.wort(new Muenzname("kuerbishut"), Einsatz.keine()))
                                .mit("preis", sprache.goldmark(2L))
                                .mit("inhalt", "1x carved_pumpkin"), "&#6e7a82- Kuerbishut fuer 2 Goldmark: 1x carved_pumpkin"),
                new Zeile(MarkSatz.MUENZHAUS_ZEILE_GESPERRT, 1L,
                        Einsatz.von("name", sprache.wort(new Muenzname("blumenkiste"), Einsatz.keine()))
                                .mit("preis", sprache.goldmark(2L))
                                .mit("inhalt", "16x rose_bush, 16x peony"), "&#6e7a82- Blumenkiste fuer 2 Goldmark: 16x rose_bush, 16x peony (noch nicht frei)"),
                new Zeile(MarkSatz.MUENZHAUS_HILFE, 1L, Einsatz.keine(),
                        "&#6e7a82/mark muenzhaus kaufen [posten] - Verlauf: /mark muenzhaus verlauf"),
                new Zeile(MarkSatz.MUENZHAUS_FRAGE, 1L,
                        Einsatz.von("name", sprache.wort(new Muenzname("kuerbishut"), Einsatz.keine()))
                                .mit("posten", "kuerbishut")
                                .mit("preis", sprache.goldmark(2L))
                                .mit("inhalt", "1x carved_pumpkin")
                                .mit("danach", sprache.goldmark(8L)), "&#e3c57eKuerbishut kostet 2 Goldmark und bringt 1x carved_pumpkin. Danach haettest du 8 Goldmark.\n&#a5b4bfZum Kaufen: /mark muenzhaus kaufen kuerbishut bestaetigen"),
                new Zeile(MarkSatz.MUENZHAUS_GEKAUFT, 1L,
                        Einsatz.von("name", sprache.wort(new Muenzname("kuerbishut"), Einsatz.keine()))
                                .mit("inhalt", "1x carved_pumpkin")
                                .mit("preis", sprache.goldmark(2L))
                                .mit("stand", sprache.goldmark(8L)), "&#73bf96Kuerbishut gekauft fuer 2 Goldmark: 1x carved_pumpkin. Du hast jetzt 8 Goldmark."),
                new Zeile(MarkSatz.MUENZHAUS_UNBEKANNT, 1L, Einsatz.von("posten", "kuerbishu"),
                        "&#d9564dDen Posten \"kuerbishu\" gibt es im Katalog nicht."),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_FEHLT, 1L, Einsatz.von("name", sprache.wort(new Muenzname("blumenkiste"), Einsatz.keine())),
                        "&#d9564dBlumenkiste ist noch nicht frei fuer dich. Dafuer brauchst du:"),
                new Zeile(MarkSatz.MUENZHAUS_ZU_WENIG, 1L,
                        Einsatz.von("preis", sprache.goldmark(5L))
                                .mit("stand", sprache.goldmark(2L))
                                .mit("fehlt", sprache.goldmark(3L)), "&#d9564dDas kostet 5 Goldmark - du hast 2 Goldmark, dir fehlen 3 Goldmark."),
                new Zeile(MarkSatz.MUENZHAUS_ZU_WENIG_GEAENDERT, 1L,
                        Einsatz.von("preis", sprache.goldmark(5L)), "&#d9564dDas kostet 5 Goldmark - dein Goldmarkstand hat sich eben geaendert und reichte nicht. Nichts gebucht; versuch es noch einmal."),
                new Zeile(MarkSatz.MUENZHAUS_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Muenzhaus hat nicht geantwortet - es ist nichts passiert."),
                new Zeile(MarkSatz.MUENZHAUS_ERSTATTET, 1L, Einsatz.keine(),
                        "&#d9564dDas Muenzhaus konnte nicht alles liefern - bezahlt hast du nichts."),
                new Zeile(MarkSatz.MUENZHAUS_VERLAUF_KOPF, 1L, Einsatz.von("betrag", sprache.goldmark(12L)),
                        "&#c6a15bGoldmark: 12 Goldmark"),
                new Zeile(MarkSatz.MUENZHAUS_VERLAUF_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfNoch keine Goldmark bewegt. Mit /mark tauschen kaufen 5 geht es los."),
                new Zeile(MarkSatz.MUENZHAUS_KEIN_PLATZ, 1L, Einsatz.von("stueck", "1"),
                        "&#d9564dIn deinem Rucksack fehlt Platz fuer 1 Stueck - es ist nichts passiert."),
                new Zeile(MarkSatz.MUENZHAUS_KEIN_PLATZ, 2L, Einsatz.von("stueck", "2"),
                        "&#d9564dIn deinem Rucksack fehlt Platz fuer 2 Stueck - es ist nichts passiert."),
                new Zeile(MarkSatz.MUENZHAUS_KEIN_PLATZ, 0L, Einsatz.von("stueck", "0"),
                        "&#d9564dIn deinem Rucksack fehlt Platz fuer 0 Stueck - es ist nichts passiert."),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_TAETIGE_STUNDEN, 1L, Einsatz.von("zahl", "1"),
                        "&#a5b4bf- 1 Stunde taetige Zeit"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_TAETIGE_STUNDEN, 2L, Einsatz.von("zahl", "2"),
                        "&#a5b4bf- 2 Stunden taetige Zeit"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_TAETIGE_STUNDEN, 0L, Einsatz.von("zahl", "0"),
                        "&#a5b4bf- 0 Stunden taetige Zeit"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_ANWESENHEIT_STUNDEN, 1L, Einsatz.von("zahl", "1"),
                        "&#a5b4bf- 1 Stunde auf dem Server"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_ANWESENHEIT_STUNDEN, 2L, Einsatz.von("zahl", "2"),
                        "&#a5b4bf- 2 Stunden auf dem Server"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_ANWESENHEIT_STUNDEN, 0L, Einsatz.von("zahl", "0"),
                        "&#a5b4bf- 0 Stunden auf dem Server"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_PARZELLEN, 1L, Einsatz.von("zahl", "1"),
                        "&#a5b4bf- 1 eigene Parzelle"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_PARZELLEN, 2L, Einsatz.von("zahl", "2"),
                        "&#a5b4bf- 2 eigene Parzellen"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_PARZELLEN, 0L, Einsatz.von("zahl", "0"),
                        "&#a5b4bf- 0 eigene Parzellen"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_BERUF, 1L, Einsatz.von("zahl", "1"),
                        "&#a5b4bf- 1 gewaehlter Beruf"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_BERUF, 2L, Einsatz.von("zahl", "2"),
                        "&#a5b4bf- 2 gewaehlte Berufe"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_BERUF, 0L, Einsatz.von("zahl", "0"),
                        "&#a5b4bf- 0 gewaehlte Berufe"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_GUTHABEN, 1L, Einsatz.von("zahl", sprache.betrag(1L)),
                        "&#a5b4bf- 1 Mark auf dem Konto"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_GUTHABEN, 2L, Einsatz.von("zahl", sprache.betrag(2L)),
                        "&#a5b4bf- 2 Mark auf dem Konto"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_GUTHABEN, 0L, Einsatz.von("zahl", sprache.betrag(0L)),
                        "&#a5b4bf- 0 Mark auf dem Konto"),
                // Der Rundgang [21.11.2026] - eine Frage mit ja oder nein. Die
                // Einzahlform nennt die 1 ausgeschrieben, wie beim Beruf; die Mehrzahl
                // liest im Betrieb niemand, muss aber dastehen.
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_RUNDGANG, 1L, Einsatz.von("zahl", 1L),
                        "&#a5b4bf- 1 abgeschlossener Rundgang durch Altfurt"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_RUNDGANG, 2L, Einsatz.von("zahl", 2L),
                        "&#a5b4bf- 2 abgeschlossene Rundgaenge"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_RUNDGANG, 0L, Einsatz.von("zahl", 0L),
                        "&#a5b4bf- 0 abgeschlossene Rundgaenge"),

                // ------------------------------------------------------------
                // SCHRITT 16a TEIL A: DIE TEAMROLLEN
                //
                // Betreibertexte, und darum ist diese Tafel hier besonders wichtig:
                // Ein Spieler meldet eine verrutschte Spalte, ein Betreiber sieht sie
                // einmal und tippt weiter.
                // ------------------------------------------------------------
                new Zeile(TeamSatz.KOPF, 1L, Einsatz.keine(), "&#c6a15bDas Team des Freimarkenbunds"),
                new Zeile(TeamSatz.ZEILE, 1L, Einsatz.von("spieler", "Anna")
                        .mit("rollen", "Moderator, Baumeister"), "&#a5b4bf  Anna - &#edf1f3Moderator, Baumeister"),
                new Zeile(TeamSatz.LEER, 1L, Einsatz.keine(), "&#6e7a82Niemand hat eine Teamrolle. Vergeben wird eine mit /team gib - welche es gibt, zeigt /team rollen."),
                new Zeile(TeamSatz.ROLLEN_KOPF, 1L, Einsatz.keine(), "&#c6a15bDie Teamrollen dieses Servers"),
                // GEZAEHLT: ein Recht ist nicht zwei. Die Null steht mit dabei, wie
                // ueberall in dieser Tafel - eine Rolle ohne Rechte ist erlaubt, und
                // Teamwerte.ungereimtheiten meldet sie, statt sie zu verbieten.
                new Zeile(TeamSatz.ROLLEN_ZEILE, 1L, Einsatz.von("rolle", "Helfer")
                        .mit("rechte", 1L), "&#a5b4bf  &#edf1f3Helfer&#a5b4bf &#6e7a82- 1 Recht"),
                new Zeile(TeamSatz.ROLLEN_ZEILE, 2L, Einsatz.von("rolle", "Moderator")
                        .mit("rechte", 4L), "&#a5b4bf  &#edf1f3Moderator&#a5b4bf &#6e7a82- 4 Rechte"),
                new Zeile(TeamSatz.ROLLEN_ZEILE, 0L, Einsatz.von("rolle", "Pfoertner")
                        .mit("rechte", 0L), "&#a5b4bf  &#edf1f3Pfoertner&#a5b4bf &#6e7a82- 0 Rechte"),
                new Zeile(TeamSatz.ROLLEN_LEER, 1L, Einsatz.keine(), "&#e3c57eDieser Server hat keine Teamrollen eingetragen. Sie stehen in der config.yml unter team.rollen."),
                new Zeile(TeamSatz.ZEIGEN_KOPF, 1L, Einsatz.von("spieler", "Anna"),
                        "&#c6a15bDie Teamrollen von Anna"),
                new Zeile(TeamSatz.ZEIGEN_ZEILE, 1L, Einsatz.von("rolle", "Moderator")
                        .mit("seit", "24.11.2026 12:00").mit("von", "Bert"), "&#a5b4bf  &#edf1f3Moderator&#a5b4bf &#6e7a82- seit 24.11.2026 12:00, von Bert"),
                // Die Zeile, die den Befehl rechtfertigt: Die Rolle steht in der
                // Datenbank, aber nicht mehr in der config.yml - sie gibt KEINE Rechte.
                new Zeile(TeamSatz.ZEIGEN_UNBEKANNT, 1L,
                        Einsatz.von("rolle", "hausmeister"), "&#d9564d    Die config.yml kennt \"hausmeister\" nicht mehr - diese Rolle gibt KEINE Rechte. Entweder wieder eintragen oder mit /team nimm abnehmen."),
                new Zeile(TeamSatz.ZEIGEN_LEER, 1L, Einsatz.von("spieler", "Anna"),
                        "&#6e7a82Anna hat keine Teamrolle."),
                new Zeile(TeamSatz.VERGEBEN, 1L, Einsatz.von("spieler", "Anna")
                        .mit("rolle", "Moderator"), "&#73bf96Anna ist jetzt Moderator."),
                new Zeile(TeamSatz.HATTE_SCHON, 1L, Einsatz.von("spieler", "Anna")
                        .mit("rolle", "Moderator"), "&#e3c57eAnna ist schon Moderator - es ist nichts passiert."),
                new Zeile(TeamSatz.GENOMMEN, 1L, Einsatz.von("spieler", "Anna")
                        .mit("rolle", "Moderator"), "&#73bf96Anna ist nicht mehr Moderator."),
                new Zeile(TeamSatz.HATTE_NICHT, 1L, Einsatz.von("spieler", "Anna")
                        .mit("rolle", "Moderator"), "&#e3c57eAnna ist nicht Moderator - es ist nichts passiert."),
                new Zeile(TeamSatz.GENOMMEN_UNBEKANNT, 1L, Einsatz.von("spieler", "Anna")
                        .mit("rolle", "hausmeister"), "&#73bf96Anna ist nicht mehr hausmeister. &#6e7a82Diese Rolle stand nur noch in der Datenbank."),
                new Zeile(TeamSatz.UNBEKANNTE_ROLLE, 1L,
                        Einsatz.von("rolle", "moderaator")
                                .mit("rollen", "Helfer, Moderator, Verwalter"), "&#d9564dDie Rolle \"moderaator\" gibt es nicht. &#6e7a82Es gibt: Helfer, Moderator, Verwalter"),
                // DER RIEGEL: Die Absage nennt die fehlenden Rechte VOLLSTAENDIG - wer
                // eine Vollmacht weitergeben will, die er nicht hat, soll lesen, welche
                // das ist.
                new Zeile(TeamSatz.ZU_WENIG_RECHTE, 1L, Einsatz.von("rolle", "Verwalter")
                        .mit("fehlende", "freimarken.besitz, freimarken.verwalten"),
                        "&#d9564dDu kannst \"Verwalter\" nicht vergeben oder entziehen - dir fehlen Rechte, die diese Rolle gibt: &#6e7a82freimarken.besitz, freimarken.verwalten"),
                new Zeile(TeamSatz.KEIN_TEAM, 1L, Einsatz.keine(), "&#e3c57eDieser Server hat keine Teamrollen eingetragen - es gibt nichts zu vergeben. Sie stehen in der config.yml unter team.rollen."),
                new Zeile(TeamSatz.UNBEKANNTER_SPIELER, 1L,
                        Einsatz.von("name", "Annna"), "&#d9564dDen Spieler \"Annna\" kennt dieser Server nicht."),
                // ------------------------------------------------------------
                // SCHRITT 16a TEIL C: MELDEN UND BEARBEITEN
                //
                // ZWEI Leserschaften, und darum ist diese Tafel hier doppelt wichtig:
                // Die Saetze unter melden. liest ein Spieler im Augenblick eines
                // Vorfalls, die unter meldung. ein Moderator in einer Liste. Eine
                // verrutschte Spalte in der Liste sieht er einmal und tippt weiter; eine
                // kaputte Absage an den Melder kostet die naechste Meldung.
                // ------------------------------------------------------------
                new Zeile(MeldeSatz.ANGELEGT, 1L, Einsatz.von("nummer", 7L)
                        .mit("spieler", "Bert"), "&#73bf96Deine Meldung zu Bert ist aufgenommen (Nummer 7). &#6e7a82Ein Moderator sieht sie sich an - du bekommst Bescheid."),
                new Zeile(MeldeSatz.AUS, 1L, Einsatz.keine(), "&#e3c57eAuf diesem Server wird nicht gemeldet."),
                // GEZAEHLT: eine Sekunde ist nicht zwei. Die Null steht mit dabei, wie
                // ueberall in dieser Tafel - sie kann nicht eintreten (Meldebuch gibt
                // ABKLINGZEIT nur mit Restzeit > 0, und sein Entscheid klagt sonst), und
                // genau darum ist sie aufzuschreiben: Wer den Riegel herausnimmt, sieht
                // hier, was der Spieler dann liest.
                new Zeile(MeldeSatz.ABKLINGZEIT, 1L, Einsatz.von("sekunden", 1L), "&#e3c57eNoch 1 Sekunde, dann kannst du wieder melden."),
                new Zeile(MeldeSatz.ABKLINGZEIT, 2L, Einsatz.von("sekunden", 40L),
                        "&#e3c57eNoch 40 Sekunden, dann kannst du wieder melden."),
                new Zeile(MeldeSatz.ABKLINGZEIT, 0L, Einsatz.von("sekunden", 0L), "&#e3c57eNoch 0 Sekunden, dann kannst du wieder melden."),
                new Zeile(MeldeSatz.ZU_VIELE_OFFENE, 1L, Einsatz.von("grenze", 1L),
                        "&#e3c57eDu hast schon 1 unerledigte Meldung. Sobald sie bearbeitet ist, kannst du wieder melden."),
                new Zeile(MeldeSatz.ZU_VIELE_OFFENE, 2L, Einsatz.von("grenze", 3L),
                        "&#e3c57eDu hast schon 3 unerledigte Meldungen. Sobald eine davon bearbeitet ist, kannst du wieder melden."),
                new Zeile(MeldeSatz.ZU_VIELE_OFFENE, 0L, Einsatz.von("grenze", 0L),
                        "&#e3c57eDu hast schon 0 unerledigte Meldungen. Sobald eine davon bearbeitet ist, kannst du wieder melden."),
                new Zeile(MeldeSatz.SELBST, 1L, Einsatz.keine(), "&#d9564dDich selbst kannst du nicht melden."),
                new Zeile(MeldeSatz.GRUND_ZU_KURZ, 1L, Einsatz.von("mindestens", 1L),
                        "&#d9564dSchreib dazu, was passiert ist - mindestens 1 Zeichen."),
                new Zeile(MeldeSatz.GRUND_ZU_KURZ, 2L, Einsatz.von("mindestens", 3L),
                        "&#d9564dSchreib dazu, was passiert ist - mindestens 3 Zeichen."),
                new Zeile(MeldeSatz.GRUND_ZU_KURZ, 0L, Einsatz.von("mindestens", 0L),
                        "&#d9564dSchreib dazu, was passiert ist - mindestens 0 Zeichen."),
                new Zeile(MeldeSatz.GRUND_ZU_LANG, 1L, Einsatz.von("hoechstens", 1L),
                        "&#d9564dDas ist zu lang - hoechstens 1 Zeichen."),
                new Zeile(MeldeSatz.GRUND_ZU_LANG, 2L, Einsatz.von("hoechstens", 256L),
                        "&#d9564dDas ist zu lang - hoechstens 256 Zeichen."),
                new Zeile(MeldeSatz.GRUND_ZU_LANG, 0L, Einsatz.von("hoechstens", 0L),
                        "&#d9564dDas ist zu lang - hoechstens 0 Zeichen."),
                new Zeile(MeldeSatz.GRUND_ZEICHEN, 1L, Einsatz.keine(), "&#d9564dIn deinem Grund steht ein Zeichen, das dort nicht hingehoert. Schreib ihn in gewoehnlichen Worten."),
                new Zeile(MeldeSatz.UNBEKANNTER_SPIELER, 1L,
                        Einsatz.von("name", "Berrt"), "&#d9564dDen Spieler Berrt kennt dieser Server nicht."),
                new Zeile(MeldeSatz.NUR_SPIELER, 1L, Einsatz.keine(), "&#d9564dMelden kann ein Spieler - eine Meldung haelt den Ort fest, und die Konsole steht nirgends."),
                new Zeile(MeldeSatz.GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Meldung konnte nicht aufgenommen werden - versuch es noch einmal."),
                new Zeile(MeldeSatz.ANSAGE, 1L, Einsatz.von("nummer", 7L)
                        .mit("melder", "Anna").mit("betroffener", "Bert")
                        .mit("grund", "baut auf meiner Parzelle"), "&#e3c57eNeue Meldung 7: &#a5b4bfAnna meldet Bert - baut auf meiner Parzelle&#e3c57e &#6e7a82/meldung 7"),
                new Zeile(MeldeSatz.ANTWORT_KOPF, 1L, Einsatz.von("anzahl", 1L), "&#c6a15bEs gibt eine Antwort auf deine Meldung:"),
                new Zeile(MeldeSatz.ANTWORT_KOPF, 2L, Einsatz.von("anzahl", 3L), "&#c6a15bEs gibt 3 Antworten auf deine Meldungen:"),
                new Zeile(MeldeSatz.ANTWORT_KOPF, 0L, Einsatz.von("anzahl", 0L), "&#c6a15bEs gibt 0 Antworten auf deine Meldungen:"),
                new Zeile(MeldeSatz.ANTWORT_ABGESCHLOSSEN, 1L, Einsatz.von("nummer", 7L)
                        .mit("betroffener", "Bert").mit("vermerk", "angesprochen"),
                        "&#73bf96  Meldung 7 (Bert): bearbeitet. &#a5b4bfangesprochen"),
                new Zeile(MeldeSatz.ANTWORT_ABGEWIESEN, 1L, Einsatz.von("nummer", 7L)
                        .mit("betroffener", "Bert").mit("vermerk", "nichts gefunden"),
                        "&#e3c57e  Meldung 7 (Bert): kein Verstoss. &#a5b4bfnichts gefunden"),
                new Zeile(MeldeSatz.LISTE_KOPF, 1L, Einsatz.von("anzahl", 1L), "&#c6a15b1 offene Meldung"),
                new Zeile(MeldeSatz.LISTE_KOPF, 2L, Einsatz.von("anzahl", 4L), "&#c6a15b4 offene Meldungen"),
                new Zeile(MeldeSatz.LISTE_KOPF, 0L, Einsatz.von("anzahl", 0L), "&#c6a15b0 offene Meldungen"),
                new Zeile(MeldeSatz.LISTE_ZEILE, 1L, Einsatz.von("nummer", 7L)
                        .mit("melder", "Anna").mit("betroffener", "Bert")
                        .mit("grund", "baut auf meiner Parzelle")
                        .mit("alter", "vor 3 Std.").mit("stand", "offen"), "&#a5b4bf  &#edf1f37&#a5b4bf Anna an Bert: baut auf meiner Parzelle &#6e7a82(vor 3 Std., offen)"),
                new Zeile(MeldeSatz.LISTE_LEER, 1L, Einsatz.keine(), "&#6e7a82Es liegt keine Meldung an."),
                new Zeile(MeldeSatz.LISTE_HINWEIS, 1L, Einsatz.keine(), "&#6e7a82/meldung NUMMER zeigt sie, dahinter annehmen, zurueckgeben, abschliessen, abweisen oder hin"),
                new Zeile(MeldeSatz.ZEIGEN_KOPF, 1L, Einsatz.von("nummer", 7L)
                        .mit("stand", "in Arbeit"), "&#c6a15bMeldung 7 &#6e7a82(in Arbeit)"),
                new Zeile(MeldeSatz.ZEIGEN_WER, 1L, Einsatz.von("melder", "Anna")
                        .mit("betroffener", "Bert").mit("alter", "vor 3 Std."), "&#a5b4bf  Anna meldet Bert &#6e7a82- vor 3 Std."),
                new Zeile(MeldeSatz.ZEIGEN_GRUND, 1L,
                        Einsatz.von("grund", "baut auf meiner Parzelle"), "&#a5b4bf  baut auf meiner Parzelle"),
                new Zeile(MeldeSatz.ZEIGEN_ORT, 1L, Einsatz.von("welt", "altfurt")
                        .mit("x", 10).mit("y", -60).mit("z", -20).mit("nummer", 7L),
                        "&#6e7a82  Ort: altfurt 10/-60/-20 - /meldung 7 hin"),
                new Zeile(MeldeSatz.ZEIGEN_BEARBEITER, 1L,
                        Einsatz.von("bearbeiter", "Chef"), "&#6e7a82  In Arbeit bei Chef"),
                new Zeile(MeldeSatz.ZEIGEN_VERMERK, 1L,
                        Einsatz.von("vermerk", "angesprochen"), "&#6e7a82  Vermerk: angesprochen"),
                new Zeile(MeldeSatz.GENOMMEN, 1L, Einsatz.von("nummer", 7L), "&#73bf96Meldung 7 ist jetzt bei dir."),
                new Zeile(MeldeSatz.SCHON_GENOMMEN, 1L, Einsatz.von("nummer", 7L)
                        .mit("bearbeiter", "Chef"), "&#e3c57eMeldung 7 hat schon Chef."),
                new Zeile(MeldeSatz.ZURUECKGEGEBEN, 1L, Einsatz.von("nummer", 7L), "&#73bf96Meldung 7 ist wieder offen."),
                new Zeile(MeldeSatz.NICHT_IN_ARBEIT, 1L, Einsatz.von("nummer", 7L), "&#e3c57eMeldung 7 ist offen - es gibt nichts zurueckzugeben."),
                new Zeile(MeldeSatz.ABGESCHLOSSEN, 1L, Einsatz.von("nummer", 7L)
                        .mit("melder", "Anna"), "&#73bf96Meldung 7 ist abgeschlossen - Anna bekommt Bescheid."),
                new Zeile(MeldeSatz.ABGEWIESEN, 1L, Einsatz.von("nummer", 7L)
                        .mit("melder", "Anna"), "&#73bf96Meldung 7 ist abgewiesen - Anna bekommt Bescheid."),
                new Zeile(MeldeSatz.SCHON_ERLEDIGT, 1L, Einsatz.von("nummer", 7L)
                        .mit("stand", "abgeschlossen"), "&#e3c57eMeldung 7 ist schon abgeschlossen."),
                new Zeile(MeldeSatz.UNBEKANNT, 1L, Einsatz.von("nummer", 99L), "&#d9564dEine Meldung mit der Nummer 99 gibt es nicht."),
                new Zeile(MeldeSatz.VERMERK_ZU_LANG, 1L,
                        Einsatz.von("hoechstens", 1L), "&#d9564dDer Vermerk ist zu lang - hoechstens 1 Zeichen."),
                new Zeile(MeldeSatz.VERMERK_ZU_LANG, 2L,
                        Einsatz.von("hoechstens", 256L), "&#d9564dDer Vermerk ist zu lang - hoechstens 256 Zeichen."),
                new Zeile(MeldeSatz.VERMERK_ZU_LANG, 0L,
                        Einsatz.von("hoechstens", 0L), "&#d9564dDer Vermerk ist zu lang - hoechstens 0 Zeichen."),
                new Zeile(MeldeSatz.HIN_UNTERWEGS, 1L, Einsatz.von("nummer", 7L)
                        .mit("welt", "altfurt"), "&#73bf96Unterwegs zum Ort von Meldung 7 in altfurt."),
                new Zeile(MeldeSatz.HIN_WELT_FEHLT, 1L, Einsatz.von("welt", "kornmark"),
                        "&#d9564dDie Welt kornmark gibt es nicht mehr - dorthin fuehrt kein Weg."),
                new Zeile(MeldeSatz.NUR_SPIELER_MODERATION, 1L, Einsatz.keine(), "&#d9564dDas kann ein Spieler - von der Konsole geht es nicht."),
                new Zeile(MeldeSatz.MODERATION_GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Meldungen antworten gerade nicht - es ist nichts passiert."),
                new Zeile(TeamSatz.GESTOERT, 1L, Einsatz.keine(), "&#d9564dDie Teamrollen antworten gerade nicht - es ist nichts passiert."),
                new Zeile(StrafSatz.VERHAENGT, 1L, Einsatz.von("nummer", 7L).mit("spieler", "Bert").mit("art", "Sperre").mit("dauer", "1 Std.").mit("grund", "Grief in Altfurt"),
                        "&#73bf96Bert: Sperre - 1 Std. (Nummer 7). &#a5b4bfGrief in Altfurt"),
                new Zeile(StrafSatz.VERHAENGT_OHNE_DAUER, 1L, Einsatz.von("nummer", 7L).mit("spieler", "Bert").mit("art", "Rauswurf").mit("grund", "Spam im Chat"),
                        "&#73bf96Bert: Rauswurf (Nummer 7). &#a5b4bfSpam im Chat"),
                new Zeile(StrafSatz.ANSAGE_OHNE_DAUER, 1L, Einsatz.von("spieler", "Bert").mit("art", "Rauswurf").mit("grund", "Spam im Chat"),
                        "&#e3c57eBert: Rauswurf. &#a5b4bfSpam im Chat"),
                new Zeile(StrafSatz.OHNE_RECHT, 1L, Einsatz.von("art", "Sperre"),
                        "&#d9564dFuer Sperre fehlt dir das Recht."),
                new Zeile(StrafSatz.OHNE_RECHT_DAUERHAFT, 1L, Einsatz.von("art", "Sperre").mit("hoechstens", "30 Tg."),
                        "&#d9564dFuer Sperre darfst du hoechstens 30 Tg. verhaengen. &#6e7a82Laenger oder dauerhaft kann ein Verwalter."),
                new Zeile(StrafSatz.OHNE_RECHT_TEAM, 1L, Einsatz.von("spieler", "Bert"),
                        "&#d9564dBert ist selbst im Team. &#6e7a82Das kann ein Verwalter entscheiden."),
                new Zeile(StrafSatz.OHNE_RECHT_AUFHEBEN, 1L, Einsatz.keine(),
                        "&#d9564dZum Aufheben fehlt dir das Recht."),
                new Zeile(StrafSatz.OHNE_RECHT_DAUERHAFT_AUFHEBEN, 1L, Einsatz.von("nummer", 7L),
                        "&#d9564dStrafe 7 ist zu schwer fuer dich - sie aufzuheben kann ein Verwalter."),
                new Zeile(StrafSatz.SELBST_AUFHEBEN, 1L, Einsatz.keine(),
                        "&#d9564dDeine eigene Strafe kannst du nicht aufheben."),
                new Zeile(StrafSatz.OHNE_RECHT_TEAM_AUFHEBEN, 1L, Einsatz.von("nummer", 7L),
                        "&#d9564dStrafe 7 trifft ein Teammitglied - sie aufzuheben kann ein Verwalter."),
                new Zeile(StrafSatz.SELBST, 1L, Einsatz.keine(),
                        "&#d9564dDich selbst kannst du nicht bestrafen."),
                new Zeile(StrafSatz.GRUND_ZU_KURZ, 1L, Einsatz.von("mindestens", 3),
                        "&#d9564dSchreib dazu, warum - mindestens 1 Zeichen."),
                new Zeile(StrafSatz.GRUND_ZU_KURZ, 2L, Einsatz.von("mindestens", 3),
                        "&#d9564dSchreib dazu, warum - mindestens 3 Zeichen."),
                new Zeile(StrafSatz.GRUND_ZU_KURZ, 0L, Einsatz.von("mindestens", 3),
                        "&#d9564dSchreib dazu, warum - mindestens 3 Zeichen."),
                new Zeile(StrafSatz.GRUND_ZU_LANG, 1L, Einsatz.von("hoechstens", 256),
                        "&#d9564dDer Grund ist zu lang - hoechstens 1 Zeichen."),
                new Zeile(StrafSatz.GRUND_ZU_LANG, 2L, Einsatz.von("hoechstens", 256),
                        "&#d9564dDer Grund ist zu lang - hoechstens 256 Zeichen."),
                new Zeile(StrafSatz.GRUND_ZU_LANG, 0L, Einsatz.von("hoechstens", 256),
                        "&#d9564dDer Grund ist zu lang - hoechstens 256 Zeichen."),
                new Zeile(StrafSatz.GRUND_ZEICHEN, 1L, Einsatz.keine(),
                        "&#d9564dIm Grund steht ein Zeichen, das dort nicht hingehoert. Schreib ihn in gewoehnlichen Worten."),
                new Zeile(StrafSatz.UNBEKANNTER_SPIELER, 1L, Einsatz.von("name", "Zora"),
                        "&#d9564dDen Spieler Zora kennt dieser Server nicht."),
                new Zeile(StrafSatz.UNBEKANNTE_DAUER, 1L, Einsatz.von("wort", "10").mit("beispiele", "10m, 1h, dauerhaft"),
                        "&#d9564d10 ist keine Dauer. &#6e7a82Zahl und Einheit, zum Beispiel: 10m, 1h, dauerhaft"),
                new Zeile(StrafSatz.SCHON_GESTRAFT, 1L, Einsatz.von("spieler", "Bert").mit("art", "Sperre").mit("nummer", 7L).mit("bis", "26.11.2026 12:00"),
                        "&#d9564dBert hat schon Sperre bis 26.11.2026 12:00 (Nummer 7). &#6e7a82Erst aufheben, dann neu verhaengen."),
                new Zeile(StrafSatz.UNBEKANNT, 1L, Einsatz.von("nummer", 99L),
                        "&#d9564dEine Strafe mit der Nummer 99 gibt es nicht."),
                new Zeile(StrafSatz.NICHT_FORTWIRKEND, 1L, Einsatz.von("nummer", 7L).mit("art", "Rauswurf"),
                        "&#e3c57eStrafe 7 ist ein Rauswurf - daran ist nichts aufzuheben."),
                new Zeile(StrafSatz.AUFGEHOBEN, 1L, Einsatz.von("nummer", 7L).mit("spieler", "Bert").mit("art", "Sperre"),
                        "&#73bf96Strafe 7 gegen Bert (Sperre) ist aufgehoben."),
                new Zeile(StrafSatz.SCHON_AUFGEHOBEN, 1L, Einsatz.von("nummer", 7L).mit("wer", "Anna"),
                        "&#e3c57eStrafe 7 hat Anna schon aufgehoben."),
                new Zeile(StrafSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas konnte nicht geschrieben werden - versuch es noch einmal."),
                new Zeile(StrafSatz.HINWEIS, 1L, Einsatz.von("arten", "stumm, rauswurf, bann"),
                        "&#c6a15b/strafe ARTEN SPIELER DAUER GRUND\n&#a5b4bfArten: stumm, rauswurf, bann\n&#6e7a82/strafe aufheben NUMMER GRUND - /strafe verlauf SPIELER - /bannliste"),
                new Zeile(StrafSatz.ANSAGE, 1L, Einsatz.von("spieler", "Bert").mit("art", "Sperre").mit("dauer", "1 Std.").mit("grund", "Grief in Altfurt"),
                        "&#e3c57eBert: Sperre - 1 Std.. &#a5b4bfGrief in Altfurt"),
                new Zeile(StrafSatz.ANSAGE_AUFHEBUNG, 1L, Einsatz.von("spieler", "Bert").mit("art", "Sperre").mit("grund", "Einspruch angenommen"),
                        "&#73bf96Bert ist wieder frei (Sperre). &#a5b4bfEinspruch angenommen"),
                new Zeile(StrafSatz.GETROFFEN_RAUSWURF, 1L, Einsatz.von("grund", "Spam im Chat").mit("wer", "Anna"),
                        "&#d9564dDu wurdest hinausgeworfen.\n&#a5b4bfSpam im Chat\n&#6e7a82von Anna"),
                new Zeile(StrafSatz.GETROFFEN_BANN, 1L, Einsatz.von("grund", "Grief in Altfurt").mit("bis", "26.11.2026 12:00").mit("dauer", "1 Std."),
                        "&#d9564dDu bist gesperrt bis 26.11.2026 12:00 (noch 1 Std.).\n&#a5b4bfGrief in Altfurt"),
                new Zeile(StrafSatz.GETROFFEN_BANN_DAUERHAFT, 1L, Einsatz.von("grund", "Grief in Altfurt"),
                        "&#d9564dDu bist dauerhaft gesperrt.\n&#a5b4bfGrief in Altfurt\n&#6e7a82Wenn du das fuer falsch haeltst, schreib uns."),
                new Zeile(StrafSatz.GETROFFEN_STUMM, 1L, Einsatz.von("grund", "Beleidigung").mit("dauer", "10 Min."),
                        "&#d9564dDu bist stummgeschaltet - noch 10 Min.. &#a5b4bfBeleidigung"),
                new Zeile(StrafSatz.GETROFFEN_STUMM_DAUERHAFT, 1L, Einsatz.von("grund", "Beleidigung"),
                        "&#d9564dDu bist dauerhaft stummgeschaltet. &#a5b4bfBeleidigung"),
                new Zeile(StrafSatz.GETROFFEN_BEFEHL, 1L, Einsatz.von("befehl", "msg").mit("grund", "Beleidigung").mit("dauer", "10 Min."),
                        "&#d9564dmsg ist gesperrt, solange du stumm bist - noch 10 Min.. &#a5b4bfBeleidigung"),
                new Zeile(StrafSatz.VERLAUF_KOPF, 1L, Einsatz.von("anzahl", 1).mit("spieler", "Bert"),
                        "&#c6a15b1 Strafe gegen Bert"),
                new Zeile(StrafSatz.VERLAUF_KOPF, 2L, Einsatz.von("anzahl", 2).mit("spieler", "Bert"),
                        "&#c6a15b2 Strafen gegen Bert"),
                new Zeile(StrafSatz.VERLAUF_KOPF, 0L, Einsatz.von("anzahl", 0).mit("spieler", "Bert"),
                        "&#c6a15b0 Strafen gegen Bert"),
                new Zeile(StrafSatz.VERLAUF_ZEILE, 1L, Einsatz.von("nummer", 7L).mit("art", "Sperre").mit("stand", "gilt").mit("wann", "25.11.2026 12:00").mit("grund", "Grief in Altfurt"),
                        "&#a5b4bf  7 Sperre (gilt) 25.11.2026 12:00 - Grief in Altfurt"),
                new Zeile(StrafSatz.VERLAUF_LEER, 1L, Einsatz.von("spieler", "Bert"),
                        "&#a5b4bfGegen Bert steht nichts."),
                new Zeile(StrafSatz.VERLAUF_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82/strafe aufheben NUMMER GRUND"),
                new Zeile(StrafSatz.BANNLISTE_KOPF, 1L, Einsatz.von("anzahl", 1),
                        "&#c6a15b1 Spieler ist gesperrt"),
                new Zeile(StrafSatz.BANNLISTE_KOPF, 2L, Einsatz.von("anzahl", 2),
                        "&#c6a15b2 Spieler sind gesperrt"),
                new Zeile(StrafSatz.BANNLISTE_KOPF, 0L, Einsatz.von("anzahl", 0),
                        "&#c6a15b0 Spieler sind gesperrt"),
                new Zeile(StrafSatz.BANNLISTE_ZEILE, 1L, Einsatz.von("spieler", "Bert").mit("bis", "26.11.2026 12:00").mit("grund", "Grief in Altfurt"),
                        "&#a5b4bf  Bert bis 26.11.2026 12:00 - Grief in Altfurt"),
                new Zeile(StrafSatz.BANNLISTE_LEER, 1L, Einsatz.keine(),
                        "&#73bf96Niemand ist gesperrt."),
                new Zeile(StrafSatz.BANNLISTE_OHNE_RECHT, 1L, Einsatz.keine(),
                        "&#d9564dDie Bannliste ist auf diesem Server nicht oeffentlich."),
                new Zeile(StrafSatz.BANNLISTE_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Bannliste ist gerade nicht lesbar - versuch es noch einmal."),
                new Zeile(EinsichtSatz.AN, 1L, Einsatz.von("bis", "13:05:00").mit("dauer", "5 Min."),
                        "&#73bf96Du siehst jetzt in fremde Behaelter - bis 13:05:00 (noch 5 Min.). &#6e7a82Nehmen kannst du nichts."),
                new Zeile(EinsichtSatz.AUS, 1L, Einsatz.keine(),
                        "&#73bf96Du siehst nicht mehr ein."),
                new Zeile(EinsichtSatz.WAR_AUS, 1L, Einsatz.keine(),
                        "&#e3c57eDu hast gar nicht eingesehen."),
                new Zeile(EinsichtSatz.STAND_AN, 1L, Einsatz.von("bis", "13:05:00").mit("dauer", "5 Min."),
                        "&#a5b4bfDu siehst ein bis 13:05:00 (noch 5 Min.)."),
                new Zeile(EinsichtSatz.STAND_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfDu siehst nicht ein."),
                new Zeile(EinsichtSatz.NUR_SEHEN, 1L, Einsatz.keine(),
                        "&#d9564dEinsehen heisst hinsehen - nehmen kannst du hier nichts."),
                new Zeile(EinsichtSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dEinsehen kann ein Spieler - die Konsole klickt nicht in Kisten."),
                // /portal [25.11.2026]. Die Zahlen sind NACKT und ohne
                // Tausenderpunkt - sie werden mit der F3-Anzeige verglichen, und
                // die zeigt auch keinen. Darum stehen hier echte Koordinaten aus
                // Altfurt (y -60 bis -58) und keine runden Zahlen.
                new Zeile(PortalSatz.ERSTE_ECKE, 1L,
                        Einsatz.von("x", "106").mit("y", "-60").mit("z", "-4"),
                        "&#e3c57eErste Ecke gemerkt bei 106/-60/-4. Jetzt an die andere stellen und /portal ecke noch einmal."),
                // DER SATZ MIT DER MASKIERTEN KLAMMER: In der Vorlage steht
                // \\<welt>, im Chat steht <welt>. Ohne die Maskierung laedt die
                // ganze Datei nicht - MiniMessage liest <welt> als Farbrolle und
                // reisst jede Probe mit, die die Vorlage laedt (gemessen am
                // 25.11.2026: 930 rote Proben aus EINER Zeile).
                new Zeile(PortalSatz.ZWEITE_ECKE, 1L,
                        Einsatz.von("von", "106/-60/-4").mit("bis", "108/-58/-4")
                                .mit("bloecke", 9L),
                        "&#e3c57eQuader gemerkt: 106/-60/-4 bis 108/-58/-4, 9 Bloecke. Jetzt /portal setzen <welt>."),
                new Zeile(PortalSatz.ECKE_FALSCHE_WELT, 1L,
                        Einsatz.von("welt", "kornmark").mit("ankunftswelt", "altfurt"),
                        "&#d9564dHier nicht - du stehst in kornmark, die Tore stehen in altfurt."),
                new Zeile(PortalSatz.OHNE_ECKEN, 1L, Einsatz.keine(),
                        "&#d9564dErst zwei Ecken merken: stell dich in die eine, /portal ecke, dann in die andere und noch einmal."),
                new Zeile(PortalSatz.UNBEKANNTE_WELT, 1L, Einsatz.von("welt", "vogtei"),
                        "&#d9564dDie Welt vogtei gibt es nicht - unter welten: in der config.yml steht kein solcher Eintrag."),
                // {grund} ist die Klage des PROGRAMMS - hier gekuerzt, im Spiel
                // nennt sie Zahlen. Genau darum steht sie nicht in der Vorlage.
                new Zeile(PortalSatz.ABGELEHNT, 1L,
                        Einsatz.von("grund", "Tor nach nebenan."),
                        "&#d9564dDas Tor wird nicht gesetzt: Tor nach nebenan."),
                new Zeile(PortalSatz.GESETZT, 1L,
                        Einsatz.von("welt", "vogtei").mit("von", "106/-60/-4")
                                .mit("bis", "108/-58/-4"),
                        "&#e3c57eTor nach vogtei gesetzt: 106/-60/-4 bis 108/-58/-4. Es wirkt sofort."),
                new Zeile(PortalSatz.NICHT_GESCHRIEBEN, 1L,
                        Einsatz.von("datei", "tore.yml"),
                        "&#d9564dtore.yml liess sich nicht schreiben - das Tor gilt bis zum naechsten Start und danach nicht mehr. Der Grund steht im Serverprotokoll."),
                // DREI Zeilen je gezaehltem Satz - 1, 2 UND 0. Die Null faengt
                // den Fall, in dem die Mehrzahlform mit 0 ankommt: "0 Tore" ist
                // richtig, "0 Tor" waere es nicht. Im Spiel kann /portal liste
                // die Null nicht erreichen (dann kommt liste.leer), aber die
                // Tafel prueft den SATZ und nicht den Weg dorthin.
                new Zeile(PortalSatz.LISTE_KOPF, 1L, Einsatz.von("anzahl", 1L),
                        "&#a5b4bfIn den Torhaeusern steht 1 Tor:"),
                new Zeile(PortalSatz.LISTE_KOPF, 2L, Einsatz.von("anzahl", 2L),
                        "&#a5b4bfIn den Torhaeusern stehen 2 Tore:"),
                new Zeile(PortalSatz.LISTE_KOPF, 0L, Einsatz.von("anzahl", 0L),
                        "&#a5b4bfIn den Torhaeusern stehen 0 Tore:"),
                new Zeile(PortalSatz.LISTE_ZEILE, 1L,
                        Einsatz.von("welt", "markstadt").mit("von", "106/-60/-4")
                                .mit("bis", "108/-58/-4")
                                .mit("wo", "Osttorhaus, nordliche Nische"),
                        "&#a5b4bfmarkstadt&#6e7a82 - 106/-60/-4 bis 108/-58/-4 (Osttorhaus, nordliche Nische)"),
                new Zeile(PortalSatz.LISTE_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfIn den Torhaeusern steht kein Tor - gereist wird nur mit /warp."),
                new Zeile(PortalSatz.ENTFERNT, 1L, Einsatz.von("welt", "vogtei"),
                        "&#e3c57eTor nach vogtei entfernt. Dorthin kommt man jetzt nur mit /warp."),
                new Zeile(PortalSatz.KEIN_TOR, 1L, Einsatz.von("welt", "vogtei"),
                        "&#d9564dNach vogtei fuehrt kein Tor."),
                new Zeile(PortalSatz.NEU_GELESEN, 1L, Einsatz.von("anzahl", 1L),
                        "&#e3c57etore.yml neu gelesen - 1 Tor."),
                new Zeile(PortalSatz.NEU_GELESEN, 2L, Einsatz.von("anzahl", 2L),
                        "&#e3c57etore.yml neu gelesen - 2 Tore."),
                // Die Null IST hier erreichbar: Wer das letzte Tor entfernt und
                // dann neu laedt, liest sie.
                new Zeile(PortalSatz.NEU_GELESEN, 0L, Einsatz.von("anzahl", 0L),
                        "&#e3c57etore.yml neu gelesen - 0 Tore."),
                new Zeile(PortalSatz.NEULADEN_KLAGT, 1L, Einsatz.von("anzahl", 1L),
                        "&#d9564dtore.yml neu gelesen, aber 1 Klage steht im Serverprotokoll."),
                new Zeile(PortalSatz.NEULADEN_KLAGT, 2L, Einsatz.von("anzahl", 2L),
                        "&#d9564dtore.yml neu gelesen, aber 2 Klagen stehen im Serverprotokoll."),
                new Zeile(PortalSatz.NEULADEN_KLAGT, 0L, Einsatz.von("anzahl", 0L),
                        "&#d9564dtore.yml neu gelesen, aber 0 Klagen stehen im Serverprotokoll."),
                new Zeile(PortalSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564d/portal geht nur im Spiel - die Konsole steht nirgends."),
                // /verknuepfen [Schritt 17]. Der Code-Satz ZAEHLT die Frist - drei
                // Zeilen, mit 1, 2 und 0. Die Null kommt im Spiel nicht vor (die Frist
                // ist mindestens eine Minute), die Tafel prueft den SATZ und nicht den
                // Weg dorthin. Die Bilder stammen aus einem roten Lauf.
                new Zeile(VerknuepfSatz.CODE, 1L, Einsatz.von("code", "ABCD-2345")
                        .mit("minuten", 1L).mit("adresse", "https://a.test/v"),
                        "&#c6a15bDein Code fuer die Spielerseite: &#edf1f3ABCD-2345&#c6a15b &#6e7a82(anklicken kopiert ihn)\n&#a5b4bfEr gilt 1 Minute - eingeben unter &#edf1f3https://a.test/v"),
                new Zeile(VerknuepfSatz.CODE, 2L, Einsatz.von("code", "ABCD-2345")
                        .mit("minuten", 2L).mit("adresse", "https://a.test/v"),
                        "&#c6a15bDein Code fuer die Spielerseite: &#edf1f3ABCD-2345&#c6a15b &#6e7a82(anklicken kopiert ihn)\n&#a5b4bfEr gilt 2 Minuten - eingeben unter &#edf1f3https://a.test/v"),
                new Zeile(VerknuepfSatz.CODE, 0L, Einsatz.von("code", "ABCD-2345")
                        .mit("minuten", 0L).mit("adresse", "https://a.test/v"),
                        "&#c6a15bDein Code fuer die Spielerseite: &#edf1f3ABCD-2345&#c6a15b &#6e7a82(anklicken kopiert ihn)\n&#a5b4bfEr gilt 0 Minuten - eingeben unter &#edf1f3https://a.test/v"),
                new Zeile(VerknuepfSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564d/verknuepfen geht nur im Spiel - ein Code gehoert zu einem Minecraft-Konto, und die Konsole hat keines."),
                new Zeile(VerknuepfSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Code liess sich gerade nicht ausstellen - versuch es noch einmal."),
                // /gutschein [Plan 12b.7]. Der Betrag kommt als fertiges Wort herein
                // (sprache.goldmark), die Abklingzeit ZAEHLT - drei Zeilen mit 1, 2
                // und 0. Die Bilder stammen aus einem roten Lauf.
                new Zeile(GutscheinSatz.EINGELOEST, 1L,
                        Einsatz.von("betrag", "25 Goldmark"),
                        "&#73bf96Gutschein eingeloest - &#c6a15b25 Goldmark&#73bf96 sind jetzt auf deinem Konto."),
                new Zeile(GutscheinSatz.UNGUELTIG, 1L, Einsatz.keine(),
                        "&#d9564dDas ist kein Gutscheincode - er hat sechzehn Zeichen, etwa XXXX-XXXX-XXXX-XXXX. Striche und Leerzeichen darfst du weglassen."),
                new Zeile(GutscheinSatz.UNBEKANNT, 1L, Einsatz.keine(),
                        "&#d9564dDiesen Gutschein gibt es nicht - pruef den Code in deiner Mail."),
                new Zeile(GutscheinSatz.SCHON_EINGELOEST, 1L, Einsatz.keine(),
                        "&#d9564dDieser Gutschein ist schon eingeloest."),
                new Zeile(GutscheinSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Gutschein liess sich gerade nicht pruefen - versuch es gleich noch einmal."),
                new Zeile(GutscheinSatz.ABKLINGZEIT, 1L, Einsatz.von("anzahl", "1"),
                        "&#a5b4bfEinen Augenblick - noch 1 Sekunde bis zum naechsten Versuch."),
                new Zeile(GutscheinSatz.ABKLINGZEIT, 2L, Einsatz.von("anzahl", "2"),
                        "&#a5b4bfEinen Augenblick - noch 2 Sekunden bis zum naechsten Versuch."),
                new Zeile(GutscheinSatz.ABKLINGZEIT, 0L, Einsatz.von("anzahl", "0"),
                        "&#a5b4bfEinen Augenblick - noch 0 Sekunden bis zum naechsten Versuch."),
                new Zeile(GutscheinSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564d/gutschein geht nur im Spiel - die Goldmark geht auf dein Konto, und die Konsole hat keines."),
                new Zeile(GutscheinSatz.BENUTZUNG, 1L, Einsatz.keine(),
                        "&#a5b4bf/gutschein <code> - der Code aus deiner Mail, mit oder ohne Striche."),
                // Ein Code im Chat (Punkt 33) - das Bild aus einem roten Lauf.
                new Zeile(GutscheinSatz.IM_CHAT, 1L, Einsatz.keine(),
                        "&#d9564dDeine Nachricht ist nicht gesendet - darin steht etwas, das aussieht wie ein Gutscheincode, und den haetten andere gelesen. Einloesen geht mit /gutschein <code>."),
                // Der direkte Handel (Plan 7.3). Betraege kommen als fertige Worte herein.
                new Zeile(HandelSatz.GEBRAUCH, 1L, Einsatz.keine(),
                        "&#a5b4bf/handel und der Name des Spielers."),
                new Zeile(HandelSatz.GESCHLOSSEN, 1L, Einsatz.keine(),
                        "&#d9564dDer direkte Handel ist gerade geschlossen."),
                new Zeile(HandelSatz.NICHT_DA, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna ist nicht da."),
                new Zeile(HandelSatz.MIT_DIR, 1L, Einsatz.keine(),
                        "&#d9564dMit dir selbst kannst du nicht handeln."),
                new Zeile(HandelSatz.ZU_WEIT, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna ist zu weit weg oder gerade gestorben."),
                new Zeile(HandelSatz.BESCHAEFTIGT, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna handelt gerade."),
                new Zeile(HandelSatz.HAENDE_VOLL, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna hat gerade die Haende voll. Versuch es gleich noch einmal."),
                new Zeile(HandelSatz.UNSICHTBAR, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna sieht dich gerade nicht und koennte nicht annehmen."),
                new Zeile(HandelSatz.STEHT_NOCH, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfDeine Anfrage an Anna steht noch."),
                new Zeile(HandelSatz.GEFRAGT, 1L, Einsatz.von("name", "Anna")
                        .mit("sekunden", 60L),
                        "&#73bf96Du hast Anna gefragt. Die Anfrage gilt 60 Sekunden."),
                new Zeile(HandelSatz.MOECHTE_HANDELN, 1L, Einsatz.von("name", "Anna"),
                        "&#c6a15bAnna moechte mit dir handeln.&#a5b4bf Annehmen: /handel Anna"),
                new Zeile(HandelSatz.VOLLZOGEN, 1L, Einsatz.keine(),
                        "&#73bf96Der Handel ist abgeschlossen."),
                new Zeile(HandelSatz.ABGEBROCHEN, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Handel ist abgebrochen. Es hat nichts den Besitzer gewechselt."),
                new Zeile(HandelSatz.AUSEINANDER, 1L, Einsatz.keine(),
                        "&#d9564dIhr seid nicht mehr beisammen. Der Handel ist abgebrochen, es hat nichts den Besitzer gewechselt."),
                new Zeile(HandelSatz.ABGESCHALTET, 1L, Einsatz.keine(),
                        "&#d9564dDer Handel ist abgebrochen: Gehandelt wird gerade nicht. Es hat nichts den Besitzer gewechselt."),
                new Zeile(HandelSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas hat gerade nicht geklappt. Der Handel ist abgebrochen, es hat nichts den Besitzer gewechselt."),
                new Zeile(HandelSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dDas hat gerade nicht geklappt. Die Gegenstaende sind noch bei euch. Ist schon Geld gebucht, kommt es von selbst zurueck, sobald die Stoerung vorbei ist."),
                new Zeile(HandelSatz.WARE_FEHLT, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna hat einen angebotenen Gegenstand nicht mehr. Seht es euch noch einmal an."),
                new Zeile(HandelSatz.KEIN_PLATZ, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dBei Anna passt es nicht in den Rucksack."),
                new Zeile(HandelSatz.ZU_WENIG_MARK, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dDas Guthaben von Anna reicht nicht."),
                new Zeile(HandelSatz.TITEL, 1L, Einsatz.von("name", "Anna"),
                        "&#c6a15bHandel mit Anna"),
                new Zeile(HandelSatz.TRENNER, 1L, Einsatz.von("name", "Anna"),
                        "&#6e7a82Links gibst du, rechts gibt Anna"),
                new Zeile(HandelSatz.ANBIETEN, 1L, Einsatz.keine(),
                        "&#6e7a82Klick im Rucksack: links der ganze Stapel, rechts ein Stueck"),
                new Zeile(HandelSatz.ZURUECKNEHMEN, 1L, Einsatz.keine(),
                        "&#6e7a82Ein Klick auf dein Angebot nimmt es zurueck"),
                new Zeile(HandelSatz.TASTE, 1L, Einsatz.von("betrag", "100 Mark"),
                        "&#c6a15b100 Mark"),
                new Zeile(HandelSatz.TASTE_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82Linksklick legt dazu, Rechtsklick nimmt weg"),
                new Zeile(HandelSatz.TASTE_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dGeld geht gerade nicht"),
                new Zeile(HandelSatz.MEIN_GELD, 1L, Einsatz.von("betrag", "100 Mark")
                        .mit("netto", "97 Mark"),
                        "&#a5b4bfDu gibst &#c6a15b100 Mark&#6e7a82 - davon kommen 97 Mark an"),
                new Zeile(HandelSatz.SEIN_GELD, 1L, Einsatz.von("name", "Anna")
                        .mit("betrag", "100 Mark").mit("netto", "97 Mark"),
                        "&#a5b4bfAnna gibt &#c6a15b100 Mark&#6e7a82 - du bekommst 97 Mark"),
                new Zeile(HandelSatz.LEER, 1L, Einsatz.keine(),
                        "&#6e7a82Noch bietet keiner etwas"),
                new Zeile(HandelSatz.WARTEN, 1L, Einsatz.keine(),
                        "&#6e7a82Kurz warten - sieh dir beide Seiten an"),
                new Zeile(HandelSatz.BESTAETIGEN, 1L, Einsatz.keine(),
                        "&#73bf96Bestaetigen"),
                new Zeile(HandelSatz.BESTAETIGEN_NICHTS, 1L, Einsatz.keine(),
                        "&#d9564dVerschenken - du bekommst NICHTS"),
                new Zeile(HandelSatz.BESTAETIGT, 1L, Einsatz.keine(),
                        "&#73bf96Du hast bestaetigt"),
                new Zeile(HandelSatz.SUMME, 1L, Einsatz.von("netto", "97 Mark")
                        .mit("betrag", "0 Mark"),
                        "&#a5b4bfGeld: Du bekommst &#c6a15b97 Mark&#a5b4bf, du gibst &#c6a15b0 Mark"),
                new Zeile(HandelSatz.ER_WARTET, 1L, Einsatz.von("name", "Anna"),
                        "&#6e7a82Anna hat noch nicht bestaetigt"),
                new Zeile(HandelSatz.ER_BESTAETIGT, 1L, Einsatz.von("name", "Anna"),
                        "&#73bf96Anna hat bestaetigt"),
                new Zeile(HandelSatz.ABBRECHEN, 1L, Einsatz.keine(),
                        "&#d9564dAbbrechen"),
                // Die Kosmetik im Muenzhaus [Plan 15 Zeile 18a]. Namen, Art und Stadt
                // kommen als fertige Worte herein, Preise und Staende ueber
                // sprache.goldmark. Kein Satz ZAEHLT. Die Bilder stammen aus einem roten
                // Lauf.
                new Zeile(KosmetikSatz.HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82Titel, Farben und mehr: /mark muenzhaus kosmetik"),
                new Zeile(KosmetikSatz.KOPF, 1L, Einsatz.von("stand", "3 Goldmark"),
                        "&#c6a15bKosmetik &#6e7a82- du hast 3 Goldmark"),
                new Zeile(KosmetikSatz.GRUPPE, 1L, Einsatz.von("art", "Titel"),
                        "&#a5b4bfTitel:"),
                new Zeile(KosmetikSatz.ZEILE, 1L, Einsatz.von("name", "Wanderer")
                        .mit("preis", "2 Goldmark"),
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf fuer &#c6a15b2 Goldmark"),
                new Zeile(KosmetikSatz.ZEILE_ZU_TEUER, 1L, Einsatz.von("name", "Gold")
                        .mit("preis", "4 Goldmark"),
                        "&#6e7a82  - Gold fuer 4 Goldmark"),
                new Zeile(KosmetikSatz.ZEILE_GESPERRT, 1L, Einsatz.von("name", "Baumeister")
                        .mit("preis", "3 Goldmark"),
                        "&#6e7a82  - Baumeister fuer 3 Goldmark (noch nicht frei)"),
                new Zeile(KosmetikSatz.ZEILE_BESITZ, 1L, Einsatz.von("name", "Wanderer"),
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf &#6e7a82(gekauft)"),
                // [05.12.2026] Ein Posten nur als Belohnung, den der Spieler besitzt.
                new Zeile(KosmetikSatz.ZEILE_BELOHNUNG, 1L,
                        Einsatz.von("name", "Entdecker von Altfurt"),
                        "&#a5b4bf  - &#edf1f3Entdecker von Altfurt&#a5b4bf &#6e7a82(Belohnung)"),
                new Zeile(KosmetikSatz.ZEILE_ANGELEGT, 1L, Einsatz.von("name", "Wanderer"),
                        "&#a5b4bf  - &#edf1f3Wanderer&#a5b4bf &#73bf96(angelegt)"),
                // [R2] Gekauft unter einer frueheren Art - die Bilder aus dem roten Lauf.
                new Zeile(KosmetikSatz.ZEILE_ALTE_ART, 1L, Einsatz.von("name", "Wanderer"),
                        "&#6e7a82  - Wanderer (aus einem frueheren Angebot - nicht anlegbar)"),
                // [K7] Stadtschmuck ausserhalb der eigenen Stadt und in einer verfallenen.
                new Zeile(KosmetikSatz.ZEILE_OHNE_STADT, 1L, Einsatz.von("name", "Rotes Kreuz")
                        .mit("preis", "5 Goldmark"),
                        "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (nur in deiner eigenen Freistadt)"),
                new Zeile(KosmetikSatz.ZEILE_STADT_VERFALLEN, 1L,
                        Einsatz.von("name", "Rotes Kreuz").mit("preis", "5 Goldmark"),
                        "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (erst, wenn deine Stadt wieder wach ist)"),
                // [C1 Vorteil b] Stadtschmuck unter seiner Ausbaustufe.
                new Zeile(KosmetikSatz.ZEILE_STUFE_ZU_NIEDRIG, 1L,
                        Einsatz.von("name", "Rotes Kreuz").mit("preis", "5 Goldmark"),
                        "&#6e7a82  - Rotes Kreuz fuer 5 Goldmark (erst ab einer hoeheren Ausbaustufe - /freistadt ausbau)"),
                // [R3] Stadtschmuck auf einem Server ohne Karte - statt des Preises.
                new Zeile(KosmetikSatz.ZEILE_OHNE_KARTE, 1L,
                        Einsatz.von("name", "Rotes Kreuz").mit("preis", "5 Goldmark"),
                        "&#6e7a82  - Rotes Kreuz (gerade zeigt keine Karte die Freistaedte - nicht zu kaufen)"),
                new Zeile(KosmetikSatz.LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfIm Muenzhaus gibt es gerade keine Kosmetik."),
                new Zeile(KosmetikSatz.HILFE, 1L, Einsatz.keine(),
                        "&#6e7a82Kaufen: /mark muenzhaus kaufen [name] - anlegen: /mark muenzhaus tragen [name] - ablegen: /mark muenzhaus ablegen [name]"),
                new Zeile(KosmetikSatz.FRAGE, 1L, Einsatz.von("name", "Wanderer")
                        .mit("art", "Titel").mit("posten", "titel-wanderer")
                        .mit("preis", "2 Goldmark").mit("danach", "3 Goldmark"),
                        "&#e3c57eWanderer (Titel) kostet 2 Goldmark. Danach haettest du 3 Goldmark.\n&#a5b4bfZum Kaufen: /mark muenzhaus kaufen titel-wanderer bestaetigen"),
                new Zeile(KosmetikSatz.FRAGE_STADT, 1L, Einsatz.von("name", "Rotes Kreuz")
                        .mit("art", "Stadtbanner (Karte)").mit("posten", "stadtbanner-kreuz")
                        .mit("preis", "5 Goldmark").mit("danach", "5 Goldmark")
                        .mit("stadt", "carastadt"),
                        "&#e3c57eRotes Kreuz (Stadtbanner (Karte)) kostet 5 Goldmark, und du zahlst - danach haettest du 5 Goldmark. Es gehoert aber der Freistadt carastadt und endet mit ihr: beim Aufgeben, Raeumen und Verfallen.\n&#a5b4bfZum Kaufen: /mark muenzhaus kaufen stadtbanner-kreuz bestaetigen carastadt"),
                new Zeile(KosmetikSatz.GEKAUFT, 1L, Einsatz.von("name", "Wanderer")
                        .mit("stand", "3 Goldmark"),
                        "&#73bf96Wanderer gehoert jetzt dir und ist angelegt. Du hast noch 3 Goldmark."),
                new Zeile(KosmetikSatz.GEKAUFT_STADT, 1L, Einsatz.von("name", "Rotes Kreuz")
                        .mit("stadt", "carastadt").mit("stand", "5 Goldmark"),
                        "&#73bf96Rotes Kreuz gehoert jetzt carastadt und ist angelegt. Du hast noch 5 Goldmark."),
                new Zeile(KosmetikSatz.NICHT_ANGELEGT_NACH_KAUF, 1L,
                        Einsatz.von("name", "Wanderer").mit("posten", "titel-wanderer"),
                        "&#d9564dWanderer ist gekauft - nur das Anlegen ging gerade nicht. Nochmal: /mark muenzhaus tragen titel-wanderer"),
                new Zeile(KosmetikSatz.ZAHLUNG_OFFEN, 1L, Einsatz.von("name", "Wanderer"),
                        "&#d9564dWanderer ist gekauft. Ob die Abbuchung ankam, liess sich nicht sicher sagen - dein Goldverlauf zeigt es: /mark muenzhaus verlauf"),
                new Zeile(KosmetikSatz.OHNE_ZAHLUNG, 1L, Einsatz.von("name", "Wanderer"),
                        "&#e3c57eWanderer ist gekauft, aber abgebucht wurde nichts - dein Stand reichte am Ende nicht. Er bleibt trotzdem."),
                new Zeile(KosmetikSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Muenzhaus hat nicht geantwortet. Abgebucht ist nichts - was du besitzt und traegst, zeigt /mark muenzhaus kosmetik."),
                new Zeile(KosmetikSatz.SCHON_IM_BESITZ, 1L, Einsatz.von("name", "Wanderer")
                        .mit("posten", "titel-wanderer"),
                        "&#e3c57eWanderer ist schon gekauft. Anlegen: /mark muenzhaus tragen titel-wanderer"),
                new Zeile(KosmetikSatz.NUR_BELOHNUNG, 1L,
                        Einsatz.von("name", "Entdecker von Altfurt"),
                        "&#e3c57eEntdecker von Altfurt gibt es nur als Belohnung, etwa fuer"
                                + " Fundstuecke."),
                new Zeile(KosmetikSatz.NUR_MITGLIED, 1L,
                        Einsatz.von("name", "Gruener Name"),
                        "&#e3c57eGruener Name ist nur fuer Mitglieder - ohne Stufe wird er weder"
                                + " gekauft noch getragen. Gekauftes bleibt dir."),
                new Zeile(KosmetikSatz.ALTE_ART, 1L, Einsatz.von("name", "Wanderer"),
                        "&#e3c57eWanderer ist schon gekauft - aus einem frueheren Angebot, und so laesst er sich nicht anlegen. Wende dich an das Team."),
                new Zeile(KosmetikSatz.KEINE_STADT, 1L, Einsatz.von("name", "Rotes Kreuz"),
                        "&#d9564dRotes Kreuz gehoert einer Freistadt - stell dich dafuer in deine Stadt."),
                new Zeile(KosmetikSatz.FREMDE_STADT, 1L, Einsatz.keine(),
                        "&#d9564dSchmuck fuer diese Freistadt kauft und waehlt nur ihr Besitzer."),
                new Zeile(KosmetikSatz.STADT_VERFALLEN, 1L, Einsatz.keine(),
                        "&#d9564dDiese Freistadt ist verfallen - Schmuck gibt es erst, wenn sie wieder wach ist."),
                new Zeile(KosmetikSatz.STUFE_ZU_NIEDRIG, 1L, Einsatz.von("name", "Rotes Kreuz"),
                        "&#d9564dRotes Kreuz gibt es erst fuer eine weiter ausgebaute Stadt - was die naechste Stufe kostet, zeigt /freistadt ausbau."),
                // [R3] Stadtschmuck ohne Karte: nicht zu kaufen, nichts abgebucht.
                new Zeile(KosmetikSatz.OHNE_KARTE, 1L, Einsatz.von("name", "Rotes Kreuz"),
                        "&#d9564dRotes Kreuz ist Schmuck fuer die Karte, und gerade zeigt keine Karte die Freistaedte - darum ist er jetzt nicht zu kaufen. Abgebucht ist nichts."),
                new Zeile(KosmetikSatz.ANGELEGT, 1L, Einsatz.von("name", "Wanderer"),
                        "&#73bf96Wanderer ist angelegt."),
                new Zeile(KosmetikSatz.ABGELEGT, 1L, Einsatz.von("name", "Wanderer"),
                        "&#a5b4bfWanderer ist abgelegt - gekauft bleibt er trotzdem."),
                new Zeile(KosmetikSatz.NICHT_IM_BESITZ, 1L, Einsatz.von("name", "Wanderer")
                        .mit("posten", "titel-wanderer"),
                        "&#d9564dWanderer ist noch nicht gekauft. Kaufen: /mark muenzhaus kaufen titel-wanderer"),
                new Zeile(KosmetikSatz.NICHT_ANGELEGT, 1L, Einsatz.von("name", "Wanderer"),
                        "&#e3c57eWanderer ist gerade nicht angelegt."),
                new Zeile(KosmetikSatz.UNBEKANNT, 1L, Einsatz.von("posten", "kuerbishut"),
                        "&#d9564d\"kuerbishut\" ist keine Kosmetik - /mark muenzhaus kosmetik zeigt sie."),
                // Die Anzeige am Namen [Plan 15 Zeile 18a, K5]. Hier mit Worten statt
                // fertigen Stuecken: Die Tafel haelt den WORTLAUT, was die Naht einsetzt,
                // halten KosmetikstandTest und ChatwacheTest. Die Chatzeile ohne Titel ist
                // das Bild ohne Plugin. Die Bilder stammen aus einem roten Lauf.
                new Zeile(KosmetikSatz.ANZEIGE_TITEL, 1L, Einsatz.von("titel", "Wanderer"),
                        "&#6e7a82[&#edf1f3Wanderer&#6e7a82] "),
                new Zeile(KosmetikSatz.ANZEIGE_CHAT, 1L, Einsatz.von("titel", "")
                        .mit("name", "Anna").mit("nachricht", "Hallo"),
                        "<Anna> Hallo"),
                new Zeile(KosmetikSatz.ANZEIGE_TABLISTE, 1L, Einsatz.von("titel", "[Wanderer] ")
                        .mit("name", "Anna"),
                        "[Wanderer] Anna"),
                new Zeile(KosmetikSatz.ANZEIGE_KOPF, 1L, Einsatz.von("titel", "[Wanderer] "),
                        "[Wanderer] "),
                // [C12] Das Abzeichen der Mitgliedsstufe vor dem Titel.
                new Zeile(KosmetikSatz.ANZEIGE_ABZEICHEN, 1L,
                        Einsatz.von("abzeichen", "Stifter"), "Stifter "),
                // [K7] Die Zeile zu einer Stadt auf der Karte - GEZAEHLT, also 1, 2 UND 0.
                // Die Null kommt im Spiel vor: eine Stadt ohne Stadtbuerger. Auf der Karte
                // steht sie als Klartext; hier haelt die Tafel den Wortlaut.
                new Zeile(KosmetikSatz.KARTE_DETAIL, 1L,
                        Einsatz.von("stadt", "carastadt").mit("anzahl", 1L),
                        "carastadt - 1 Stadtbuerger"),
                new Zeile(KosmetikSatz.KARTE_DETAIL, 2L,
                        Einsatz.von("stadt", "carastadt").mit("anzahl", 2L),
                        "carastadt - 2 Stadtbuerger"),
                // [08.12.2026, E9] Saisonkosmetik: die graue Tafelzeile und die Absage.
                new Zeile(KosmetikSatz.ZEILE_AUSSER_SAISON, 1L,
                        Einsatz.von("name", "Schneespur").mit("preis", "6 Goldmark")
                                .mit("monate", "Dezember und Januar")
                                .mit("wieder", "Dezember"),
                        "&#6e7a82  - Schneespur fuer 6 Goldmark (nur im Dezember und Januar -"
                                + " wieder ab 1. Dezember)"),
                new Zeile(KosmetikSatz.AUSSER_SAISON, 1L,
                        Einsatz.von("name", "Winterwanderer").mit("monate", "Dezember"),
                        "&#e3c57eWinterwanderer gibt es nur im Dezember. Was du schon besitzt,"
                                + " legst du das ganze Jahr an."),
                // Die Wappenrolle [09.12.2026, A6]: Menue des Wappenmeisters und Antworten.
                new Zeile(WappenSatz.LEER_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bNoch kein Entwurf"),
                new Zeile(WappenSatz.LEER_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Waehle zuerst eine Grundfarbe - entwerfen kostet nichts."),
                new Zeile(WappenSatz.ENTWURF_NAME, 1L,
                        Einsatz.von("grund", "red"),
                        "&#c6a15bDein Entwurf: Grund red"),
                new Zeile(WappenSatz.ENTWURF_ERKLAERUNG, 1L,
                        Einsatz.von("zeichen", "kreuz:yellow,rand:black").mit("stand", 2).mit("hoechstens", 12),
                        "&#a5b4bfZeichen (2 von 12): kreuz:yellow,rand:black"),
                new Zeile(WappenSatz.EINGETRAGEN_NAME, 1L,
                        Einsatz.von("grund", "blue"),
                        "&#73bf96Dein eingetragenes Wappen: Grund blue"),
                new Zeile(WappenSatz.EINGETRAGEN_ERKLAERUNG, 1L,
                        Einsatz.von("zeichen", "kreis:white"),
                        "&#a5b4bfZeichen: kreis:white"),
                new Zeile(WappenSatz.GRUND_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Grundfarbe waehlen"),
                new Zeile(WappenSatz.GRUND_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfBeginnt einen Entwurf oder faerbt seinen Grund neu."),
                new Zeile(WappenSatz.ZEICHEN_NAME, 1L,
                        Einsatz.von("stand", 2).mit("hoechstens", 12),
                        "&#73bf96Zeichen dazu (2 von 12)"),
                new Zeile(WappenSatz.ZEICHEN_ERKLAERUNG, 1L,
                        Einsatz.von("gewoehnlich", 6),
                        "&#a5b4bfErst die Form, dann die Farbe. Ueber 6 Zeichen kostet jedes Prunk."),
                new Zeile(WappenSatz.WEG_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Oberstes Zeichen weg"),
                new Zeile(WappenSatz.WEG_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Nimmt das zuletzt gelegte Zeichen ab."),
                new Zeile(WappenSatz.VERWERFEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#d9564dEntwurf verwerfen"),
                new Zeile(WappenSatz.VERWERFEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Dein eingetragenes Wappen bleibt."),
                new Zeile(WappenSatz.EINTRAGEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Eintragen"),
                new Zeile(WappenSatz.EINTRAGEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDer Preis steht auf der naechsten Seite - noch nichts bezahlt."),
                new Zeile(WappenSatz.FARBE_NAME, 1L,
                        Einsatz.von("farbe", "light_blue"),
                        "&#c6a15blight_blue"),
                new Zeile(WappenSatz.FARBE_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Klick: diese Grundfarbe"),
                new Zeile(WappenSatz.FORM_NAME, 1L,
                        Einsatz.von("form", "kreuz"),
                        "&#c6a15bkreuz"),
                new Zeile(WappenSatz.FORM_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Klick: diese Form, danach die Farbe"),
                new Zeile(WappenSatz.ZEICHENFARBE_ERKLAERUNG, 1L,
                        Einsatz.von("form", "kreuz"),
                        "&#6e7a82Klick: kreuz in dieser Farbe obenauf"),
                new Zeile(WappenSatz.NEU_NAME, 1L,
                        Einsatz.von("preis", sprache.goldmark(25L)),
                        "&#c6a15bWappen eintragen fuer 25 Goldmark"),
                new Zeile(WappenSatz.AENDERN_NAME, 1L,
                        Einsatz.von("preis", sprache.goldmark(10L)),
                        "&#c6a15bWappen aendern fuer 10 Goldmark"),
                new Zeile(WappenSatz.BESTAETIGUNG_ERKLAERUNG, 1L,
                        Einsatz.von("grund", "red").mit("zeichen", "kreuz:yellow").mit("prunk", 0),
                        "&#a5b4bfGrund red, Zeichen kreuz:yellow - davon Prunk: 0."),
                new Zeile(WappenSatz.JA_ERKLAERUNG, 1L,
                        Einsatz.von("preis", sprache.goldmark(25L)),
                        "&#a5b4bfBezahlt wird genau 25 Goldmark aus deinem Goldmark-Guthaben."),
                new Zeile(WappenSatz.EINGETRAGEN, 1L,
                        Einsatz.von("preis", sprache.goldmark(25L)),
                        "&#73bf96Dein Wappen steht in der Wappenrolle - bezahlt 25 Goldmark."),
                new Zeile(WappenSatz.BANNER_BEZAHLT, 1L,
                        Einsatz.von("preis", sprache.goldmark(1L)),
                        "&#73bf96Dein Banner ist bezahlt (1 Goldmark)."),
                new Zeile(WappenSatz.AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dDie Wappenrolle nimmt gerade nichts an."),
                new Zeile(WappenSatz.KEIN_ENTWURF, 1L,
                        Einsatz.keine(),
                        "&#d9564dDu hast noch keinen Entwurf - waehle zuerst eine Grundfarbe."),
                new Zeile(WappenSatz.UNBEKANNT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDiese Farbe oder Form gibt es nicht - waehle im Menue neu."),
                new Zeile(WappenSatz.ZU_VIELE_ZEICHEN, 1L,
                        Einsatz.keine(),
                        "&#d9564dMehr Zeichen nimmt dein Entwurf nicht."),
                new Zeile(WappenSatz.KEIN_ANGEBOT, 1L,
                        Einsatz.keine(),
                        "&#d9564dNichts gebucht - frag das Eintragen noch einmal an."),
                new Zeile(WappenSatz.NEUES_ANGEBOT, 1L,
                        Einsatz.von("preis", sprache.goldmark(30L)),
                        "&#d9564dDer Preis hat sich gerade geaendert - jetzt 30 Goldmark. Nichts gebucht; bitte noch einmal bestaetigen."),
                new Zeile(WappenSatz.UNVERAENDERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dGenau dieses Wappen traegst du schon - nichts gebucht."),
                new Zeile(WappenSatz.BELEGT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDieses Wappen traegt schon ein anderer - nichts gebucht. Aendere eine Farbe oder ein Zeichen."),
                new Zeile(WappenSatz.ZU_WENIG_GOLDMARK, 1L,
                        Einsatz.von("preis", sprache.goldmark(25L)),
                        "&#d9564dDafuer fehlen dir Goldmark - es kostet 25 Goldmark. Nichts gebucht."),
                new Zeile(WappenSatz.KEIN_PLATZ, 1L,
                        Einsatz.keine(),
                        "&#d9564dKein Platz im Inventar - nichts gebucht."),
                new Zeile(WappenSatz.KEIN_WAPPEN, 1L,
                        Einsatz.keine(),
                        "&#d9564dDu hast noch kein eingetragenes Wappen."),
                new Zeile(WappenSatz.ZAHLUNG_UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - vielleicht gebucht. Das Team prueft; wiederhole es nicht."),
                new Zeile(WappenSatz.GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDie Wappenrolle ist gerade gestoert - nichts gebucht. Versuch es spaeter noch einmal."),
                new Zeile(WappenSatz.FERN, 1L,
                        Einsatz.keine(),
                        "&#d9564dTritt naeher an den Wappenmeister heran."),
                new Zeile(WappenSatz.KOPIE_GESPERRT, 1L,
                        Einsatz.keine(),
                        "&#e3c57eEin Wappenbanner laesst sich hier nicht kopieren und nicht auf einen Schild legen - dein Wappen auf den Schild legt der Ruestungsschmied"),
                new Zeile(WappenSatz.BANNER_NAME, 1L,
                        Einsatz.von("preis", sprache.goldmark(1L)),
                        "&#73bf96Banner holen (1 Goldmark)"),
                new Zeile(WappenSatz.BANNER_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfEin Banner mit deinem eingetragenen Wappen - es braucht einen freien Platz."),
                new Zeile(WappenSatz.BANNER_LORE, 1L,
                        Einsatz.von("name", "Anna"),
                        "&#6e7a82Wappen von Anna"),
                // Das Auftragsbrett [09.12.2026, A9]: Menue am Kontorschreiber und Antworten.
                new Zeile(AuftragSatz.LEER_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bKeine offenen Auftraege"),
                new Zeile(AuftragSatz.LEER_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Stell selbst einen ein - unten das Buch."),
                new Zeile(AuftragSatz.AUFTRAG_NAME, 1L,
                        Einsatz.von("menge", "10").mit("ware", "Weizen"),
                        "&#c6a15b10x Weizen"),
                new Zeile(AuftragSatz.AUFTRAG_ERKLAERUNG, 1L,
                        Einsatz.von("geliefert", "3").mit("menge", "10").mit("belohnung", "1.000 Mark").mit("tage", "14"),
                        "&#a5b4bf3 von 10 geliefert - Belohnung 1.000 Mark, noch 14 Tage"),
                new Zeile(AuftragSatz.EIGENER_NAME, 1L,
                        Einsatz.von("menge", "10").mit("ware", "Weizen"),
                        "&#73bf96Dein Auftrag: 10x Weizen"),
                new Zeile(AuftragSatz.EIGENER_ERKLAERUNG, 1L,
                        Einsatz.von("geliefert", "3").mit("menge", "10").mit("rest", "700 Mark").mit("tage", "14"),
                        "&#a5b4bf3 von 10 geliefert, 700 Mark hinterlegt, noch 14 Tage - Klick: zurueckziehen"),
                new Zeile(AuftragSatz.WEITER_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Weiter"),
                new Zeile(AuftragSatz.WEITER_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Die naechsten Auftraege"),
                new Zeile(AuftragSatz.EINSTELLEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Auftrag einstellen"),
                new Zeile(AuftragSatz.GESCHLOSSEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#d9564dBrett geschlossen"),
                new Zeile(AuftragSatz.EINSTELLEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfWare in der Hand oder per Name - Menge und Belohnung fragt das Fenster."),
                new Zeile(AuftragSatz.LIEFERN_NAME, 1L,
                        Einsatz.von("offen", "7"),
                        "&#73bf96Liefern (bis 7 Stueck)"),
                new Zeile(AuftragSatz.LIEFERN_ERKLAERUNG, 1L,
                        Einsatz.von("belohnung", "1.000 Mark"),
                        "&#a5b4bfNimmt die passende Ware aus deinem Rucksack - offen sind noch 1.000 Mark."),
                new Zeile(AuftragSatz.TEXT_ERKLAERUNG, 1L,
                        Einsatz.von("text", "Fuer die Muehle"),
                        "&#a5b4bfFuer die Muehle"),
                new Zeile(AuftragSatz.BESTAETIGUNG_NAME, 1L,
                        Einsatz.von("menge", "10").mit("ware", "Weizen"),
                        "&#c6a15bEinstellen: 10x Weizen"),
                new Zeile(AuftragSatz.BESTAETIGUNG_ERKLAERUNG, 1L,
                        Einsatz.von("belohnung", "1.000 Mark").mit("gebuehr", "100 Mark").mit("tage", "14"),
                        "&#a5b4bfBelohnung 1.000 Mark in die Treuhand, Gebuehr 100 Mark an den Bund, 14 Tage offen."),
                new Zeile(AuftragSatz.TEXT_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Text zum Auftrag"),
                new Zeile(AuftragSatz.JA_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Klick: verbindlich"),
                new Zeile(AuftragSatz.ZURUECKZIEHEN_NAME, 1L,
                        Einsatz.von("menge", "10").mit("ware", "Weizen"),
                        "&#c6a15bZurueckziehen: 10x Weizen"),
                new Zeile(AuftragSatz.ZURUECKZIEHEN_ERKLAERUNG, 1L,
                        Einsatz.von("rest", "700 Mark"),
                        "&#a5b4bf700 Mark kommen zurueck - die Gebuehr bleibt beim Bund."),
                new Zeile(AuftragSatz.EINGABE_TITEL, 1L,
                        Einsatz.keine(),
                        "&#c6a15bAuftrag einstellen"),
                new Zeile(AuftragSatz.EINGABE_WARE, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfWelche Ware? Der Name wie im Spiel, z. B. oak_log"),
                new Zeile(AuftragSatz.EINGABE_MENGE, 1L,
                        Einsatz.von("ware", "Weizen"),
                        "&#a5b4bfWie viele Weizen?"),
                new Zeile(AuftragSatz.EINGABE_BELOHNUNG, 1L,
                        Einsatz.von("mindestens", "100 Mark"),
                        "&#a5b4bfBelohnung in Mark fuer alles (mindestens 100 Mark)"),
                new Zeile(AuftragSatz.EINGABE_TEXT, 1L,
                        Einsatz.von("laenge", "160"),
                        "&#a5b4bfEin Text zum Auftrag (hoechstens 160 Zeichen)"),
                new Zeile(AuftragSatz.EINGESTELLT, 1L,
                        Einsatz.von("nr", "42").mit("preis", "1.100 Mark"),
                        "&#73bf96Auftrag 42 haengt am Brett - bezahlt 1.100 Mark."),
                new Zeile(AuftragSatz.GELIEFERT, 1L,
                        Einsatz.von("menge", "10").mit("belohnung", "1.000 Mark"),
                        "&#73bf9610 Stueck geliefert - du bekommst 1.000 Mark."),
                new Zeile(AuftragSatz.AN_GEBER_GELIEFERT, 1L,
                        Einsatz.von("menge", "10").mit("nr", "42"),
                        "&#73bf96Fuer deinen Auftrag 42 kamen 10 Stueck - sie liegen in deinem Abholfach."),
                new Zeile(AuftragSatz.AN_GEBER_ABGELAUFEN, 1L,
                        Einsatz.von("nr", "42").mit("betrag", "700 Mark"),
                        "&#a5b4bfDein Auftrag 42 ist abgelaufen - 700 Mark sind zurueck auf deinem Konto."),
                new Zeile(AuftragSatz.BEITRITT_GELIEFERT, 1L,
                        Einsatz.von("nr", "42").mit("geliefert", "4").mit("menge", "10"),
                        "&#73bf96Waehrend du weg warst, kam Ware fuer deinen Auftrag 42 - 4 von 10 geliefert, sie liegt in deinem Abholfach."),
                new Zeile(AuftragSatz.BEITRITT_ABGELAUFEN, 1L,
                        Einsatz.von("nr", "42").mit("geliefert", "4").mit("menge", "10"),
                        "&#a5b4bfWaehrend du weg warst, lief dein Auftrag 42 ab (4 von 10 geliefert) - der Rest der Belohnung ist zurueck auf deinem Konto."),
                new Zeile(AuftragSatz.BEITRITT_SAMMEL, 1L,
                        Einsatz.von("anzahl", "5"),
                        "&#73bf96Waehrend du weg warst, tat sich bei 5 deiner Auftraege etwas - schau am Auftragsbrett und mit /laden abholfach nach."),
                new Zeile(AuftragSatz.ZURUECKGEZOGEN, 1L,
                        Einsatz.von("betrag", "700 Mark"),
                        "&#73bf96Zurueckgezogen - 700 Mark sind zurueck auf deinem Konto."),
                new Zeile(AuftragSatz.WARE_IM_FACH, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfNicht alles passte in den Rucksack - der Rest liegt in deinem Abholfach."),
                new Zeile(AuftragSatz.UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - vielleicht gebucht. Das Team prueft; wiederhole es nicht."),
                new Zeile(AuftragSatz.AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas Auftragsbrett nimmt gerade keine neuen Auftraege an."),
                new Zeile(AuftragSatz.UNGUELTIG, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas passt nicht - Menge und Belohnung als ganze Zahl, ab 1. Nichts gebucht."),
                new Zeile(AuftragSatz.ZU_KLEIN, 1L,
                        Einsatz.von("mindestens", "100 Mark"),
                        "&#d9564dDie Belohnung muss mindestens 100 Mark sein - nichts gebucht."),
                new Zeile(AuftragSatz.HOECHSTZAHL, 1L,
                        Einsatz.von("zahl", "3"),
                        "&#d9564dDu hast schon 3 offene Auftraege - mehr nimmt das Brett nicht."),
                new Zeile(AuftragSatz.ZU_WENIG_GELD, 1L,
                        Einsatz.von("preis", "1.100 Mark"),
                        "&#d9564dDafuer fehlt dir Geld - es kostet 1.100 Mark. Nichts gebucht."),
                new Zeile(AuftragSatz.UNBEKANNT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDiesen Auftrag gibt es nicht."),
                new Zeile(AuftragSatz.NICHT_OFFEN, 1L,
                        Einsatz.keine(),
                        "&#d9564dDieser Auftrag hat sich gerade geaendert oder ist nicht mehr offen - nichts gebucht."),
                new Zeile(AuftragSatz.EIGENER, 1L,
                        Einsatz.keine(),
                        "&#d9564dDeinen eigenen Auftrag kannst du nicht beliefern."),
                new Zeile(AuftragSatz.NICHT_DEINER, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas ist nicht dein Auftrag."),
                new Zeile(AuftragSatz.ABGELAUFEN, 1L,
                        Einsatz.keine(),
                        "&#d9564dDieser Auftrag ist abgelaufen - deine Ware ist zurueck."),
                new Zeile(AuftragSatz.KEINE_WARE, 1L,
                        Einsatz.keine(),
                        "&#d9564dDu hast keine passende Ware dabei (Leihgaben und gebundene Werkzeuge zaehlen nicht)."),
                new Zeile(AuftragSatz.WARE_GESPERRT, 1L,
                        Einsatz.keine(),
                        "&#d9564dLeihgaben und gebundene Werkzeuge taugen nicht als Ware."),
                new Zeile(AuftragSatz.MATERIAL_UNBEKANNT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDiese Ware kennt das Brett nicht - nichts gebucht."),
                new Zeile(AuftragSatz.KEIN_ENTWURF, 1L,
                        Einsatz.keine(),
                        "&#d9564dNichts gebucht - beginne das Einstellen noch einmal."),
                new Zeile(AuftragSatz.NEUER_PREIS, 1L,
                        Einsatz.von("preis", "1.100 Mark"),
                        "&#d9564dDer Preis hat sich gerade geaendert - jetzt 1.100 Mark. Nichts gebucht; bitte noch einmal bestaetigen."),
                new Zeile(AuftragSatz.FERN, 1L,
                        Einsatz.keine(),
                        "&#d9564dTritt naeher an den Kontorschreiber heran."),
                // /auftrag [A14] - die Bilder aus dem roten Lauf.
                new Zeile(AuftragSatz.SCHLICHTEN_KEIN_RECHT, 1L,
                        Einsatz.keine(),
                        "&#d9564dStreit um Auftraege entscheidet das Team - dir fehlt das Recht dazu."),
                new Zeile(AuftragSatz.SCHLICHTEN_NUTZUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bf/auftrag streitfaelle - /auftrag entscheiden Nummer nehmer, geber oder teilen Prozent, dahinter ein Vermerk."),
                new Zeile(AuftragSatz.SCHLICHTEN_LEER, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfKein Auftrag steht im Streit."),
                new Zeile(AuftragSatz.SCHLICHTEN_FALL, 1L,
                        Einsatz.von("nr", 7L).mit("geber", "Gerd").mit("nehmer", "Nora")
                                .mit("betrag", "1.000 Mark").mit("grund", "nur halb"),
                        "&#a5b4bfAuftrag 7: Gerd gegen Nora, 1.000 Mark hinterlegt - nur halb"),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTSCHIEDEN, 1L,
                        Einsatz.von("nr", 7L).mit("nehmer", "300 Mark")
                                .mit("geber", "700 Mark"),
                        "&#73bf96Auftrag 7 entschieden - der Nehmer bekommt 300 Mark, der Geber 700 Mark."),
                new Zeile(AuftragSatz.SCHLICHTEN_KEIN_STREIT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDieser Auftrag steht nicht (mehr) im Streit - nichts gebucht."),
                new Zeile(AuftragSatz.SCHLICHTEN_UNGUELTIG, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas passt nicht - Prozent von 0 bis 100, der Vermerk hoechstens 200 sichtbare Zeichen. Nichts gebucht."),
                new Zeile(AuftragSatz.SCHLICHTEN_GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas Auftragsbrett ist gerade nicht erreichbar - nichts gebucht."),
                new Zeile(AuftragSatz.BEITRITT_FERTIG, 1L,
                        Einsatz.von("nr", "42").mit("tage", "2"),
                        "&#73bf96Waehrend du weg warst, wurde dein Dienst 42 fertig gemeldet - nimm ihn ab oder lehne ihn ab, noch 2 Tage; danach gilt er als abgenommen."),
                new Zeile(AuftragSatz.BEITRITT_FERTIG_HEUTE, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfWaehrend du weg warst, wurde dein Dienst 42 fertig gemeldet - die Abnahmefrist ist um, er gilt gleich als abgenommen."),
                new Zeile(AuftragSatz.BEITRITT_ABGENOMMEN, 1L,
                        Einsatz.von("nr", "42").mit("betrag", "1.000 Mark"),
                        "&#a5b4bfDein Dienst 42 ist abgenommen - 1.000 Mark gingen aus der Treuhand an den Nehmer."),
                new Zeile(AuftragSatz.BEITRITT_ENTSCHIEDEN, 1L,
                        Einsatz.von("nr", "42").mit("betrag", "750 Mark"),
                        "&#73bf96Der Streit um deinen Dienst 42 ist entschieden - 750 Mark sind zurueck auf deinem Konto."),
                new Zeile(AuftragSatz.BEITRITT_ENTSCHIEDEN_NICHTS, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfDer Streit um deinen Dienst 42 ist entschieden - die ganze Belohnung geht an den Nehmer, zurueck kommt nichts."),
                new Zeile(AuftragSatz.BEITRITT_DIENST, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfBei deinem Dienst 42 tat sich etwas - schau am Auftragsbrett nach."),
                new Zeile(AuftragSatz.NEHMER_ABGENOMMEN, 1L,
                        Einsatz.von("nr", "42").mit("betrag", "1.000 Mark"),
                        "&#73bf96Dein Dienst 42 ist abgenommen - 1.000 Mark sind auf deinem Konto."),
                new Zeile(AuftragSatz.NEHMER_STREIT, 1L,
                        Einsatz.von("nr", "42"),
                        "&#d9564dDer Geber hat deinen Dienst 42 abgelehnt - die Belohnung bleibt hinterlegt, das Team entscheidet den Streit."),
                new Zeile(AuftragSatz.NEHMER_ENTSCHIEDEN, 1L,
                        Einsatz.von("nr", "42").mit("betrag", "600 Mark"),
                        "&#73bf96Der Streit um deinen Dienst 42 ist entschieden - dein Anteil, 600 Mark, ist auf deinem Konto."),
                new Zeile(AuftragSatz.NEHMER_ENTSCHIEDEN_NICHTS, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfDer Streit um deinen Dienst 42 ist entschieden - die Belohnung geht ganz an den Geber zurueck."),
                new Zeile(AuftragSatz.NEHMER_ABGELAUFEN, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfDein angenommener Dienst 42 ist abgelaufen, ohne dass du ihn fertig gemeldet hast - die Belohnung ging an den Geber zurueck."),
                new Zeile(AuftragSatz.NEHMER_SONST, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfBei deinem angenommenen Dienst 42 tat sich etwas - schau am Auftragsbrett nach."),
                new Zeile(AuftragSatz.NEHMER_SAMMEL, 1L,
                        Einsatz.von("anzahl", "5"),
                        "&#73bf96Waehrend du weg warst, tat sich bei 5 deiner angenommenen Dienste etwas - schau am Auftragsbrett nach."),
                new Zeile(AuftragSatz.SCHLICHTEN_SELBST, 1L,
                        Einsatz.keine(),
                        "&#d9564dDieser Streit betrifft dich selbst - ihn entscheidet ein anderes Teammitglied. Nichts gebucht."),
                // Der abgelaufene Dienst beim Beitritt [A17]: nur {nr}, kein "von".
                new Zeile(AuftragSatz.BEITRITT_DIENST_ABGELAUFEN, 1L,
                        Einsatz.von("nr", "42"),
                        "&#a5b4bfWaehrend du weg warst, lief dein Dienst 42 ab - die Belohnung ist zurueck auf deinem Konto."),
                // BAHN-A: neue Eintraege direkt UEBER dieser Zeile
                // /haus [08.12.2026, B2] - die Bilder aus dem roten Lauf.
                new Zeile(HausSatz.KONSOLE, 1L, Einsatz.keine(),
                        "&#a5b4bf/haus gehoert einem Spieler - auf der Konsole gibt es keine Haeuser."),
                new Zeile(HausSatz.STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDie Hausmiete ist gerade nicht erreichbar - versuche es gleich noch einmal."),
                new Zeile(HausSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - schau mit /haus nach, bevor du es wiederholst."),
                new Zeile(HausSatz.VERALTET, 1L, Einsatz.keine(),
                        "&#d9564dDas Haus hat sich gerade geaendert - schau mit /haus nach und versuche es noch einmal."),
                new Zeile(HausSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dHaeuser werden gerade nicht vermietet."),
                new Zeile(HausSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bHaeuser in Altfurt"),
                new Zeile(HausSatz.KEINS, 1L, Einsatz.keine(),
                        "&#a5b4bfDu mietest kein Haus."),
                new Zeile(HausSatz.EIGEN, 1L, Einsatz.von("haus", "anker").mit("stufe", "patrizier").mit("miete", sprache.betrag(1_000L)).mit("tag", sprache.muster(HausSatz.TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfHaus anker (patrizier): &#c6a15b1.000 Mark&#a5b4bf je Woche, bezahlt bis 13.12.2026"),
                new Zeile(HausSatz.EIGEN_GESPERRT, 1L, Einsatz.von("haus", "anker").mit("schuld", sprache.betrag(1_000L)),
                        "&#d9564dHaus anker ist GESPERRT - offene Miete 1.000 Mark.&#a5b4bf Begleichen: /haus zahlen"),
                new Zeile(HausSatz.EIGEN_GEKUENDIGT, 1L, Einsatz.von("haus", "anker").mit("tag", sprache.muster(HausSatz.TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#a5b4bfHaus anker: gekuendigt, dein bis 13.12.2026 - danach kommt die Kaution zurueck."),
                new Zeile(HausSatz.GAESTE, 1L, Einsatz.von("liste", "Anna, Bert"),
                        "&#6e7a82  Gaeste: Anna, Bert"),
                new Zeile(HausSatz.SCHULD, 1L, Einsatz.von("schuld", sprache.betrag(1_000L)),
                        "&#d9564dOffene Hausmiete: 1.000 Mark - solange mietest du kein weiteres Haus.&#a5b4bf /haus zahlen"),
                new Zeile(HausSatz.FREI_KOPF, 1L, Einsatz.keine(),
                        "&#a5b4bfFrei (erste Woche und Kaution sofort, dann jede Woche aus dem Guthaben):"),
                new Zeile(HausSatz.FREI, 1L, Einsatz.von("haus", "kate").mit("name", "Kate am Bach").mit("stufe", "hof").mit("miete", sprache.betrag(300L)),
                        "&#a5b4bf  Kate am Bach (kate, hof): &#c6a15b300 Mark&#a5b4bf je Woche"),
                new Zeile(HausSatz.FREI_KEINS, 1L, Einsatz.keine(),
                        "&#a5b4bf  Gerade ist kein Haus frei."),
                new Zeile(HausSatz.ANGEBOT, 1L, Einsatz.von("haus", "anker").mit("name", "Am Anker").mit("stufe", "patrizier").mit("miete", sprache.betrag(1_000L)).mit("kaution", sprache.betrag(1_000L)).mit("betrag", sprache.betrag(2_000L)),
                        "&#a5b4bfHaus Am Anker (patrizier): &#c6a15b1.000 Mark&#a5b4bf je Woche plus &#c6a15b1.000 Mark&#a5b4bf Kaution - zusammen &#c6a15b2.000 Mark&#a5b4bf sofort. Bestaetigen: /haus mieten anker bestaetigen"),
                new Zeile(HausSatz.GEMIETET, 1L, Einsatz.von("haus", "anker").mit("betrag", sprache.betrag(2_000L)).mit("tag", sprache.muster(HausSatz.TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#73bf96Haus anker gemietet - 2.000 Mark gezahlt, bezahlt bis 13.12.2026. Danach bucht der Wochenlauf die Miete aus deinem Guthaben."),
                new Zeile(HausSatz.UNBEKANNT, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dEin Haus anker gibt es nicht - /haus zeigt die freien."),
                new Zeile(HausSatz.BELEGT, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dHaus anker ist schon vermietet."),
                new Zeile(HausSatz.HOECHSTZAHL, 1L, Einsatz.von("anzahl", 1),
                        "&#d9564dMehr Haeuser gehen nicht - die Hoechstzahl je Spieler ist 1."),
                new Zeile(HausSatz.GESPERRT_MIETEN, 1L, Einsatz.von("schuld", sprache.betrag(1_000L)),
                        "&#d9564dErst die offene Hausmiete zahlen (1.000 Mark) - solange mietest du kein Haus.&#a5b4bf /haus zahlen"),
                new Zeile(HausSatz.ZU_WENIG, 1L, Einsatz.von("betrag", sprache.betrag(2_000L)),
                        "&#d9564dDein Guthaben reicht nicht - noetig sind 2.000 Mark."),
                new Zeile(HausSatz.NEUES_ANGEBOT, 1L, Einsatz.von("betrag", sprache.betrag(2_000L)),
                        "&#d9564dDer Preis hat sich geaendert: jetzt 2.000 Mark. Nichts gebucht - bitte noch einmal bestaetigen."),
                new Zeile(HausSatz.ZAHLEN_NICHTS, 1L, Einsatz.keine(),
                        "&#a5b4bfKeine offene Hausmiete."),
                new Zeile(HausSatz.ZAHLEN_BEZAHLT, 1L, Einsatz.von("betrag", sprache.betrag(1_000L)),
                        "&#73bf96Offene Hausmiete bezahlt: 1.000 Mark."),
                new Zeile(HausSatz.ZAHLEN_REST, 1L, Einsatz.von("betrag", sprache.betrag(1_000L)).mit("rest", sprache.betrag(300L)),
                        "&#a5b4bfBezahlt: 1.000 Mark.&#d9564d Offen bleiben 300 Mark - dafuer reicht dein Guthaben nicht."),
                new Zeile(HausSatz.ZAHLEN_LEER, 1L, Einsatz.von("rest", sprache.betrag(300L)),
                        "&#d9564dDein Guthaben reicht nicht - offen bleiben 300 Mark."),
                new Zeile(HausSatz.KUENDIGEN_FRAGE, 1L, Einsatz.von("haus", "anker").mit("name", "Am Anker").mit("tag", sprache.muster(HausSatz.TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))).mit("kaution", sprache.betrag(1_000L)),
                        "&#a5b4bfHaus Am Anker kuendigen? Es bleibt dein bis 13.12.2026, dann kommt die Kaution (1.000 Mark) zurueck. Bestaetigen: /haus kuendigen anker bestaetigen"),
                new Zeile(HausSatz.GEKUENDIGT, 1L, Einsatz.von("haus", "anker").mit("tag", sprache.muster(HausSatz.TAG_MUSTER).format(java.time.LocalDate.parse("2026-12-13"))),
                        "&#73bf96Haus anker gekuendigt - dein bis 13.12.2026, dann kommt die Kaution zurueck."),
                new Zeile(HausSatz.KEIN_VERTRAG, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dDu mietest kein Haus anker."),
                new Zeile(HausSatz.SCHON_GEKUENDIGT, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dHaus anker ist schon gekuendigt."),
                new Zeile(HausSatz.KUENDIGEN_GESPERRT, 1L, Einsatz.von("haus", "anker").mit("schuld", sprache.betrag(1_000L)),
                        "&#d9564dHaus anker ist gesperrt - erst die offene Miete zahlen (1.000 Mark), dann kuendigen."),
                new Zeile(HausSatz.KEIN_HAUS, 1L, Einsatz.keine(),
                        "&#d9564dGaeste laedt nur ein, wer ein Haus mietet."),
                new Zeile(HausSatz.MEHRERE, 1L, Einsatz.von("liste", "anker, kate"),
                        "&#d9564dDu mietest mehrere Haeuser (anker, kate) - Gaeste per Befehl gehen nur bei einem Haus."),
                new Zeile(HausSatz.GAST_UNBEKANNT, 1L, Einsatz.von("name", "Bert"),
                        "&#d9564dEinen Spieler Bert kennt der Server nicht."),
                new Zeile(HausSatz.GAST_DAZU, 1L, Einsatz.von("haus", "anker").mit("name", "Bert"),
                        "&#73bf96Bert ist jetzt Gast in Haus anker."),
                new Zeile(HausSatz.GAST_WEG, 1L, Einsatz.von("haus", "anker").mit("name", "Bert"),
                        "&#73bf96Bert ist kein Gast mehr in Haus anker."),
                new Zeile(HausSatz.GAST_SCHON, 1L, Einsatz.von("name", "Bert"),
                        "&#d9564dBert ist schon dein Gast."),
                new Zeile(HausSatz.GAST_KEINER, 1L, Einsatz.von("name", "Bert"),
                        "&#d9564dBert ist nicht dein Gast."),
                new Zeile(HausSatz.GAST_SELBST, 1L, Einsatz.keine(),
                        "&#d9564dDu wohnst schon hier."),
                new Zeile(HausSatz.GAST_DECKEL, 1L, Einsatz.von("anzahl", 8),
                        "&#d9564dMehr Gaeste gehen nicht - hoechstens 8 je Haus."),
                new Zeile(HausSatz.GAST_GESPERRT, 1L, Einsatz.von("schuld", sprache.betrag(1_000L)),
                        "&#d9564dErst die offene Miete zahlen (1.000 Mark) - solange laedt das Haus niemanden ein."),
                new Zeile(HausSatz.GERAEUMT_TEAM, 1L, Einsatz.von("haus", "anker").mit("schuld", sprache.betrag(1_000L)),
                        "&#73bf96Haus anker geraeumt. Offene Miete als Hausschuld: 1.000 Mark, die Kaution ist verfallen."),
                new Zeile(HausSatz.RAEUMEN_FREI, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dHaus anker ist nicht vermietet."),
                new Zeile(HausSatz.MELDUNG_GESPERRT, 1L, Einsatz.von("haus", "anker").mit("schuld", sprache.betrag(1_000L)),
                        "&#d9564dDie Miete fuer Haus anker fehlt - das Haus ist gesperrt, offen 1.000 Mark.&#a5b4bf /haus zahlen"),
                new Zeile(HausSatz.MELDUNG_GERAEUMT, 1L, Einsatz.von("haus", "anker").mit("schuld", sprache.betrag(1_000L)),
                        "&#d9564dHaus anker ist geraeumt - zu lange keine Miete. Hausschuld nach der Kaution: 1.000 Mark."),
                new Zeile(HausSatz.MELDUNG_BEENDET, 1L, Einsatz.von("haus", "anker").mit("kaution", sprache.betrag(1_000L)),
                        "&#a5b4bfDein Mietvertrag fuer Haus anker ist zu Ende - die Kaution (1.000 Mark) ist zurueck."),
                new Zeile(HausSatz.MELDUNG_RAEUMUNG_TEAM, 1L, Einsatz.von("haus", "anker").mit("grund", "Probe"),
                        "&#d9564dDas Team hat Haus anker geraeumt: Probe"),
                // B3: der Handbalken des Hausschutzes.
                new Zeile(HausSatz.SCHUTZ_FREI, 1L, Einsatz.von("haus", "Anker"),
                        "&#d9564dHaus Anker ist zu vermieten - anschauen ja, einrichten nein."),
                new Zeile(HausSatz.SCHUTZ_FREMD, 1L, Einsatz.von("haus", "Anker").mit("spieler", "Mira"),
                        "&#d9564dHaus Anker - bewohnt von Mira."),
                new Zeile(HausSatz.SCHUTZ_GESPERRT, 1L, Einsatz.von("haus", "Anker").mit("schuld", sprache.betrag(2_000L)),
                        "&#d9564dMiete offen: 2.000 Mark - Haus Anker bleibt zu, bis sie bezahlt ist."),
                // Das Hausmenue [09.12.2026, B5].
                new Zeile(HausSatz.MENUE_INFO_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bHaeuser in Altfurt"),
                new Zeile(HausSatz.MENUE_INFO_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfOben deine Haeuser, darunter alle. Klick auf ein Haus zeigt es."),
                new Zeile(HausSatz.MENUE_HAUS_NAME, 1L, Einsatz.von("haus", "Anker"),
                        "&#c6a15bAnker"),
                new Zeile(HausSatz.MENUE_FREI, 1L, Einsatz.von("stufe", "patrizier").mit("miete", sprache.betrag(1_000L)),
                        "&#a5b4bfpatrizier - zu vermieten, &#c6a15b1.000 Mark&#a5b4bf je Woche"),
                new Zeile(HausSatz.MENUE_BEWOHNT, 1L, Einsatz.von("stufe", "patrizier").mit("spieler", "Mira"),
                        "&#a5b4bfpatrizier - bewohnt von Mira"),
                new Zeile(HausSatz.MENUE_GESPERRT, 1L, Einsatz.von("schuld", sprache.betrag(2_000L)),
                        "&#d9564dGesperrt - offene Miete 2.000 Mark"),
                new Zeile(HausSatz.MENUE_EIGEN, 1L, Einsatz.von("stufe", "patrizier").mit("miete", sprache.betrag(1_000L)).mit("tag", "14.12.2026"),
                        "&#a5b4bfpatrizier - dein Haus, &#c6a15b1.000 Mark&#a5b4bf je Woche, bezahlt bis 14.12.2026"),
                new Zeile(HausSatz.MENUE_MIETEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Mieten"),
                new Zeile(HausSatz.MENUE_MIETEN_ERKLAERUNG, 1L, Einsatz.von("miete", sprache.betrag(1_000L)).mit("kaution", sprache.betrag(1_000L)),
                        "&#a5b4bfErste Woche &#c6a15b1.000 Mark&#a5b4bf und Kaution &#c6a15b1.000 Mark"),
                new Zeile(HausSatz.MENUE_JA_MIETEN, 1L, Einsatz.von("haus", "Anker").mit("preis", sprache.betrag(2_000L)),
                        "&#a5b4bfGebucht wird genau 2.000 Mark fuer Haus Anker - erste Woche und Kaution."),
                new Zeile(HausSatz.MENUE_ZAHLEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Hausschuld zahlen"),
                new Zeile(HausSatz.MENUE_ZAHLEN_ERKLAERUNG, 1L, Einsatz.von("schuld", sprache.betrag(2_000L)),
                        "&#a5b4bfOffen: &#c6a15b2.000 Mark"),
                new Zeile(HausSatz.MENUE_JA_ZAHLEN, 1L, Einsatz.von("preis", sprache.betrag(2_000L)),
                        "&#a5b4bfGezahlt wird bis zu 2.000 Mark, soweit dein Guthaben reicht."),
                new Zeile(HausSatz.MENUE_KUENDIGEN_NAME, 1L, Einsatz.keine(),
                        "&#d9564dKuendigen"),
                new Zeile(HausSatz.MENUE_KUENDIGEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfEndet mit der bezahlten Woche, dann kommt die Kaution zurueck."),
                new Zeile(HausSatz.MENUE_JA_KUENDIGEN_NAME, 1L, Einsatz.keine(),
                        "&#d9564dJa, kuendigen"),
                new Zeile(HausSatz.MENUE_JA_KUENDIGEN, 1L, Einsatz.von("haus", "Anker"),
                        "&#a5b4bfHaus Anker wird gekuendigt. Beim Auszug wird zurueckgebaut, dein Hausrat geht zum Kaemmerer."),
                new Zeile(HausSatz.MENUE_GAESTE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bGaeste"),
                new Zeile(HausSatz.MENUE_GAESTE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWer deine Tueren und Truhen benutzen darf."),
                new Zeile(HausSatz.MENUE_GAST_NAME, 1L, Einsatz.von("name", "Mira"),
                        "&#c6a15bMira"),
                new Zeile(HausSatz.MENUE_GAST_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Klick: ausladen"),
                new Zeile(HausSatz.MENUE_EINLADEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Gast einladen"),
                new Zeile(HausSatz.MENUE_EINLADEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Schlaegt /haus gast und den Namen vor"),
                new Zeile(HausSatz.MENUE_FERN, 1L, Einsatz.keine(),
                        "&#d9564dDafuer musst du beim Hausverwalter, beim Kaemmerer oder am Tuerschild des Hauses stehen. Nichts gebucht."),
                new Zeile(HausSatz.SCHILD_FREI, 1L, Einsatz.keine(),
                        "Zu vermieten\nRechtsklick"),
                new Zeile(HausSatz.SCHILD_BEWOHNT, 1L, Einsatz.von("haus", "Anker").mit("spieler", "Mira"),
                        "Anker\nbewohnt von\nMira"),
                // B7: das Namensschild (Knopf, Fenster, Antwort).
                new Zeile(HausSatz.MENUE_SCHILD_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Namensschild"),
                new Zeile(HausSatz.MENUE_SCHILD_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Text am Schild deines Hauses - kostenlos."),
                new Zeile(HausSatz.MENUE_SCHILD_NEU, 1L, Einsatz.keine(),
                        "&#d9564dDein Schild zeigt nichts Lesbares - am Haus steht der Hausname. Setze es hier neu."),
                new Zeile(HausSatz.SCHILD_EINGABE_TITEL, 1L, Einsatz.von("haus", "Zum Anker"),
                        "&#c6a15bNamensschild - Zum Anker"),
                new Zeile(HausSatz.SCHILD_EINGABE_FELD, 1L, Einsatz.von("laenge", 24),
                        "&#a5b4bfBis 24 Zeichen: Buchstaben, Ziffern, Leerzeichen und . , ' ! ? -"),
                new Zeile(HausSatz.SCHILD_GESETZT, 1L, Einsatz.von("haus", "anker").mit("text", "Zum Anker"),
                        "&#73bf96Das Schild an Haus anker lautet jetzt: Zum Anker"),
                new Zeile(HausSatz.SCHILD_UNBRAUCHBAR, 1L, Einsatz.von("laenge", 24),
                        "&#d9564dDas geht nicht aufs Schild: bis 24 Zeichen, nur Buchstaben, Ziffern, Leerzeichen"
                        + " und . , ' ! ? - Nichts gespeichert."),
                // B7: der Heimweg (/haus heim und Knopf).
                new Zeile(HausSatz.MENUE_HEIM_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Heim"),
                new Zeile(HausSatz.MENUE_HEIM_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfReise zu deinem Haus - kostet wie ein Heimatpunkt."),
                new Zeile(HausSatz.HEIM_KEIN_HAUS, 1L, Einsatz.keine(),
                        "&#d9564dDu mietest kein Haus."),
                new Zeile(HausSatz.HEIM_MEHRERE, 1L, Einsatz.von("liste", "anker, kate"),
                        "&#d9564dDu mietest mehrere Haeuser (anker, kate) - nenne eines: /haus heim und der Name."),
                new Zeile(HausSatz.HEIM_GESPERRT, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dHaus anker ist gesperrt, bis die Miete bezahlt ist."),
                new Zeile(HausSatz.HEIM_KEIN_PUNKT, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dFuer Haus anker ist kein Heimpunkt eingetragen."),
                // B8: die Beitrittshinweise mit dem Anzeigenamen.
                new Zeile(HausSatz.HINWEIS_SPERRE, 1L, Einsatz.von("haus", "Am Anker"),
                        "&#d9564dWaehrend du fort warst, wurde Haus Am Anker gesperrt - die Miete fehlt.&#a5b4bf /haus zahlen"),
                new Zeile(HausSatz.HINWEIS_RAEUMUNG, 1L, Einsatz.von("haus", "Am Anker"),
                        "&#d9564dWaehrend du fort warst, wurde Haus Am Anker geraeumt.&#a5b4bf Eine Hausschuld zeigt /haus."),
                new Zeile(HausSatz.HINWEIS_ENDE, 1L, Einsatz.von("haus", "Am Anker"),
                        "&#a5b4bfWaehrend du fort warst, endete dein Mietvertrag fuer Haus Am Anker."),
                // B9: der Innenausbau.
                new Zeile(HausSatz.MIETEN_GERAEUMT, 1L, Einsatz.von("haus", "Anker"),
                        "&#d9564dHaus Anker wird gerade geraeumt - bald ist es wieder frei."),
                new Zeile(HausSatz.SCHUTZ_FEST, 1L, Einsatz.von("haus", "Anker"),
                        "&#d9564dDas gehoert zum Haus Anker - es bleibt stehen."),
                new Zeile(HausSatz.SCHUTZ_SHULKER, 1L, Einsatz.keine(),
                        "&#d9564dShulkerkisten kommen nicht ins Haus - der Rueckbau kennt ihren Inhalt nicht."),
                new Zeile(HausSatz.RUECKBAU_FERTIG, 1L, Einsatz.von("haus", "Anker"),
                        "&#a5b4bfHaus Anker ist zurueckgebaut - dein Hausrat liegt beim Kaemmerer."),
                new Zeile(HausSatz.SCHUTZ_WEG, 1L, Einsatz.keine(),
                        "&#d9564dIm Haus nur Bloecke setzen und abbauen - das hier kaeme beim Auszug nicht zurueck."),
                // B14: Hausrat beim Kaemmerer - der Ort EINMAL beim Beitritt.
                new Zeile(HausSatz.HINWEIS_RUECKBAU, 1L, Einsatz.von("haus", "Am Anker"),
                        "&#a5b4bfWaehrend du fort warst, wurde Haus Am Anker zurueckgebaut."),
                new Zeile(HausSatz.HINWEIS_SCHILD, 1L, Einsatz.von("haus", "Am Anker"),
                        "&#d9564dDas Namensschild an Haus Am Anker zeigt nichts Lesbares - am Haus steht darum der Hausname.&#a5b4bf Neu setzen im Hausmenue beim Hausverwalter oder am Hausschild: Knopf Namensschild."),
                new Zeile(MarkSatz.BANKFACH_KAEMMERER_BEITRITT, 1L, Einsatz.keine(),
                        "&#a5b4bfBeim Kaemmerer im Muenzhaus liegt Ware fuer dich - abholen kannst du sie nur dort."),
                // BAHN-B: neue Eintraege direkt UEBER dieser Zeile
                // Teil 8 M2: Ablauf und Erinnerung der Mitgliedschaft.
                new Zeile(MitgliedSatz.ABGELAUFEN, 1L, Einsatz.von("stufe", "stifter"),
                        "&#d9564dDeine Mitgliedschaft (stifter) ist abgelaufen - Gebautes"
                                + " bleibt."),
                new Zeile(MitgliedSatz.ERINNERUNG, 1L,
                        Einsatz.von("stufe", "foerderer").mit("datum", "11.12.2026"),
                        "&#e3c57eDeine Mitgliedschaft (foerderer) endet am 11.12.2026 -"
                                + " verlaengern geht im Shop der Spielerseite."),
                // /mitglied [C12].
                new Zeile(MitgliedSatz.STAND_STUFE, 1L,
                        Einsatz.von("stufe", "stifter").mit("datum", "31.12.2026"), "&#c6a15bDeine Mitgliedschaft: stifter bis 31.12.2026"),
                new Zeile(MitgliedSatz.STAND_KEINE, 1L, Einsatz.keine(), "&#a5b4bfDu hast gerade keine Mitgliedsstufe - eine gibt es im Shop der Spielerseite."),
                new Zeile(MitgliedSatz.STAND_LEIHE_KEINE, 1L, Einsatz.keine(), "&#a5b4bfDeine Stufe leiht keinen Schmuck."),
                new Zeile(MitgliedSatz.STAND_ABZEICHEN_AN, 1L, Einsatz.keine(), "&#a5b4bfAbzeichen vor dem Namen: an - abschalten mit /mitglied abzeichen aus"),
                new Zeile(MitgliedSatz.STAND_ABZEICHEN_AUS, 1L, Einsatz.keine(), "&#a5b4bfAbzeichen vor dem Namen: aus - einschalten mit /mitglied abzeichen an"),
                new Zeile(MitgliedSatz.STAND_TAFEL_AN, 1L, Einsatz.keine(), "&#a5b4bfStiftertafel: du stehst darauf - /mitglied tafel aus"),
                new Zeile(MitgliedSatz.STAND_TAFEL_AUS, 1L, Einsatz.keine(), "&#a5b4bfStiftertafel: du stehst nicht darauf - /mitglied tafel an"),
                new Zeile(MitgliedSatz.ABZEICHEN_AN, 1L, Einsatz.keine(), "&#73bf96Dein Abzeichen steht wieder vor deinem Namen, solange deine Stufe gilt."),
                new Zeile(MitgliedSatz.ABZEICHEN_AUS, 1L, Einsatz.keine(), "&#73bf96Dein Abzeichen ist ausgeblendet."),
                new Zeile(MitgliedSatz.HINWEIS_ABZEICHEN, 1L, Einsatz.keine(), "&#a5b4bf/mitglied abzeichen an|aus - das Abzeichen vor deinem Namen zeigen oder ausblenden"),
                new Zeile(MitgliedSatz.TAFEL_AN, 1L, Einsatz.keine(), "&#73bf96Du stehst kuenftig auf der Stiftertafel."),
                new Zeile(MitgliedSatz.TAFEL_AUS, 1L, Einsatz.keine(), "&#73bf96Du stehst nicht auf der Stiftertafel."),
                new Zeile(MitgliedSatz.HINWEIS_TAFEL, 1L, Einsatz.keine(), "&#a5b4bf/mitglied tafel an|aus - auf der Stiftertafel stehen oder nicht"),
                new Zeile(MitgliedSatz.GESTOERT, 1L, Einsatz.keine(), "&#d9564dDas liess sich gerade nicht speichern - versuch es gleich noch einmal."),
                new Zeile(MitgliedSatz.NUR_SPIELER, 1L, Einsatz.keine(), "&#d9564dEine Mitgliedschaft hat nur ein Spieler."),
                new Zeile(MitgliedSatz.STAND_LEIHE, 1L,
                        Einsatz.von("leihe", "Gruener Name, Glutspur"), "&#a5b4bfGeliehen, solange die Stufe gilt: Gruener Name, Glutspur"),
                // Der Stall [09.12.2026, C5]: Menue des Stallmeisters und Antworten.
                new Zeile(StallSatz.PFERD_NAME, 1L,
                        Einsatz.von("name", "Blitz"),
                        "&#c6a15bDein Pferd Blitz"),
                new Zeile(StallSatz.PFERD_ERKLAERUNG, 1L,
                        Einsatz.von("fell", "black").mit("abzeichen", "none").mit("tempo", 2).mit("sprung", 0).mit("leben", 5),
                        "&#a5b4bfFell black, Abzeichen none - Tempo 2, Sprung 0, Leben 5"),
                new Zeile(StallSatz.KAUFEN_NAME, 1L,
                        Einsatz.von("preis", sprache.betrag(10_000L)),
                        "&#73bf96Pferd kaufen (10.000 Mark)"),
                new Zeile(StallSatz.KAUFEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfFell und Abzeichen waehlst du selbst, die Werte beginnen bei Stufe 0."),
                new Zeile(StallSatz.FELL_NAME, 1L,
                        Einsatz.von("fell", "black"),
                        "&#c6a15bFell: black"),
                new Zeile(StallSatz.FELL_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Klick: dieses Fell waehlen"),
                new Zeile(StallSatz.ABZEICHEN_NAME, 1L,
                        Einsatz.von("abzeichen", "white_dots"),
                        "&#c6a15bAbzeichen: white_dots"),
                new Zeile(StallSatz.ABZEICHEN_ERKLAERUNG, 1L,
                        Einsatz.von("fell", "black"),
                        "&#6e7a82Zum Fell black - Klick: waehlen"),
                new Zeile(StallSatz.VORSCHAU_NAME, 1L,
                        Einsatz.von("fell", "black").mit("abzeichen", "white_dots"),
                        "&#c6a15bDein neues Pferd: black, white_dots"),
                new Zeile(StallSatz.VORSCHAU_ERKLAERUNG, 1L,
                        Einsatz.von("preis", sprache.betrag(10_000L)),
                        "&#a5b4bfAlle Werte auf Stufe 0. Preis 10.000 Mark."),
                new Zeile(StallSatz.AUFWERTEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Aufwerten"),
                new Zeile(StallSatz.AUFWERTEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfTempo, Sprung und Leben in Stufen - jede Stufe kostet das Doppelte der vorigen."),
                new Zeile(StallSatz.RUESTUNG_NAME, 1L,
                        Einsatz.von("art", "iron_horse_armor"),
                        "&#73bf96Ruestung (jetzt: iron_horse_armor)"),
                new Zeile(StallSatz.RUESTUNG_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfEine Pferderuestung - bezahlt in Mark, sie ersetzt die alte."
                        + " Eine Pferdedecke faerbt nur Leder; auf anderer Ruestung ruht sie."),
                new Zeile(StallSatz.RUESTUNG_ART_NAME, 1L,
                        Einsatz.von("art", "iron_horse_armor").mit("preis", sprache.betrag(6_000L)),
                        "&#c6a15biron_horse_armor fuer 6.000 Mark"),
                new Zeile(StallSatz.RUESTUNG_ART_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Klick: diese Ruestung waehlen"),
                new Zeile(StallSatz.GERUESTET, 1L,
                        Einsatz.von("art", "iron_horse_armor").mit("preis", sprache.betrag(6_000L)),
                        "&#73bf96Dein Pferd traegt jetzt iron_horse_armor - bezahlt 6.000 Mark."),
                new Zeile(StallSatz.GLEICH, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas traegt dein Pferd schon."),
                new Zeile(StallSatz.KOSMETIK_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bKosmetik"),
                new Zeile(StallSatz.KOSMETIK_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Schmuck fuer dein Pferd gibt es im Muenzhaus."),
                new Zeile(StallSatz.STUFE_ERREICHT, 1L,
                        Einsatz.von("eigenschaft", "Tempo").mit("stufe", 1),
                        "&#73bf96Tempo 1 - erreicht"),
                new Zeile(StallSatz.STUFE_NAECHSTE, 1L,
                        Einsatz.von("eigenschaft", "Tempo").mit("stufe", 2).mit("preis", sprache.betrag(8_000L)),
                        "&#c6a15bTempo 2 fuer 8.000 Mark"),
                new Zeile(StallSatz.STUFE_OFFEN, 1L,
                        Einsatz.von("eigenschaft", "Tempo").mit("stufe", 3),
                        "&#6e7a82Tempo 3"),
                new Zeile(StallSatz.STUFE_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Stufen gehen nur der Reihe nach."),
                new Zeile(StallSatz.JA_ERKLAERUNG, 1L,
                        Einsatz.von("preis", sprache.betrag(10_000L)),
                        "&#a5b4bfBezahlt wird genau 10.000 Mark aus deinem Guthaben."),
                new Zeile(StallSatz.GEKAUFT, 1L,
                        Einsatz.von("preis", sprache.betrag(10_000L)),
                        "&#73bf96Dein Pferd gehoert dir - bezahlt 10.000 Mark.&#a5b4bf Rufen kannst du es mit /pferd rufen; aufwerten geht hier beim Stallmeister."),
                new Zeile(StallSatz.AUFGEWERTET, 1L,
                        Einsatz.von("eigenschaft", "Sprung").mit("stufe", 2).mit("preis", sprache.betrag(6_000L)),
                        "&#73bf96Sprung steht jetzt auf Stufe 2 - bezahlt 6.000 Mark."),
                new Zeile(StallSatz.AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dDer Stall verkauft gerade nichts."),
                new Zeile(StallSatz.UNGUELTIG, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas gibt es im Stall nicht - waehle im Menue neu."),
                new Zeile(StallSatz.SCHON_PFERD, 1L,
                        Einsatz.keine(),
                        "&#d9564dDu hast schon ein Pferd - werte es lieber auf."),
                new Zeile(StallSatz.KEIN_PFERD, 1L,
                        Einsatz.keine(),
                        "&#d9564dDu hast noch kein Pferd - kaufe zuerst eins."),
                new Zeile(StallSatz.STUFE_MAX, 1L,
                        Einsatz.keine(),
                        "&#d9564dDiese Eigenschaft ist schon auf der hoechsten Stufe."),
                new Zeile(StallSatz.NEUES_ANGEBOT, 1L,
                        Einsatz.von("preis", sprache.betrag(12_000L)),
                        "&#d9564dDer Preis hat sich gerade geaendert - jetzt 12.000 Mark. Bitte noch einmal bestaetigen."),
                new Zeile(StallSatz.ZU_WENIG_GELD, 1L,
                        Einsatz.von("preis", sprache.betrag(10_000L)),
                        "&#d9564dDafuer fehlt dir Geld - es kostet 10.000 Mark."),
                new Zeile(StallSatz.UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - vielleicht gebucht. Das Team prueft; schau beim Stallmeister nach, bevor du es wiederholst."),
                new Zeile(StallSatz.FERN, 1L,
                        Einsatz.von("reichweite", 6),
                        "&#d9564dTritt naeher an den Stallmeister heran - hoechstens 6 Bloecke."),
                new Zeile(StallSatz.NAME_KNOPF, 1L,
                        Einsatz.von("name", "blitz"),
                        "&#73bf96Name (jetzt: blitz)"),
                new Zeile(StallSatz.NAME_KNOPF_ERKLAERUNG, 1L,
                        Einsatz.von("preis", sprache.betrag(2_500L)),
                        "&#a5b4bfEin neuer Name kostet 2.500 Mark."),
                new Zeile(StallSatz.NAME_KNOPF_FREI, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDer erste Name ist frei."),
                new Zeile(StallSatz.NAME_EINGABE_TITEL, 1L,
                        Einsatz.keine(),
                        "&#c6a15bWie soll dein Pferd heissen?"),
                new Zeile(StallSatz.NAME_EINGABE_FELD, 1L,
                        Einsatz.von("min", 3).mit("max", 32),
                        "&#a5b4bfName, 3 bis 32 Zeichen: a-z, 0-9 und -"),
                new Zeile(StallSatz.NAME_VORSCHAU, 1L,
                        Einsatz.von("name", "donner"),
                        "&#c6a15bNeuer Name: donner"),
                new Zeile(StallSatz.NAME_JA_FREI, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDer erste Name ist frei - es wird nichts abgebucht."),
                // [C12] Der Ruf-Knopf.
                new Zeile(StallSatz.RUFEN_NAME, 1L, Einsatz.keine(), "&#73bf96Pferd rufen"),
                new Zeile(StallSatz.RUFEN_ERKLAERUNG, 1L, Einsatz.keine(), "&#a5b4bfKlick: dein Pferd kommt zu dir - wie mit /pferd rufen."),
                new Zeile(StallSatz.BENANNT, 1L,
                        Einsatz.von("name", "donner").mit("preis", sprache.betrag(2_500L)),
                        "&#73bf96Dein Pferd heisst jetzt donner - bezahlt 2.500 Mark."),
                new Zeile(StallSatz.BENANNT_FREI, 1L,
                        Einsatz.von("name", "blitz"),
                        "&#73bf96Dein Pferd heisst jetzt blitz. Der erste Name war frei."),
                // C8: das Rufen (/pferd).
                new Zeile(StallSatz.RUF_UEBERBLICK, 1L,
                        Einsatz.von("preis", sprache.betrag(50L)),
                        "&#a5b4bf/pferd rufen - dein Pferd herbeirufen (50 Mark); /pferd heim - zurueck in den Stall"),
                new Zeile(StallSatz.RUF_UEBERBLICK_FREI, 1L,
                        Einsatz.keine(),
                        "&#a5b4bf/pferd rufen - dein Pferd herbeirufen; /pferd heim - zurueck in den Stall"),
                new Zeile(StallSatz.RUF_GERUFEN, 1L,
                        Einsatz.von("preis", sprache.betrag(50L)),
                        "&#73bf96Dein Pferd ist da - bezahlt 50 Mark."),
                new Zeile(StallSatz.RUF_GERUFEN_FREI, 1L,
                        Einsatz.keine(),
                        "&#73bf96Dein Pferd ist da."),
                new Zeile(StallSatz.RUF_HEIM, 1L,
                        Einsatz.keine(),
                        "&#73bf96Dein Pferd ist zurueck im Stall."),
                new Zeile(StallSatz.RUF_HEIM_KEINS, 1L,
                        Einsatz.keine(),
                        "&#d9564dDu hast gerade kein Pferd draussen."),
                new Zeile(StallSatz.RUF_WELT, 1L,
                        Einsatz.keine(),
                        "&#d9564dIn dieser Welt kannst du dein Pferd nicht rufen."),
                new Zeile(StallSatz.RUF_WASSER, 1L,
                        Einsatz.keine(),
                        "&#d9564dIm Wasser kannst du dein Pferd nicht rufen."),
                new Zeile(StallSatz.RUF_FAHRZEUG, 1L,
                        Einsatz.keine(),
                        "&#d9564dSteig erst ab - aus einem Fahrzeug rufst du kein Pferd."),
                new Zeile(StallSatz.RUF_RENNEN, 1L,
                        Einsatz.keine(),
                        "&#d9564dWaehrend eines Rennens rufst du kein Pferd."),
                new Zeile(StallSatz.RUF_WARTEN, 1L,
                        Einsatz.von("sekunden", 90L),
                        "&#d9564dDein Pferd ist noch erschoepft - rufe es in 90 s wieder."),
                new Zeile(StallSatz.RUF_KEIN_PLATZ, 1L,
                        Einsatz.keine(),
                        "&#d9564dHier ist kein Platz fuer dein Pferd - geh ein paar Schritte ins Freie."),
                new Zeile(StallSatz.RUF_GESCHEITERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDein Pferd liess dich nicht aufsitzen - es ist zurueck im Stall, nichts gebucht."),
                // Der Tierarzt [C9].
                new Zeile(StallSatz.PFERD_ERKLAERUNG_VERLETZT, 1L,
                        Einsatz.von("fell", "black").mit("abzeichen", "none").mit("tempo", 2).mit("sprung", 0).mit("leben", 5),
                        "&#d9564dverletzt&#a5b4bf - Fell black, Abzeichen none - Tempo 2, Sprung 0, Leben 5"),
                new Zeile(StallSatz.TIERARZT_NAME, 1L,
                        Einsatz.von("preis", sprache.betrag(2_200L)),
                        "&#73bf96Tierarzt (2.200 Mark)"),
                new Zeile(StallSatz.TIERARZT_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDein Pferd ist verletzt - nach der Behandlung kannst du es wieder rufen."),
                new Zeile(StallSatz.GEHEILT, 1L,
                        Einsatz.von("preis", sprache.betrag(2_200L)),
                        "&#73bf96Dein Pferd ist wieder gesund - bezahlt 2.200 Mark."),
                new Zeile(StallSatz.GEHEILT_FREI, 1L,
                        Einsatz.keine(),
                        "&#73bf96Dein Pferd ist wieder gesund."),
                new Zeile(StallSatz.VERLETZT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDein Pferd ist verletzt in den Stall zurueckgekehrt.&#a5b4bf Bring es zum Tierarzt im Gestuet."),
                new Zeile(StallSatz.NICHT_VERLETZT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDein Pferd ist gesund - der Tierarzt hat nichts zu tun."),
                new Zeile(StallSatz.TIERARZT_UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dOb die Behandlung ankam, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Sieh mit /mark verlauf nach, bevor du es wiederholst."),
                new Zeile(StallSatz.RUF_VERLETZT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDein Pferd ist verletzt.&#a5b4bf Bring es zum Tierarzt im Gestuet."),
                new Zeile(KosmetikSatz.DECKE_RUHT, 1L,
                        Einsatz.keine(),
                        "&#e3c57eDie Decke ruht, bis dein Pferd Lederruestung traegt."),
                new Zeile(StallSatz.RUF_KAMPF, 1L,
                        Einsatz.von("sekunden", 12L),
                        "&#d9564dDu bist im Kampf - warte noch 12 s, dann kommt dein Pferd."),
                // Die Fertigkeiten [11.12.2026, C39].
                new Zeile(BerufSatz.FERTIGKEIT_AUFSTIEG, 1L, Einsatz.von("name", "Holzfaeller")
                        .mit("stufe", 3), "&#73bf96Fertigkeit gestiegen: Holzfaeller ist jetzt Stufe 3."),
                new Zeile(BerufSatz.FERTIGKEIT_FREI, 1L, Einsatz.von("name", "Holzfaeller")
                        .mit("faehigkeit", "Doppelter Ertrag"), "&#e3c57eNeu als Holzfaeller: Doppelter Ertrag."),
                new Zeile(BerufSatz.FERTIGKEIT_KOPF, 1L, Einsatz.keine(), "&#c6a15bDeine Fertigkeiten"),
                new Zeile(BerufSatz.FERTIGKEIT_KEINER, 1L, Einsatz.keine(), "&#a5b4bfDu haeltst keinen Beruf - Fertigkeiten wachsen in deinem Beruf."),
                new Zeile(BerufSatz.FERTIGKEIT_AUS, 1L, Einsatz.keine(), "&#a5b4bfFertigkeiten ruhen gerade."),
                new Zeile(BerufSatz.FERTIGKEIT_UNBEKANNT, 1L, Einsatz.keine(), "&#d9564dDein Fertigkeitsstand ist gerade nicht lesbar. Versuch es gleich noch einmal."),
                new Zeile(BerufSatz.FERTIGKEIT_ZEILE, 1L, Einsatz.von("name", "Bergmann")
                        .mit("stufe", 4).mit("erfahrung", 1200).mit("bis", 1250), "&#a5b4bf  &#edf1f3Bergmann&#a5b4bf: Stufe 4 - 1.200 von 1.250 Erfahrung zur naechsten"),
                new Zeile(BerufSatz.FERTIGKEIT_ZEILE_HOECHSTE, 1L, Einsatz.von("name", "Bauer")
                        .mit("stufe", 100).mit("erfahrung", 257500), "&#a5b4bf  &#edf1f3Bauer&#a5b4bf: Stufe 100 - hoechste Stufe (257.500 Erfahrung)"),
                new Zeile(BerufSatz.FERTIGKEIT_FAEHIGKEIT, 1L, Einsatz.von("faehigkeit",
                        "Doppelter Ertrag").mit("chance", "2,5"), "&#a5b4bf    Doppelter Ertrag: 2,5 %"),
                new Zeile(BerufSatz.FERTIGKEIT_NAECHSTE, 1L, Einsatz.von("faehigkeit",
                        "Doppelter Ertrag").mit("stufe", 5), "&#a5b4bf    Naechste: Doppelter Ertrag ab Stufe 5"),
                new Zeile(MenueSatz.MB_FERTIG_NAME, 1L, Einsatz.von("stufe", 4),
                        "&#c6a15bFertigkeit: Stufe 4"),
                new Zeile(MenueSatz.MB_FERTIG_ERKLAERUNG, 1L, Einsatz.von("erfahrung", 1200)
                        .mit("bis", 1250).mit("faehigkeiten", "Doppelter Ertrag 2,5 %"),
                        "&#a5b4bf1.200 von 1.250 Erfahrung zur naechsten - Doppelter Ertrag 2,5 %"),
                new Zeile(MenueSatz.MB_FERTIG_HOECHSTE, 1L, Einsatz.von("erfahrung", 257500)
                        .mit("faehigkeiten", "noch keine Faehigkeit"),
                        "&#a5b4bfHoechste Stufe (257.500 Erfahrung) - noch keine Faehigkeit"),
                // [41c] Das Buendnis einer Stadt auf der Karte - Klartext, kein Farbtag.
                new Zeile(KosmetikSatz.KARTE_BUENDNIS, 1L, Einsatz.von("buendnis", "Hanse"),
                        "Buendnis Hanse"),
                // BAHN-C: neue Eintraege direkt UEBER dieser Zeile
                // BAHN-D: neue Eintraege direkt UEBER dieser Zeile
                // E12: das Stadtmenue (Seiten beim Ratsherrn und /freistadt ohne Argument).
                new Zeile(StadtmenueSatz.INFO_NAME, 1L,
                        Einsatz.von("stadt", "Burgdorf"),
                        "&#c6a15bBurgdorf"),
                new Zeile(StadtmenueSatz.INFO_ERKLAERUNG, 1L,
                        Einsatz.von("stufe", 3).mit("stand", "1.000 Mark").mit("besitzer", "Anna"),
                        "&#a5b4bfStufe 3, Kasse 1.000 Mark, Besitzer Anna"),
                new Zeile(StadtmenueSatz.NUR_BESITZER, 1L,
                        Einsatz.keine(),
                        "&#e3c57enur der Besitzer"),
                new Zeile(StadtmenueSatz.UMBENENNEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bUmbenennen"),
                new Zeile(StadtmenueSatz.UMBENENNEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfEinen neuen Namen geben - der Preis kommt vor dem Bestaetigen."),
                new Zeile(StadtmenueSatz.UMBENENNEN_TITEL, 1L,
                        Einsatz.keine(),
                        "&#c6a15bNeuer Stadtname"),
                new Zeile(StadtmenueSatz.UMBENENNEN_FELD, 1L,
                        Einsatz.von("stadt", "Burgdorf"),
                        "&#a5b4bfNeuer Name fuer Burgdorf"),
                new Zeile(StadtmenueSatz.AUSBAU_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bAusbau"),
                new Zeile(StadtmenueSatz.AUSBAU_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfStufe, naechste Stufe und Preis ansehen."),
                new Zeile(StadtmenueSatz.AUSBAU_JA_NAME, 1L,
                        Einsatz.von("stufe", 3),
                        "&#c6a15bJa, auf Stufe 3 ausbauen"),
                new Zeile(StadtmenueSatz.AUSBAU_JA_ERKLAERUNG, 1L,
                        Einsatz.von("stufe", 3).mit("preis", "1.000 Mark").mit("kante", 3).mit("stand", "1.000 Mark"),
                        "&#a5b4bfStufe 3 fuer 1.000 Mark aus der Stadtkasse (1.000 Mark), Kante 3."),
                new Zeile(StadtmenueSatz.AUSBAU_HOECHST_NAME, 1L,
                        Einsatz.von("stufe", 3),
                        "&#c6a15bHoechste Stufe 3"),
                new Zeile(StadtmenueSatz.AUSBAU_HOECHST_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfWeiter ausbauen geht nicht."),
                new Zeile(StadtmenueSatz.GEBUEHR_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bVerkaufsgebuehr"),
                new Zeile(StadtmenueSatz.GEBUEHR_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDen Satz fuer Grundstuecksverkaeufe waehlen."),
                new Zeile(StadtmenueSatz.GEBUEHR_KNOPF_NAME, 1L,
                        Einsatz.von("prozent", 3),
                        "&#c6a15b3 %"),
                new Zeile(StadtmenueSatz.GEBUEHR_KNOPF_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDiesen Satz setzen."),
                new Zeile(StadtmenueSatz.GEBUEHR_KNOPF_WIRKSAM, 1L,
                        Einsatz.keine(),
                        "&#e3c57egilt jetzt"),
                new Zeile(StadtmenueSatz.KASSE_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bStadtkasse"),
                new Zeile(StadtmenueSatz.KASSE_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfStand und Verlauf ansehen."),
                new Zeile(StadtmenueSatz.KASSENBUCH_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bKassenbuch"),
                new Zeile(StadtmenueSatz.KASSENBUCH_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDie letzten Buchungen im Chat."),
                new Zeile(StadtmenueSatz.ABHEBEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bAbheben"),
                new Zeile(StadtmenueSatz.ABHEBEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfEinen Betrag auf dein Konto nehmen."),
                new Zeile(StadtmenueSatz.ABHEBEN_TITEL, 1L,
                        Einsatz.keine(),
                        "&#c6a15bAbheben"),
                new Zeile(StadtmenueSatz.ABHEBEN_FELD, 1L,
                        Einsatz.von("stadt", "Burgdorf"),
                        "&#a5b4bfBetrag aus der Kasse von Burgdorf"),
                new Zeile(StadtmenueSatz.KEINE_STADT, 1L,
                        Einsatz.keine(),
                        "&#d9564dHier ist keine Freistadt."),
                new Zeile(StadtmenueSatz.KASSE_KEIN_RECHT, 1L,
                        Einsatz.keine(),
                        "&#d9564dAbheben darfst du nicht."),
                // E14: das Stadtwappen im Stadtmenue.
                new Zeile(StadtmenueSatz.WAPPEN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bStadtwappen"),
                new Zeile(StadtmenueSatz.WAPPEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDeinen Entwurf aus der Wappenrolle als Wappen der Stadt"
                                + " eintragen - in Goldmark."),
                new Zeile(StadtmenueSatz.WAPPEN_STUFE, 1L, Einsatz.keine(),
                        "&#e3c57eerst ab der Stufe fuer das Stadtbanner"),
                new Zeile(StadtmenueSatz.WAPPEN_KEIN_ENTWURF, 1L, Einsatz.keine(),
                        "&#e3c57ezuerst einen Entwurf an der Wappenrolle machen"),
                new Zeile(StadtmenueSatz.WAPPEN_JA_NAME, 1L, Einsatz.von("stadt", "Burgdorf"),
                        "&#c6a15bJa, als Wappen von Burgdorf eintragen"),
                new Zeile(StadtmenueSatz.WAPPEN_JA_ERKLAERUNG, 1L,
                        Einsatz.von("preis", sprache.goldmark(25L)),
                        "&#a5b4bfKostet 25 Goldmark von deinem Goldmark-Konto. Es endet mit"
                                + " der Stadt."),
                new Zeile(StadtmenueSatz.WAPPEN_EINGETRAGEN, 1L,
                        Einsatz.von("stadt", "Burgdorf").mit("preis", sprache.goldmark(25L)),
                        "&#73bf96Das Stadtwappen von Burgdorf steht in der Wappenrolle -"
                                + " bezahlt 25 Goldmark."),
                // E32: die Wartezeile beim Ratsherrn (nicht beim Wappenmeister).
                new Zeile(StadtmenueSatz.WAPPEN_WARTE, 1L, Einsatz.von("sekunden", 42L),
                        "&#d9564dDer Ratsherr prueft noch deine letzte Zahlung.&#6e7a82 Versuch"
                                + " es in 42 Sek. wieder - und sieh vorher mit /mark"
                                + " muenzhaus verlauf nach."),
                // E15: der Ratsherr je Stadt im Stadtmenue.
                new Zeile(StadtmenueSatz.RATSHERR_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bRatsherr"),
                new Zeile(StadtmenueSatz.RATSHERR_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDen Ratsherrn deiner Stadt versetzen oder"
                                + " abschalten."),
                new Zeile(StadtmenueSatz.RATSHERR_HIER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bRatsherr hierher"),
                new Zeile(StadtmenueSatz.RATSHERR_HIER_ERKLAERUNG, 1L, Stadtmenue.wo(-1234, 63, 5),
                        "&#a5b4bfDen Ratsherrn an deinen Standort -1234 63 5 stellen."),
                new Zeile(StadtmenueSatz.RATSHERR_AUS_NAME, 1L, Einsatz.keine(),
                        "&#d9564dRatsherr abschalten"),
                new Zeile(StadtmenueSatz.RATSHERR_AUS_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKein Ratsherr in deiner Stadt - das Stadtmenue"
                                + " oeffnet dann /freistadt."),
                new Zeile(StadtmenueSatz.RATSHERR_ZEIGEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Ratsherr zeigen"),
                new Zeile(StadtmenueSatz.RATSHERR_ZEIGEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDen Ratsherrn wieder aufstellen."),
                new Zeile(StadtmenueSatz.RATSHERR_FREMD, 1L, Einsatz.keine(),
                        "&#e3c57enur im eigenen Stadtfeld"),
                new Zeile(StadtmenueSatz.RATSHERR_LANDEPUNKT, 1L, Einsatz.keine(),
                        "&#e3c57enicht auf dem Landepunkt des Warps"),
                new Zeile(StadtmenueSatz.RATSHERR_BELEGT, 1L, Einsatz.keine(),
                        "&#e3c57eFuss- und Kopfblock muessen frei sein"),
                new Zeile(StadtmenueSatz.RATSHERR_ERST_ZEIGEN, 1L, Einsatz.keine(),
                        "&#e3c57eerst zeigen - der Ratsherr ist abgeschaltet"),
                new Zeile(StadtmenueSatz.RATSHERR_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas ging gerade nicht - bitte im Stadtmenue"
                                + " nachsehen und noch einmal versuchen."),
                new Zeile(StadtmenueSatz.RATSHERR_VERSETZT, 1L, Stadtmenue.wo(-1234, 63, 5),
                        "&#73bf96Der Ratsherr steht jetzt bei -1234 63 5."),
                new Zeile(StadtmenueSatz.RATSHERR_ABGESCHALTET, 1L, Einsatz.keine(),
                        "&#73bf96Der Ratsherr ist abgeschaltet - das Stadtmenue"
                                + " oeffnet /freistadt."),
                new Zeile(StadtmenueSatz.RATSHERR_GEZEIGT, 1L, Einsatz.keine(),
                        "&#73bf96Der Ratsherr steht wieder."),
                // BAHN-E: neue Eintraege direkt UEBER dieser Zeile
                new Zeile(KosmetikSatz.KARTE_DETAIL, 0L,
                        Einsatz.von("stadt", "carastadt").mit("anzahl", 0L),
                        "carastadt - 0 Stadtbuerger"));
    }

    /** Werbebremse und Zweitkonten [D40] - eigene Methode (tabelle() ist an der 64-KB-Grenze). */
    private static List<Zeile> tabelleSchutz() {
        return List.of(
                new Zeile(SchutzSatz.WERBUNG_ABGEWIESEN, 1L, Einsatz.von("adresse", "example.de"),
                        "&#d9564dNicht gesendet: example.de sieht aus wie eine Serveradresse, und Werbung fuer andere Server ist hier nicht erlaubt."),
                new Zeile(SchutzSatz.WERBUNG_HINWEIS, 1L, Einsatz.von("spieler", "Anna")
                        .mit("adresse", "example.de").mit("weg", "Schild"),
                        "&#d9564dWerbebremse:&#a5b4bf Anna schrieb example.de (Schild) - nicht gesendet."),
                new Zeile(SchutzSatz.WORT_ABGEWIESEN, 1L, Einsatz.von("wort", "arsch"),
                        "&#d9564dNicht gesendet: \"arsch\" geht hier nicht. Bitte sag es anders."),
                new Zeile(SchutzSatz.WORT_HINWEIS, 1L, Einsatz.von("spieler", "Anna")
                        .mit("wort", "arsch").mit("weg", "Chat"),
                        "&#d9564dWortfilter:&#a5b4bf Anna schrieb \"arsch\" (Chat) - nicht gesendet."),
                new Zeile(SchutzSatz.ZWEITKONTO_HINWEIS, 1L, Einsatz.von("spieler", "Bert")
                        .mit("andere", "Anna, Carl"),
                        "&#d9564dZweitkonto?&#a5b4bf Bert teilt sich eine Adresse mit: Anna, Carl. Mehr mit /zweitkonten Bert"),
                new Zeile(SchutzSatz.ZWEITKONTO_KOPF, 1L, Einsatz.von("spieler", "Bert"),
                        "&#edf1f3Konten mit derselben Adresse wie Bert:"),
                new Zeile(SchutzSatz.ZWEITKONTO_ZEILE, 1L, Einsatz.von("name", "Anna")
                        .mit("zuletzt", "11.12.2026 11:00"),
                        "&#a5b4bf- Anna, zuletzt 11.12.2026 11:00"),
                new Zeile(SchutzSatz.ZWEITKONTO_KEINE, 1L, Einsatz.von("spieler", "Bert"),
                        "&#a5b4bfBert teilt sich in der Aufbewahrungsfrist mit niemandem eine Adresse."),
                new Zeile(SchutzSatz.ZWEITKONTO_UNBEKANNT, 1L, Einsatz.von("spieler", "Xaver"),
                        "&#d9564dEinen Spieler Xaver kennt der Server nicht."),
                new Zeile(SchutzSatz.ZWEITKONTO_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Adressliste ist gerade nicht lesbar.&#a5b4bf Mehr im Server-Protokoll."),
                new Zeile(SchutzSatz.ZWEITKONTO_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Zweitkonten-Erkennung ist aus (moderation.zweitkonten.an)."));
    }

    /** Die Heirat [11.12.2026, B39] - eigene Methode (tabelle() ist an der 64-KB-Grenze). */
    private static List<Zeile> tabelleHeirat() {
        return List.of(
                new Zeile(HeiratSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#a5b4bf/heirat gehoert einem Spieler - die Konsole heiratet nicht."),
                new Zeile(HeiratSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Kirchenbuch ist gerade nicht erreichbar - nichts gebucht. Versuche es gleich noch einmal."),
                new Zeile(HeiratSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dDer Pfarrer traut gerade niemanden - bestehende Ehen bleiben."),
                new Zeile(HeiratSatz.STATUS_LEDIG, 1L, Einsatz.keine(),
                        "&#a5b4bfDu bist ledig. Einen Antrag machst du mit /heirat antrag und dem Namen - wer annimmt, laesst sich mit dir beim Pfarrer in der Stadtkirche oder mit /heirat trauung trauen."),
                new Zeile(HeiratSatz.STATUS_ANTRAG_AN, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfAnna hat um deine Hand angehalten: /heirat annehmen oder /heirat ablehnen"),
                new Zeile(HeiratSatz.STATUS_ANTRAG_VON, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfDein Antrag an Anna wartet auf Antwort."),
                new Zeile(HeiratSatz.STATUS_VERLOBT, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfDu bist mit Anna verlobt - lasst euch beim Pfarrer in der Stadtkirche oder mit /heirat trauung trauen."),
                new Zeile(HeiratSatz.STATUS_VERHEIRATET, 1L, Einsatz.von("name", "Anna").mit("seit", "11.12.2026 10:15"),
                        "&#73bf96Du bist mit Anna verheiratet&#a5b4bf - seit 11.12.2026 10:15. Gemeinsames Zuhause: /heirat zuhause"),
                new Zeile(HeiratSatz.STATUS_SCHEIDUNG, 1L, Einsatz.von("ab", "12.12.2026 10:15").mit("preis", "5.000 Mark"),
                        "&#d9564dDu hast die Scheidung eingereicht.&#a5b4bf Ab 12.12.2026 10:15 vollziehst du sie mit /heirat scheidung bestaetigen fuer 5.000 Mark - zuruecknehmen mit /heirat scheidung zuruecknehmen."),
                new Zeile(HeiratSatz.STATUS_SCHEIDUNG_PARTNER, 1L, Einsatz.von("name", "Anna").mit("ab", "12.12.2026 10:15"),
                        "&#d9564dAnna hat die Scheidung eingereicht&#a5b4bf - sie kann ab 12.12.2026 10:15 vollzogen werden."),
                // GEZAEHLT [B39-Behebung]: 1, 2 und 0 (die 0 erreicht das Spiel nicht -
                // antrag-minuten und verlobung-minuten beginnen bei 1).
                new Zeile(HeiratSatz.ANTRAG_GESTELLT, 1L, Einsatz.von("name", "Anna").mit("minuten", 1),
                        "&#73bf96Dein Antrag an Anna ist gestellt.&#a5b4bf Er gilt 1 Minute."),
                new Zeile(HeiratSatz.ANTRAG_GESTELLT, 2L, Einsatz.von("name", "Anna").mit("minuten", 5),
                        "&#73bf96Dein Antrag an Anna ist gestellt.&#a5b4bf Er gilt 5 Minuten."),
                new Zeile(HeiratSatz.ANTRAG_GESTELLT, 0L, Einsatz.von("name", "Anna").mit("minuten", 0),
                        "&#73bf96Dein Antrag an Anna ist gestellt.&#a5b4bf Er gilt 0 Minuten."),
                new Zeile(HeiratSatz.ANTRAG_ERHALTEN, 1L, Einsatz.von("name", "Anna").mit("minuten", 1).mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#edf1f3Anna haelt um deine Hand an!&#a5b4bf Antworte binnen 1 Minute mit /heirat annehmen oder /heirat ablehnen. Die Trauung kostet 5.000 Mark, dein Anteil 2.500 Mark."),
                new Zeile(HeiratSatz.ANTRAG_ERHALTEN, 2L, Einsatz.von("name", "Anna").mit("minuten", 5).mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#edf1f3Anna haelt um deine Hand an!&#a5b4bf Antworte binnen 5 Minuten mit /heirat annehmen oder /heirat ablehnen. Die Trauung kostet 5.000 Mark, dein Anteil 2.500 Mark."),
                new Zeile(HeiratSatz.ANTRAG_ERHALTEN, 0L, Einsatz.von("name", "Anna").mit("minuten", 0).mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#edf1f3Anna haelt um deine Hand an!&#a5b4bf Antworte binnen 0 Minuten mit /heirat annehmen oder /heirat ablehnen. Die Trauung kostet 5.000 Mark, dein Anteil 2.500 Mark."),
                new Zeile(HeiratSatz.ANTRAG_SELBST, 1L, Einsatz.keine(),
                        "&#d9564dUm die eigene Hand haelt niemand an."),
                new Zeile(HeiratSatz.ANTRAG_NICHT_DA, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna ist gerade nicht online - einen Antrag gibt es nur von Angesicht zu Angesicht."),
                new Zeile(HeiratSatz.ANTRAG_SCHON_VERHEIRATET, 1L, Einsatz.keine(),
                        "&#d9564dDu bist schon verheiratet."),
                new Zeile(HeiratSatz.ANTRAG_PARTNER_VERHEIRATET, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna ist schon verheiratet."),
                new Zeile(HeiratSatz.ANTRAG_SCHON_VERLOBT, 1L, Einsatz.keine(),
                        "&#d9564dDu bist schon verlobt - erst die Trauung, oder ihr lasst die Verlobung verfallen."),
                new Zeile(HeiratSatz.ANTRAG_PARTNER_VERLOBT, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna ist schon verlobt."),
                new Zeile(HeiratSatz.ANTRAG_BELEGT, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna hat schon einen offenen Antrag - versuche es spaeter."),
                new Zeile(HeiratSatz.ANTRAG_GEGEN, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfAnna hat schon um deine Hand angehalten - nimm einfach an: /heirat annehmen"),
                new Zeile(HeiratSatz.VERLOBT, 1L, Einsatz.von("name", "Anna").mit("minuten", 1).mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#73bf96Ihr seid verlobt: du und Anna!&#a5b4bf Geht binnen 1 Minute gemeinsam zum Pfarrer in der Stadtkirche oder traut euch mit /heirat trauung. Die Trauung kostet 5.000 Mark, dein Anteil 2.500 Mark - jeder bestaetigt seinen selbst."),
                new Zeile(HeiratSatz.VERLOBT, 2L, Einsatz.von("name", "Anna").mit("minuten", 60).mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#73bf96Ihr seid verlobt: du und Anna!&#a5b4bf Geht binnen 60 Minuten gemeinsam zum Pfarrer in der Stadtkirche oder traut euch mit /heirat trauung. Die Trauung kostet 5.000 Mark, dein Anteil 2.500 Mark - jeder bestaetigt seinen selbst."),
                new Zeile(HeiratSatz.VERLOBT, 0L, Einsatz.von("name", "Anna").mit("minuten", 0).mit("preis", "5.000 Mark").mit("anteil", "0 Mark"),
                        "&#73bf96Ihr seid verlobt: du und Anna!&#a5b4bf Geht binnen 0 Minuten gemeinsam zum Pfarrer in der Stadtkirche oder traut euch mit /heirat trauung. Die Trauung kostet 5.000 Mark, dein Anteil 0 Mark - jeder bestaetigt seinen selbst."),
                new Zeile(HeiratSatz.KEIN_ANTRAG, 1L, Einsatz.keine(),
                        "&#d9564dAn dich ist kein Antrag offen."),
                new Zeile(HeiratSatz.ABGELEHNT, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfDu hast den Antrag von Anna abgelehnt."),
                new Zeile(HeiratSatz.ABGELEHNT_PARTNER, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna hat deinen Antrag abgelehnt."),
                new Zeile(HeiratSatz.TRAUUNG_ANGEBOT, 1L, Einsatz.von("name", "Anna").mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#a5b4bfDie Trauung mit Anna kostet 5.000 Mark, dein Anteil 2.500 Mark. Bestaetige beim Pfarrer (dort auch mit /heirat trauung bestaetigen und deinem Anteil) - danach bestaetigt Anna den eigenen."),
                new Zeile(HeiratSatz.GETRAUT, 1L, Einsatz.von("name", "Anna"),
                        "&#edf1f3Ihr seid verheiratet: du und Anna!&#a5b4bf Euer gemeinsames Zuhause setzt ihr mit /heirat zuhause setzen."),
                new Zeile(HeiratSatz.NICHT_VERLOBT, 1L, Einsatz.keine(),
                        "&#d9564dOhne Verlobung keine Trauung - erst ein Antrag mit /heirat antrag und dem Namen."),
                // GEZAEHLT: 1, 2 und 0 - die 0 nimmt im Spiel den Satz partner-offline.
                new Zeile(HeiratSatz.PARTNER_FEHLT, 1L, Einsatz.von("name", "Anna").mit("bloecke", 1),
                        "&#d9564dAnna muss zur Trauung dabei sein - online und hoechstens 1 Block entfernt."),
                new Zeile(HeiratSatz.PARTNER_FEHLT, 2L, Einsatz.von("name", "Anna").mit("bloecke", 16),
                        "&#d9564dAnna muss zur Trauung dabei sein - online und hoechstens 16 Bloecke entfernt."),
                new Zeile(HeiratSatz.PARTNER_FEHLT, 0L, Einsatz.von("name", "Anna").mit("bloecke", 0),
                        "&#d9564dAnna muss zur Trauung dabei sein - online und hoechstens 0 Bloecke entfernt."),
                new Zeile(HeiratSatz.PARTNER_OFFLINE, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna muss zur Trauung online sein."),
                new Zeile(HeiratSatz.TRAUUNG_WARTET, 1L, Einsatz.von("name", "Anna").mit("anteil", "2.500 Mark"),
                        "&#73bf96Deine Zusage steht.&#a5b4bf Jetzt bestaetigt Anna den eigenen Anteil von 2.500 Mark - beim Pfarrer (dort auch mit /heirat trauung bestaetigen)."),
                new Zeile(HeiratSatz.TRAUUNG_ZUSAGE_PARTNER, 1L, Einsatz.von("name", "Anna").mit("preis", "5.000 Mark").mit("anteil", "2.500 Mark"),
                        "&#edf1f3Anna hat die Trauung bestaetigt!&#a5b4bf Sie kostet 5.000 Mark, dein Anteil 2.500 Mark. Bestaetige beim Pfarrer (dort auch mit /heirat trauung bestaetigen und deinem Anteil)."),
                new Zeile(HeiratSatz.STEUERSCHULD, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna hat Steuerschuld - erst begleichen, dann trauen. Nichts gebucht."),
                new Zeile(HeiratSatz.ZU_WENIG_GELD, 1L, Einsatz.von("name", "Anna").mit("betrag", "2.500 Mark"),
                        "&#d9564dAnna fehlt Geld fuer den Anteil von 2.500 Mark. Nichts gebucht."),
                new Zeile(HeiratSatz.PREIS_GEAENDERT, 1L, Einsatz.von("anteil", "2.500 Mark"),
                        "&#d9564dDein Anteil an der Trauung ist jetzt 2.500 Mark - nichts gebucht. Sieh noch einmal beim Pfarrer oder mit /heirat trauung nach."),
                new Zeile(HeiratSatz.SCHON_VERHEIRATET, 1L, Einsatz.keine(),
                        "&#d9564dEiner von euch ist inzwischen verheiratet - nichts gebucht."),
                new Zeile(HeiratSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb die Trauung ankam, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Schau mit /heirat nach, bevor du es wiederholst."),
                new Zeile(HeiratSatz.TRAUUNG_NUR_BEIM_PFARRER, 1L, Einsatz.keine(),
                        "&#d9564dDie Trauung bestaetigst du beim Pfarrer in der Stadtkirche - geh zu ihm, dort geht auch /heirat trauung bestaetigen. Nichts gebucht."),
                new Zeile(HeiratSatz.TRAUUNG_ANSAGE, 1L, Einsatz.von("name", "Anna").mit("partner", "Bert"),
                        "&#edf1f3Anna und Bert haben sich in der Stadtkirche trauen lassen&#a5b4bf - herzlichen Glueckwunsch!"),
                new Zeile(HeiratSatz.SCHEIDUNG_EINGEREICHT, 1L, Einsatz.von("ab", "12.12.2026 10:15").mit("preis", "5.000 Mark"),
                        "&#d9564dDie Scheidung ist eingereicht.&#a5b4bf Ab 12.12.2026 10:15 vollziehst du sie mit /heirat scheidung bestaetigen fuer 5.000 Mark. Bis dahin: /heirat scheidung zuruecknehmen"),
                new Zeile(HeiratSatz.SCHEIDUNG_EINGEREICHT_PARTNER, 1L, Einsatz.von("name", "Anna").mit("ab", "12.12.2026 10:15"),
                        "&#d9564dAnna hat die Scheidung eingereicht&#a5b4bf - sie kann ab 12.12.2026 10:15 vollzogen werden."),
                new Zeile(HeiratSatz.NICHT_VERHEIRATET, 1L, Einsatz.keine(),
                        "&#d9564dDu bist nicht verheiratet."),
                new Zeile(HeiratSatz.SCHEIDUNG_KEIN_ANTRAG, 1L, Einsatz.keine(),
                        "&#d9564dEs ist keine Scheidung eingereicht - einreichen mit /heirat scheidung"),
                new Zeile(HeiratSatz.SCHEIDUNG_NICHT_DEIN, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dDie Scheidung hat Anna eingereicht - nur Anna kann sie zuruecknehmen."),
                new Zeile(HeiratSatz.SCHEIDUNG_ZURUECK, 1L, Einsatz.keine(),
                        "&#73bf96Du hast die Scheidung zurueckgenommen."),
                new Zeile(HeiratSatz.SCHEIDUNG_ZURUECK_PARTNER, 1L, Einsatz.von("name", "Anna"),
                        "&#73bf96Anna hat die Scheidung zurueckgenommen."),
                new Zeile(HeiratSatz.SCHEIDUNG_ZU_FRUEH, 1L, Einsatz.von("ab", "12.12.2026 10:15"),
                        "&#d9564dDie Bedenkzeit laeuft noch - vollziehen erst ab 12.12.2026 10:15."),
                new Zeile(HeiratSatz.SCHEIDUNG_ZU_WENIG, 1L, Einsatz.von("preis", "5.000 Mark"),
                        "&#d9564dDie Scheidung kostet 5.000 Mark - so viel hast du nicht. Nichts gebucht.&#a5b4bf Der Antrag bleibt stehen."),
                new Zeile(HeiratSatz.SCHEIDUNG_STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Steuerschuld - erst begleichen, dann die Scheidung vollziehen. Nichts gebucht, der Antrag bleibt stehen."),
                new Zeile(HeiratSatz.SCHEIDUNG_PREIS, 1L, Einsatz.von("preis", "5.000 Mark"),
                        "&#d9564dDie Gebuehr ist jetzt 5.000 Mark - nichts gebucht. Bestaetige mit dem neuen Betrag."),
                new Zeile(HeiratSatz.GESCHIEDEN, 1L, Einsatz.von("name", "Anna").mit("preis", "5.000 Mark"),
                        "&#73bf96Du bist von Anna geschieden&#a5b4bf - die Gebuehr von 5.000 Mark ist gebucht, das gemeinsame Zuhause ist weg."),
                new Zeile(HeiratSatz.GESCHIEDEN_PARTNER, 1L, Einsatz.von("name", "Anna"),
                        "&#d9564dAnna hat die Scheidung vollzogen - ihr seid nicht mehr verheiratet, euer gemeinsames Zuhause ist weg."),
                new Zeile(HeiratSatz.SCHEIDUNG_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb die Scheidung ankam, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Schau mit /heirat nach, bevor du es wiederholst."),
                new Zeile(HeiratSatz.HEIM_GESETZT, 1L, Einsatz.von("name", "Anna"),
                        "&#73bf96Anna hat euer gemeinsames Zuhause gesetzt.&#a5b4bf Hin mit /heirat zuhause"),
                new Zeile(HeiratSatz.HEIM_ERSETZT, 1L, Einsatz.von("name", "Anna"),
                        "&#73bf96Anna hat euer gemeinsames Zuhause versetzt."),
                new Zeile(HeiratSatz.HEIM_KEINS, 1L, Einsatz.keine(),
                        "&#d9564dIhr habt noch kein gemeinsames Zuhause - setzen mit /heirat zuhause setzen"),
                new Zeile(HeiratSatz.PARTNER_DA, 1L, Einsatz.von("name", "Anna"),
                        "&#a5b4bfAnna ist eben angekommen."),
                new Zeile(HeiratSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Pfarrer in der Stadtkirche"),
                new Zeile(HeiratSatz.MENUE_LEDIG_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bTrauung"),
                new Zeile(HeiratSatz.MENUE_LEDIG_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfErst ein Antrag mit /heirat antrag und dem Namen - wer annimmt, kommt mit dir hierher."),
                new Zeile(HeiratSatz.MENUE_TRAUUNG_NAME, 1L, Einsatz.von("name", "Anna").mit("preis", "5.000 Mark"),
                        "&#73bf96Trauung mit Anna fuer 5.000 Mark"),
                new Zeile(HeiratSatz.MENUE_TRAUUNG_ERKLAERUNG, 1L, Einsatz.von("anteil", "2.500 Mark"),
                        "&#a5b4bfDein Anteil: 2.500 Mark. Klick: trauen"),
                new Zeile(HeiratSatz.MENUE_VERHEIRATET_NAME, 1L, Einsatz.von("name", "Anna"),
                        "&#c6a15bVerheiratet mit Anna"),
                new Zeile(HeiratSatz.MENUE_VERHEIRATET_ERKLAERUNG, 1L, Einsatz.von("seit", "11.12.2026 10:15"),
                        "&#a5b4bfSeit 11.12.2026 10:15. Gemeinsames Zuhause: /heirat zuhause"));
    }

    /** [C40] Buendnis Teil 2 - Kasse, Teleporter, Beitritt, Seite beim Ratsherrn (64 KB). */
    private static List<Zeile> tabelleBuendnisKasse() {
        return List.of(
                new Zeile(BuendnisSatz.KASSE_STAND, 1L, Einsatz.von("stand", "800 Mark"),
                        "&#a5b4bfBuendniskasse: &#c6a15b800 Mark&#a5b4bf &#6e7a82- einzahlen: /buendnis einzahlen BETRAG (aus der Stadtkasse) oder /buendnis spenden BETRAG"),
                new Zeile(BuendnisSatz.EINGEZAHLT, 1L, Einsatz.von("buendnis", "Hanse")
                        .mit("betrag", "500 Mark"), "&#73bf96500 Mark liegen jetzt zusaetzlich in der Kasse des Buendnisses Hanse."),
                new Zeile(BuendnisSatz.AUSGEZAHLT, 1L, Einsatz.von("buendnis", "Hanse")
                        .mit("betrag", "200 Mark").mit("stadt", "Nordheim"), "&#73bf96200 Mark aus der Kasse des Buendnisses Hanse sind in der Stadtkasse Nordheim."),
                new Zeile(BuendnisSatz.KASSE_REICHT_NICHT, 1L, Einsatz.von("betrag", "1.000 Mark"),
                        "&#d9564dDafuer reicht die Kasse nicht - gebraucht werden 1.000 Mark."),
                new Zeile(BuendnisSatz.BETRAG_UNGUELTIG, 1L, Einsatz.keine(), "&#d9564dDer Betrag muss eine ganze Zahl ueber 0 sein."),
                new Zeile(BuendnisSatz.REISE_FREMD, 1L, Einsatz.von("stadt", "Nordheim")
                        .mit("buendnis", "Hanse"), "&#d9564dNordheim gehoert nicht zum Buendnis Hanse."),
                new Zeile(ReiseSatz.WARP_STADT_KEIN_RECHT, 1L, Einsatz.keine(),
                        "&#d9564dReisen ist dir gerade nicht erlaubt."),
                new Zeile(BuendnisSatz.EINLADUNG_WARTET, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#e3c57eEine Stadt von dir ist in das Buendnis Hanse eingeladen. In der Stadt annehmen: /buendnis annehmen Hanse"),
                new Zeile(BuendnisSatz.SEITE_AUSKUNFT_NAME, 1L, Einsatz.keine(), "&#c6a15bAuskunft"),
                new Zeile(BuendnisSatz.SEITE_AUSKUNFT_ERKLAERUNG, 1L, Einsatz.keine(), "&#a5b4bfDas Buendnis dieser Stadt, seine Kasse und offene Einladungen - im Chat."),
                new Zeile(BuendnisSatz.SEITE_GRUENDEN_NAME, 1L, Einsatz.keine(), "&#c6a15bBuendnis gruenden"),
                new Zeile(BuendnisSatz.SEITE_GRUENDEN_ERKLAERUNG, 1L,
                        Einsatz.von("kosten", "50.000 Mark"), "&#a5b4bfNamen eingeben - danach nennt der Chat die Gebuehr (50.000 Mark) und fragt nach."),
                new Zeile(BuendnisSatz.SEITE_UMBENENNEN_NAME, 1L, Einsatz.keine(), "&#c6a15bBuendnis umbenennen"),
                new Zeile(BuendnisSatz.SEITE_UMBENENNEN_ERKLAERUNG, 1L,
                        Einsatz.von("kosten", "10.000 Mark"), "&#a5b4bfNeuen Namen eingeben - danach nennt der Chat die Gebuehr (10.000 Mark) und fragt nach."),
                new Zeile(BuendnisSatz.EINGABE_TITEL, 1L, Einsatz.keine(), "&#c6a15bName des Buendnisses"),
                new Zeile(BuendnisSatz.EINGABE_FELD, 1L, Einsatz.von("min", "3").mit("max", "24"),
                        "&#a5b4bf3 bis 24 Zeichen, ein Wort (Buchstaben, Ziffern, - und _)"));
    }

    /** Bahn B ab Runde 19 [B19, Gast-Fenster] - aus {@link #tabelle()} ausgelagert (64 KB). */
    private static List<Zeile> tabelleBahnB() {
        return List.of(
                new Zeile(HausSatz.MENUE_EINLADEN_FENSTER, 1L, Einsatz.keine(),
                        "&#6e7a82Klick: Namen eingeben"),
                new Zeile(HausSatz.GAST_EINGABE_TITEL, 1L, Einsatz.von("haus", "Zum Anker"),
                        "&#c6a15bGast einladen - Zum Anker"),
                new Zeile(HausSatz.GAST_EINGABE_FELD, 1L, Einsatz.von("laenge", 16),
                        "&#a5b4bfName des Spielers (bis 16 Zeichen: Buchstaben, Ziffern, _)"),
                new Zeile(HausSatz.GAST_VERALTET, 1L, Einsatz.von("haus", "Zum Anker"),
                        "&#d9564dNicht eingetragen: dein Mietvertrag fuer Zum Anker hat sich geaendert, seit du das Fenster geoeffnet hast."),
                new Zeile(HausSatz.SCHILD_VERALTET, 1L, Einsatz.von("haus", "Zum Anker"),
                        "&#d9564dNichts gespeichert: dein Mietvertrag fuer Zum Anker hat sich geaendert, seit du das Fenster geoeffnet hast."),
                new Zeile(HausSatz.GAST_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dOb das angekommen ist, liess sich nicht feststellen - vielleicht ist der Gast eingetragen. Sieh am Tuerschild nach, bevor du es wiederholst."),
                new Zeile(HausSatz.HAUS_WEG, 1L, Einsatz.von("haus", "anker"),
                        "&#d9564dDas Haus anker gibt es nicht mehr - nichts geaendert."));
    }

    /** Bahn A ab Runde 18 [A18, Schildwappen] - aus {@link #tabelle()} ausgelagert (64 KB). */
    private static List<Zeile> tabelleBahnA() {
        return List.of(
                new Zeile(BuendnisSatz.GEGRUENDET, 1L, Einsatz.von("buendnis", "Hanse").mit("kosten", "50.000 Mark"),
                        "&#73bf96Das Buendnis &#edf1f3Hanse&#73bf96 ist gegruendet - Gebuehr 50.000 Mark. Deine Stadt fuehrt es."),
                new Zeile(BuendnisSatz.UMBENANNT, 1L, Einsatz.von("buendnis", "Hanse").mit("kosten", "50.000 Mark"),
                        "&#73bf96Das Buendnis heisst jetzt &#edf1f3Hanse&#73bf96 - Gebuehr 50.000 Mark."),
                new Zeile(BuendnisSatz.EINGELADEN, 1L, Einsatz.von("stadt", "Nordheim").mit("buendnis", "Hanse").mit("tage", "7"),
                        "&#73bf96Nordheim ist in das Buendnis Hanse eingeladen - Annahmefrist in Tagen: 7."),
                new Zeile(BuendnisSatz.EINLADUNG, 1L, Einsatz.von("stadt", "Nordheim").mit("buendnis", "Hanse"),
                        "&#edf1f3Nordheim &#a5b4bfist in das Buendnis&#edf1f3 Hanse &#a5b4bfeingeladen. In der Stadt annehmen: /buendnis annehmen Hanse"),
                new Zeile(BuendnisSatz.BEIGETRETEN, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#73bf96Deine Stadt ist dem Buendnis Hanse beigetreten."),
                new Zeile(BuendnisSatz.ABGELEHNT, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#a5b4bfDie Einladung von Hanse ist abgelehnt."),
                new Zeile(BuendnisSatz.AUSGETRETEN, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#a5b4bfDeine Stadt hat das Buendnis Hanse verlassen."),
                new Zeile(BuendnisSatz.AUFGELOEST, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#a5b4bfDas Buendnis Hanse ist aufgeloest."),
                new Zeile(BuendnisSatz.FUEHRUNG, 1L, Einsatz.von("stadt", "Nordheim").mit("buendnis", "Hanse"),
                        "&#73bf96Nordheim fuehrt jetzt das Buendnis Hanse."),
                new Zeile(BuendnisSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dBuendnisse sind auf diesem Server abgeschaltet."),
                new Zeile(BuendnisSatz.KEINE_STADT, 1L, Einsatz.keine(),
                        "&#d9564dStell dich in deine Freistadt - Buendnisse schliesst eine Stadt."),
                new Zeile(BuendnisSatz.NICHT_BESITZER, 1L, Einsatz.keine(),
                        "&#d9564dDas darf nur der Besitzer dieser Stadt."),
                new Zeile(BuendnisSatz.SCHON_IM_BUENDNIS, 1L, Einsatz.keine(),
                        "&#d9564dDiese Stadt ist schon in einem Buendnis."),
                new Zeile(BuendnisSatz.KEIN_BUENDNIS, 1L, Einsatz.keine(),
                        "&#d9564dDiese Stadt ist in keinem Buendnis."),
                new Zeile(BuendnisSatz.NICHT_FUEHRUNG, 1L, Einsatz.keine(),
                        "&#d9564dDas darf nur die Stadt, die das Buendnis fuehrt."),
                new Zeile(BuendnisSatz.NAME_UNGUELTIG, 1L, Einsatz.von("min", "3").mit("max", "24"),
                        "&#d9564dEin Buendnisname hat 3 bis 24 sichtbare Zeichen."),
                new Zeile(BuendnisSatz.NAME_VERGEBEN, 1L, Einsatz.keine(),
                        "&#d9564dDiesen Namen traegt schon ein Buendnis."),
                new Zeile(BuendnisSatz.ZU_WENIG_GELD, 1L, Einsatz.von("kosten", "50.000 Mark"),
                        "&#d9564dDafuer reicht dein Guthaben nicht - es kostet 50.000 Mark."),
                new Zeile(BuendnisSatz.STEUERSPERRE, 1L, Einsatz.keine(),
                        "&#d9564dMit offener Grundsteuer geht das nicht - erst /steuer zahlen."),
                new Zeile(BuendnisSatz.VOLL, 1L, Einsatz.von("hoechstens", "5"),
                        "&#d9564dEin Buendnis hat hoechstens 5 Staedte."),
                new Zeile(BuendnisSatz.KEINE_EINLADUNG, 1L, Einsatz.keine(),
                        "&#d9564dFuer diese Stadt liegt keine passende Einladung vor."),
                new Zeile(BuendnisSatz.NICHT_MITGLIED, 1L, Einsatz.keine(),
                        "&#d9564dDiese Stadt ist nicht in deinem Buendnis."),
                new Zeile(BuendnisSatz.SELBST, 1L, Einsatz.keine(),
                        "&#d9564dDas ist schon so."),
                new Zeile(BuendnisSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Buendnisse sind gerade nicht lesbar - versuch es gleich noch einmal."),
                new Zeile(BuendnisSatz.UNGEWISS, 1L, Einsatz.keine(),
                        "&#e3c57eOb das angekommen ist, ist ungewiss - sieh mit /buendnis nach, bevor du es noch einmal versuchst."),
                new Zeile(BuendnisSatz.INFO_KOPF, 1L, Einsatz.von("buendnis", "Hanse").mit("anzahl", "2").mit("hoechstens", "5"),
                        "&#c6a15bBuendnis Hanse &#6e7a82- 2 von hoechstens 5 Staedten:"),
                new Zeile(BuendnisSatz.INFO_STADT, 1L, Einsatz.von("stadt", "Nordheim"),
                        "&#a5b4bf - Nordheim"),
                new Zeile(BuendnisSatz.INFO_FUEHRT, 1L, Einsatz.von("stadt", "Nordheim"),
                        "&#a5b4bf - &#edf1f3Nordheim&#a5b4bf &#6e7a82(fuehrt)"),
                new Zeile(BuendnisSatz.INFO_KEINS, 1L, Einsatz.von("kosten", "50.000 Mark"),
                        "&#a5b4bfDiese Stadt ist in keinem Buendnis. Gruenden: /buendnis gruenden NAME, Gebuehr 50.000 Mark."),
                new Zeile(BuendnisSatz.INFO_OFFEN, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#a5b4bfEinladung von &#edf1f3Hanse&#a5b4bf - /buendnis annehmen Hanse"),
                new Zeile(BuendnisSatz.LISTE_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfEs gibt noch kein Buendnis."),
                new Zeile(BuendnisSatz.LISTE_ZEILE, 1L, Einsatz.von("buendnis", "Hanse").mit("anzahl", "2"),
                        "&#a5b4bf - &#edf1f3Hanse&#a5b4bf: 2 Staedte"),
                new Zeile(BuendnisSatz.CHAT_ZEILE, 1L, Einsatz.von("buendnis", "Hanse").mit("name", "Anna").mit("nachricht", "Hallo"),
                        "&#c6a15b[Hanse] &#6e7a82Anna:&#c6a15b &#a5b4bfHallo"),
                new Zeile(BuendnisSatz.CHAT_AN, 1L, Einsatz.von("buendnis", "Hanse"),
                        "&#e3c57eDeine Chatzeilen gehen jetzt in das Buendnis Hanse. Zurueck: /buendnis chat"),
                new Zeile(BuendnisSatz.CHAT_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfDeine Chatzeilen gehen wieder an alle."),
                new Zeile(BuendnisSatz.CHAT_KEIN_BUENDNIS, 1L, Einsatz.keine(),
                        "&#d9564dDu bist Buerger keiner Stadt in einem Buendnis."),
                // [A39, Pruefer] Rueckfragen vor dem bestaetigen und der Knopf beim Ratsherrn.
                new Zeile(BuendnisSatz.FRAGE_GRUENDEN, 1L, Einsatz.von("buendnis", "Hanse").mit("kosten", "50.000 Mark"),
                        "&#e3c57eDas Buendnis Hanse zu gruenden kostet 50.000 Mark von deinem Konto - die Gebuehr gibt es nicht zurueck. Wirklich: /buendnis gruenden Hanse bestaetigen"),
                new Zeile(BuendnisSatz.FRAGE_UMBENENNEN, 1L, Einsatz.von("buendnis", "Bund").mit("kosten", "10.000 Mark"),
                        "&#e3c57eDas Buendnis in Bund umzubenennen kostet 10.000 Mark von deinem Konto. Wirklich: /buendnis umbenennen Bund bestaetigen"),
                new Zeile(BuendnisSatz.FRAGE_AUFLOESEN, 1L, Einsatz.keine(),
                        "&#e3c57eDas Buendnis endet fuer alle Staedte, und das laesst sich nicht zuruecknehmen. Wirklich: /buendnis aufloesen bestaetigen"),
                new Zeile(BuendnisSatz.FRAGE_AUSTRETEN, 1L, Einsatz.keine(),
                        "&#e3c57eDeine Stadt verlaesst das Buendnis. Fuehrt sie es, fuehrt danach die naechstaelteste Stadt; ist sie die letzte, ist das Buendnis aufgeloest. Wirklich: /buendnis austreten bestaetigen"),
                new Zeile(BuendnisSatz.KNOPF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bBuendnis"),
                new Zeile(BuendnisSatz.KNOPF_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDas Buendnis dieser Stadt: Auskunft, Kasse, gruenden oder umbenennen."),
                new Zeile(WappenSatz.SCHILD_NAME, 1L, Einsatz.von("preis", "1 Goldmark"),
                        "&#73bf96Wappen auftragen (1 Goldmark)"),
                new Zeile(WappenSatz.SCHILD_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Ruestungsschmied legt dein eingetragenes Wappen auf den Schild in deiner Haupthand."),
                new Zeile(WappenSatz.SCHILD_NICHT_NAME, 1L, Einsatz.keine(),
                        "&#6e7a82Wappen auftragen geht nicht"),
                new Zeile(WappenSatz.SCHILD_AUS, 1L, Einsatz.keine(),
                        "&#6e7a82Die Wappenrolle nimmt gerade nichts an."),
                new Zeile(WappenSatz.SCHILD_OHNE_SCHILD, 1L, Einsatz.keine(),
                        "&#6e7a82Nimm einen schlichten Schild in die Haupthand."),
                new Zeile(WappenSatz.SCHILD_LEIHGABE, 1L, Einsatz.keine(),
                        "&#6e7a82Eine Leihgabe bekommt kein Wappen."),
                new Zeile(WappenSatz.SCHILD_VERZIERT, 1L, Einsatz.keine(),
                        "&#6e7a82Dieser Schild traegt schon ein Bild oder eine Gravur."),
                new Zeile(WappenSatz.SCHILD_OHNE_WAPPEN, 1L, Einsatz.keine(),
                        "&#6e7a82Trag zuerst ein Wappen beim Wappenmeister ein."),
                new Zeile(WappenSatz.SCHILD_VORSCHAU_NAME, 1L, Einsatz.von("grund", "Rot"),
                        "&#c6a15bSchild mit deinem Wappen, Grund Rot"),
                new Zeile(WappenSatz.SCHILD_BEZAHLT, 1L, Einsatz.von("preis", "1 Goldmark"),
                        "&#73bf96Der Ruestungsschmied hat dein Wappen auf den Schild gelegt - bezahlt 1 Goldmark."),
                new Zeile(WappenSatz.SCHILD_GETAUSCHT, 1L, Einsatz.keine(),
                        "&#d9564dDas ist nicht mehr der Schild von eben - nichts gebucht. Frag noch einmal an."),
                new Zeile(WappenSatz.WARTE, 1L, Einsatz.von("sekunden", 42L),
                        "&#d9564dDer Wappenmeister prueft noch deine letzte Zahlung.&#6e7a82 Versuch es in 42 Sek. wieder - und sieh vorher mit /mark muenzhaus verlauf nach."),
                // /auftrag entfernen [A21].
                new Zeile(AuftragSatz.BEITRITT_ENTFERNT, 1L,
                        Einsatz.von("nr", 7L).mit("grund", "Werbung"),
                        "&#d9564dWaehrend du weg warst, hat das Team deinen Auftrag 7 vom Brett genommen: Werbung&#a5b4bf - der offene Rest der Belohnung ist zurueck auf deinem Konto, die Gebuehr nicht."),
                new Zeile(AuftragSatz.ENTFERNT, 1L,
                        Einsatz.von("nr", 7L).mit("grund", "Werbung").mit("betrag", "600 Mark"),
                        "&#d9564dDas Team hat deinen Auftrag 7 vom Brett genommen: Werbung&#a5b4bf - 600 Mark sind zurueck auf deinem Konto, die Gebuehr nicht."),
                new Zeile(AuftragSatz.SCHLICHTEN_NUTZUNG_ENTFERNEN, 1L, Einsatz.keine(),
                        "&#a5b4bf/auftrag entfernen Nummer Grund - nimmt einen offenen Auftrag oder angenommenen Dienst vom Brett; der Geber bekommt den offenen Rest zurueck."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNT, 1L,
                        Einsatz.von("nr", 7L).mit("betrag", "600 Mark"),
                        "&#73bf96Auftrag 7 ist vom Brett - 600 Mark gingen an den Geber zurueck."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_STREIT, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dAuftrag 7 steht im Streit - entscheide ihn mit /auftrag entscheiden. Nichts gebucht."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_ARBEITET, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dAuftrag 7 ist fertig gemeldet - jetzt nimmt der Geber ab oder lehnt ab; das Team greift erst im Streit ein. Nichts gebucht."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_ZU, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dAuftrag 7 haengt nicht mehr am Brett - nichts gebucht."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_VERALTET, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dAuftrag 7 hat sich gerade geaendert - sieh nach und versuche es noch einmal. Nichts gebucht."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_UNGUELTIG, 1L, Einsatz.keine(),
                        "&#d9564dDer Grund fehlt oder passt nicht - hoechstens 200 sichtbare Zeichen. Nichts gebucht."),
                // Der Nehmer eines entfernten angenommenen Dienstes [A22].
                new Zeile(AuftragSatz.NEHMER_ENTFERNT, 1L,
                        Einsatz.von("nr", 7L).mit("grund", "Werbung"),
                        "&#d9564dDas Team hat deinen angenommenen Dienst 7 vom Brett genommen: Werbung&#a5b4bf - die Belohnung ging an den Geber zurueck."),
                new Zeile(AuftragSatz.NEHMER_BEITRITT_ENTFERNT, 1L,
                        Einsatz.von("nr", 7L).mit("grund", "Werbung"),
                        "&#d9564dWaehrend du weg warst, hat das Team deinen angenommenen Dienst 7 vom Brett genommen: Werbung&#a5b4bf - die Belohnung ging an den Geber zurueck."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_SELBST, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dAuftrag 7 betrifft dich selbst - ihn entfernt ein anderes Teammitglied. Nichts gebucht."),
                // Texte nach dem Entfernen [A23]: Ware schon geliefert; Zug ungewiss beim Team.
                new Zeile(AuftragSatz.ENTFERNT_WARE, 1L,
                        Einsatz.von("nr", 7L).mit("grund", "Werbung").mit("betrag", "400 Mark")
                                .mit("stueck", 3L),
                        "&#d9564dDas Team hat deinen Auftrag 7 vom Brett genommen: Werbung&#a5b4bf - 400 Mark sind zurueck auf deinem Konto, die Gebuehr nicht. Schon geliefert: 3 Stueck - die Ware ging in dein Abholfach."),
                new Zeile(AuftragSatz.BEITRITT_ENTFERNT_WARE, 1L,
                        Einsatz.von("nr", 7L).mit("grund", "Werbung").mit("stueck", 3L),
                        "&#d9564dWaehrend du weg warst, hat das Team deinen Auftrag 7 vom Brett genommen: Werbung&#a5b4bf - der offene Rest der Belohnung ist zurueck auf deinem Konto, die Gebuehr nicht. Schon geliefert: 3 Stueck - die Ware ging in dein Abholfach."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTFERNEN_UNGEWISS, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dOb Auftrag 7 vom Brett ist, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Sieh im Protokoll nach, bevor du es wiederholst; doppelt bucht ein zweiter Versuch nicht."),
                // Die Stiftertafel [A23, A8].
                new Zeile(StiftertafelSatz.KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDie Stifter von Altfurt"),
                new Zeile(StiftertafelSatz.LEER, 1L, Einsatz.keine(),
                        "&#6e7a82Noch steht hier niemand - Stifter kommen mit /mitglied tafel an auf die Tafel."),
                new Zeile(StiftertafelSatz.NAME, 1L, Einsatz.von("name", "Zora"),
                        "&#a5b4bfZora"),
                // Dienste am Kontorschreiber einstellen und annehmen [A24].
                new Zeile(AuftragSatz.NEU_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWare oder Dienst - du waehlst als Naechstes."),
                new Zeile(AuftragSatz.WAHL_WARE_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Ware bestellen"),
                new Zeile(AuftragSatz.WAHL_DIENST_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Dienst einstellen"),
                new Zeile(AuftragSatz.WAHL_DIENST_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfJemand soll etwas fuer dich tun - Belohnung und Text fragt das Fenster."),
                new Zeile(AuftragSatz.DIENST_NAME, 1L, Einsatz.von("text", "Zaun streichen"),
                        "&#c6a15bDienst: Zaun streichen"),
                new Zeile(AuftragSatz.DIENST_ERKLAERUNG, 1L, Einsatz.von("belohnung", "1.000 Mark").mit("tage", "14"),
                        "&#a5b4bfBelohnung 1.000 Mark nach der Abnahme, noch 14 Tage annehmbar"),
                new Zeile(AuftragSatz.EIGENER_DIENST_NAME, 1L, Einsatz.von("text", "Zaun streichen"),
                        "&#73bf96Dein Dienst: Zaun streichen"),
                new Zeile(AuftragSatz.EIGENER_DIENST_ERKLAERUNG, 1L, Einsatz.von("rest", "1.000 Mark").mit("tage", "14"),
                        "&#a5b4bf1.000 Mark hinterlegt, noch 14 Tage - Klick: zurueckziehen"),
                new Zeile(AuftragSatz.ANNEHMEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Annehmen"),
                new Zeile(AuftragSatz.ANNEHMEN_ERKLAERUNG, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#a5b4bfDu uebernimmst den Dienst - 1.000 Mark bekommst du, wenn der Geber ihn abnimmt."),
                new Zeile(AuftragSatz.EINGABE_DIENST_TEXT, 1L, Einsatz.von("laenge", "160"),
                        "&#a5b4bfWas soll getan werden? (hoechstens 160 Zeichen)"),
                new Zeile(AuftragSatz.ANGENOMMEN, 1L, Einsatz.von("nr", 7L).mit("belohnung", "1.000 Mark"),
                        "&#73bf96Du hast Dienst 7 angenommen - 1.000 Mark bekommst du, wenn der Geber ihn abnimmt."),
                new Zeile(AuftragSatz.ANNEHMEN_UNGEWISS, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dOb du Dienst 7 angenommen hast, liess sich nicht feststellen - vielleicht angenommen.&#a5b4bf Steht er noch am Brett, hast du ihn nicht."),
                new Zeile(AuftragSatz.DIENST_OHNE_TEXT, 1L, Einsatz.keine(),
                        "&#d9564dEin Dienst braucht einen Text - sonst weiss niemand, was zu tun ist. Nichts gebucht."),
                // Der Dienstweg am Kontorschreiber: Meine Auftraege, fertig melden, abnehmen [A25].
                new Zeile(AuftragSatz.MEINE_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Meine Auftraege"),
                new Zeile(AuftragSatz.MEINE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDeine laufenden Dienste - fertig melden und abnehmen."),
                new Zeile(AuftragSatz.MEINE_LEER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bKeine laufenden Dienste"),
                new Zeile(AuftragSatz.MEINE_LEER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Angenommene und eingestellte Dienste stehen hier, bis sie abgenommen sind."),
                new Zeile(AuftragSatz.MEIN_ANGENOMMEN, 1L, Einsatz.von("belohnung", "1.000 Mark").mit("tage", "14"),
                        "&#a5b4bfDu hast ihn angenommen - Klick: fertig melden. 1.000 Mark nach der Abnahme, noch 14 Tage."),
                new Zeile(AuftragSatz.MEIN_ANGENOMMEN_GEBER, 1L, Einsatz.von("tage", "14"),
                        "&#a5b4bfAngenommen - der Nehmer arbeitet daran, noch 14 Tage."),
                new Zeile(AuftragSatz.MEIN_FERTIG, 1L, Einsatz.von("belohnung", "1.000 Mark").mit("tage", "3"),
                        "&#73bf96Fertig gemeldet - Klick: abnehmen (1.000 Mark an den Nehmer). Noch 3 Tage, danach gilt er als abgenommen."),
                new Zeile(AuftragSatz.MEIN_FERTIG_HEUTE, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#73bf96Fertig gemeldet - die Abnahmefrist ist um, er gilt gleich als abgenommen (1.000 Mark an den Nehmer)."),
                new Zeile(AuftragSatz.MEIN_FERTIG_NEHMER, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#a5b4bfFertig gemeldet - der Geber nimmt ab; spaetestens nach der Abnahmefrist bekommst du 1.000 Mark."),
                new Zeile(AuftragSatz.MEIN_STREIT, 1L, Einsatz.keine(),
                        "&#d9564dIm Streit - die Belohnung bleibt hinterlegt, das Team entscheidet."),
                new Zeile(AuftragSatz.FERTIG_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Fertig melden"),
                new Zeile(AuftragSatz.FERTIG_ERKLAERUNG, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#a5b4bfDer Geber nimmt ab - dann bekommst du 1.000 Mark."),
                new Zeile(AuftragSatz.ABNEHMEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Abnehmen"),
                new Zeile(AuftragSatz.ABNEHMEN_ERKLAERUNG, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#a5b4bf1.000 Mark gehen aus der Treuhand an den Nehmer - endgueltig."),
                new Zeile(AuftragSatz.FERTIG_GEMELDET, 1L, Einsatz.von("nr", 7L),
                        "&#73bf96Du hast Dienst 7 fertig gemeldet - der Geber nimmt ihn ab; spaetestens nach der Abnahmefrist bekommst du die Belohnung."),
                new Zeile(AuftragSatz.ABGENOMMEN, 1L, Einsatz.von("nr", 7L).mit("betrag", "1.000 Mark"),
                        "&#73bf96Du hast Dienst 7 abgenommen - 1.000 Mark gingen an den Nehmer."),
                new Zeile(AuftragSatz.DIENST_UNGEWISS, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dOb das bei Dienst 7 durchging, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Sieh unter Meine Auftraege nach; doppelt bucht ein zweiter Klick nicht."),
                new Zeile(AuftragSatz.AN_GEBER_FERTIG, 1L, Einsatz.von("nr", 7L).mit("tage", "3"),
                        "&#73bf96Dein Dienst 7 ist fertig gemeldet - nimm ihn unter Meine Auftraege am Kontorschreiber ab, noch 3 Tage; danach gilt er als abgenommen."),
                new Zeile(AuftragSatz.DIENST_ABGELAUFEN, 1L, Einsatz.keine(),
                        "&#d9564dDieser Dienst ist abgelaufen - nichts gebucht."),
                // Ablehnen mit Grund, Team-Satz bei ungewissem Entscheid, Stiftertafel-Stufen [A25].
                new Zeile(AuftragSatz.ABLEHNEN_NAME, 1L, Einsatz.keine(),
                        "&#d9564dAblehnen"),
                new Zeile(AuftragSatz.ABLEHNEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfNicht ordentlich erledigt? Mit Grund ablehnen - das Team entscheidet den Streit."),
                new Zeile(AuftragSatz.EINGABE_ABLEHNEN_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bDienst ablehnen"),
                new Zeile(AuftragSatz.EINGABE_GRUND, 1L, Einsatz.von("laenge", "200"),
                        "&#a5b4bfWarum nimmst du ihn nicht ab? Das Team liest es (hoechstens 200 Zeichen)"),
                new Zeile(AuftragSatz.ABGELEHNT, 1L, Einsatz.von("nr", 7L),
                        "&#73bf96Du hast Dienst 7 abgelehnt - die Belohnung bleibt hinterlegt, der Streit liegt beim Team."),
                new Zeile(AuftragSatz.OHNE_GRUND, 1L, Einsatz.keine(),
                        "&#d9564dOhne Grund geht es nicht - das Team muss wissen, was fehlt; ein paar Worte genuegen."),
                new Zeile(AuftragSatz.SCHLICHTEN_ENTSCHEIDEN_UNGEWISS, 1L, Einsatz.von("nr", 7L),
                        "&#d9564dOb Auftrag 7 entschieden ist, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Sieh in /auftrag streitfaelle und im Protokoll nach; doppelt bucht ein zweiter Versuch nicht."),
                new Zeile(StiftertafelSatz.OHNE_STUFE, 1L, Einsatz.von("stufen", "stifter, goenner"),
                        "&#a5b4bfDeine Zustimmung ist gespeichert - auf der Tafel stehen aber nur: stifter, goenner."),
                // Pruefer 24 [A26]: Ja ohne Preis, Zeile an den Geber, Annahmegrenze.
                new Zeile(AuftragSatz.JA_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Ja"),
                new Zeile(AuftragSatz.AN_GEBER_ANGENOMMEN, 1L, Einsatz.von("nr", 7L),
                        "&#73bf96Dein Dienst 7 wurde angenommen - unter Meine Auftraege am Kontorschreiber siehst du den Stand."),
                new Zeile(AuftragSatz.DIENST_HOECHSTZAHL, 1L, Einsatz.von("zahl", 3L),
                        "&#d9564dDu hast schon 3 angenommene Dienste - melde erst einen fertig."),
                // Grenze 1 [Pruefer 28]: der Ware-Deckel ohne "1 offene Auftraege".
                new Zeile(AuftragSatz.HOECHSTZAHL_EINS, 1L, Einsatz.keine(),
                        "&#d9564dDu hast schon einen offenen Auftrag - mehr nimmt das Brett nicht."),
                // Grenze 1 [A28]: der eigene Satz statt "1 angenommene Dienste".
                new Zeile(AuftragSatz.DIENST_HOECHSTZAHL_EINS, 1L, Einsatz.keine(),
                        "&#d9564dDu hast schon einen angenommenen Dienst - melde ihn erst fertig."),
                // Fertig-Frist und eigene Saetze statt "noch 0 Tage" [A26].
                new Zeile(AuftragSatz.ANNEHMEN_FRIST_ERKLAERUNG, 1L, Einsatz.von("belohnung", "1.000 Mark").mit("tage", 7L),
                        "&#a5b4bfDu uebernimmst den Dienst - melde ihn binnen 7 Tagen fertig, sonst geht er an den Geber zurueck. 1.000 Mark bekommst du, wenn der Geber ihn abnimmt."),
                new Zeile(AuftragSatz.MEIN_ANGENOMMEN_UM, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#d9564dDie Frist ist um - ohne Fertigmeldung geht er gleich an den Geber zurueck (1.000 Mark)."),
                new Zeile(AuftragSatz.MEIN_ANGENOMMEN_GEBER_UM, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Frist ist um - ohne Fertigmeldung kommt die Belohnung gleich zu dir zurueck."),
                new Zeile(AuftragSatz.DIENST_UM_ERKLAERUNG, 1L, Einsatz.von("belohnung", "1.000 Mark"),
                        "&#a5b4bfBelohnung 1.000 Mark - die Laufzeit ist um, annehmen geht nicht mehr."),
                new Zeile(AuftragSatz.ABNAHMEFRIST_UM, 1L, Einsatz.keine(),
                        "&#d9564dDie Abnahmefrist ist um - der Dienst gilt als abgenommen, ablehnen geht nicht mehr."),
                // A27: der eigene Dienst mit abgelaufener Laufzeit - statt "noch 0 Tage".
                new Zeile(AuftragSatz.EIGENER_DIENST_UM_ERKLAERUNG, 1L, Einsatz.von("rest", "1.000 Mark"),
                        "&#a5b4bf1.000 Mark hinterlegt - die Laufzeit ist um, das Brett gibt es dir gleich zurueck. Klick: zurueckziehen"),
                // A27: die Auftragstafel am Kontorschreiber.
                new Zeile(AuftragSatz.TAFEL_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDas Auftragsbrett - die neuesten Auftraege"),
                new Zeile(AuftragSatz.TAFEL_LEER, 1L, Einsatz.keine(),
                        "&#6e7a82Gerade ist nichts ausgeschrieben - einstellen am Kontorschreiber."),
                new Zeile(AuftragSatz.TAFEL_WARE, 1L, Einsatz.von("menge", 64).mit("ware", "Weizen").mit("belohnung", "1.000 Mark"),
                        "&#a5b4bf64x Weizen - 1.000 Mark"),
                new Zeile(AuftragSatz.TAFEL_DIENST, 1L, Einsatz.von("text", "Zaun streichen").mit("belohnung", "1.000 Mark"),
                        "&#a5b4bfDienst: Zaun streichen - 1.000 Mark"),
                // Die Verbrauchsware [A31] - Bilder aus dem roten Lauf.
                new Zeile(VorratSatz.STAND_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDein Vorrat"),
                new Zeile(VorratSatz.STAND_ZEILE, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("ladungen", 3L),
                        "&#a5b4bf - Feuerwerkskiste: noch 3 Ladungen"),
                new Zeile(VorratSatz.NUTZUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKaufen im Muenzhaus oder mit /vorrat kaufen und dem Namen der Ware, zuenden mit /vorrat feuerwerk, ausrufen mit /vorrat ausruf und dem Text, Konfetti schalten mit /vorrat konfetti an oder aus."),
                new Zeile(VorratSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#a5b4bf/vorrat gehoert einem Spieler - die Konsole hat keinen Vorrat."),
                new Zeile(VorratSatz.UNBEKANNT, 1L, Einsatz.von("ware", "kanone"),
                        "&#d9564dEine Ware namens kanone fuehrt das Muenzhaus nicht."),
                new Zeile(VorratSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Vorrat ist gerade nicht erreichbar - nichts gebucht. Versuche es gleich noch einmal."),
                new Zeile(VorratSatz.ANGEBOT, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("posten", "feuerwerkskiste").mit("ladungen", 10L).mit("preis", "5 Goldmark").mit("bestand", 3L),
                        "&#a5b4bfFeuerwerkskiste: 10 Ladungen fuer 5 Goldmark, du hast 3. Kaufen mit /vorrat kaufen feuerwerkskiste bestaetigen"),
                new Zeile(VorratSatz.GEKAUFT, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("ladungen", 10L).mit("preis", "5 Goldmark").mit("bestand", 13L),
                        "&#73bf96Gekauft: Feuerwerkskiste, 10 Ladungen fuer 5 Goldmark. Dein Vorrat: 13."),
                new Zeile(VorratSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dDas Muenzhaus verkauft gerade nichts."),
                new Zeile(VorratSatz.WARE_AUS, 1L, Einsatz.von("ware", "Ausruf"),
                        "&#d9564dAusruf wird gerade nicht verkauft - vorhandene Ladungen bleiben dir."),
                new Zeile(VorratSatz.NEUES_ANGEBOT, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("ladungen", 2L).mit("preis", "6 Goldmark"),
                        "&#d9564dDas Angebot fuer Feuerwerkskiste hat sich geaendert, jetzt 2 Ladungen fuer 6 Goldmark - nichts gebucht. Sieh dir das Angebot noch einmal an."),
                new Zeile(VorratSatz.UEBER_HOECHSTVORRAT, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("bestand", 41L).mit("hoechstens", 50L),
                        "&#d9564dMehr Feuerwerkskiste passt nicht in deinen Vorrat: du hast 41, hoechstens 50. Nichts gebucht."),
                new Zeile(VorratSatz.ZU_WENIG_GOLDMARK, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("preis", "5 Goldmark"),
                        "&#d9564dFeuerwerkskiste kostet 5 Goldmark - so viel Goldmark hast du nicht. Nichts gebucht."),
                new Zeile(VorratSatz.UNGEWISS, 1L, Einsatz.von("ware", "Feuerwerkskiste"),
                        "&#d9564dOb der Kauf von Feuerwerkskiste ankam, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Schau mit /vorrat nach, bevor du es wiederholst."),
                new Zeile(VorratSatz.FEUERWERK_HIER_NICHT, 1L, Einsatz.keine(),
                        "&#d9564dHier zuendet kein Feuerwerk - deine Ladung bleibt."),
                new Zeile(VorratSatz.FEUERWERK_KEINE_LADUNG, 1L, Einsatz.keine(),
                        "&#d9564dDeine Feuerwerkskiste ist leer - Nachschub gibt es im Muenzhaus."),
                new Zeile(VorratSatz.FEUERWERK_GEZUENDET, 1L, Einsatz.keine(),
                        "&#73bf96Die Rakete steigt!"),
                new Zeile(VorratSatz.FEUERWERK_VERSAGT, 1L, Einsatz.keine(),
                        "&#d9564dDie Rakete wollte nicht steigen - die Ladung ist verbraucht, das Team sieht im Protokoll nach."),
                new Zeile(VorratSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Vorrat im Muenzhaus"),
                new Zeile(VorratSatz.MENUE_WARE_NAME, 1L, Einsatz.von("ware", "Feuerwerkskiste"),
                        "&#c6a15bFeuerwerkskiste"),
                new Zeile(VorratSatz.MENUE_WARE_ERKLAERUNG, 1L, Einsatz.von("ladungen", 10L).mit("preis", "5 Goldmark").mit("bestand", 3L),
                        "&#a5b4bf10 Ladungen fuer 5 Goldmark - du hast 3. Klick: kaufen"),
                new Zeile(VorratSatz.MENUE_WARE_AUS_ERKLAERUNG, 1L, Einsatz.von("bestand", 3L),
                        "&#6e7a82Gerade nicht im Verkauf - du hast 3."),
                new Zeile(VorratSatz.MENUE_FEUERWERK_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Feuerwerk zuenden"),
                new Zeile(VorratSatz.MENUE_FEUERWERK_ERKLAERUNG, 1L, Einsatz.von("bestand", 3L),
                        "&#a5b4bfEine Ladung aus deiner Kiste - du hast 3."),
                new Zeile(VorratSatz.MENUE_JA_NAME, 1L, Einsatz.von("ware", "Feuerwerkskiste").mit("preis", "5 Goldmark"),
                        "&#73bf96Feuerwerkskiste fuer 5 Goldmark kaufen"),
                new Zeile(VorratSatz.MENUE_JA_ERKLAERUNG, 1L, Einsatz.von("ladungen", 10L),
                        "&#a5b4bf10 Ladungen kommen in deinen Vorrat."),
                new Zeile(VorratSatz.MENUE_ZURUECK_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Zurueck"),
                new Zeile(VorratSatz.MENUE_ZURUECK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Zur Auswahl"),
                // Der Ausruf [A32].
                new Zeile(VorratSatz.AUSRUF_ZEILE, 1L, Einsatz.von("name", "Anna").mit("text", "Frische Fische"),
                        "&#edf1f3Marktschreier Anna:&#a5b4bf Frische Fische"),
                new Zeile(VorratSatz.AUSRUF_GESENDET, 1L, Einsatz.keine(),
                        "&#73bf96Dein Ausruf ist verkuendet."),
                new Zeile(VorratSatz.AUSRUF_VERSAGT, 1L, Einsatz.keine(),
                        "&#d9564dDein Ausruf hat niemanden erreicht - die Ladung ist verbraucht, das Team sieht im Protokoll nach."),
                new Zeile(VorratSatz.AUSRUF_UNBRAUCHBAR, 1L, Einsatz.von("laenge", 80L),
                        "&#d9564dEin Ausruf braucht sichtbaren Text, hoechstens 80 Zeichen - deine Ladung bleibt."),
                new Zeile(VorratSatz.AUSRUF_ZU_FRUEH, 1L, Einsatz.von("sekunden", 60L),
                        "&#d9564dEben erst wurde ausgerufen - der naechste Ausruf geht in 60 Sek. Deine Ladung bleibt."),
                new Zeile(VorratSatz.AUSRUF_KEINE_LADUNG, 1L, Einsatz.keine(),
                        "&#d9564dDu hast keinen Ausruf im Vorrat - Nachschub gibt es im Muenzhaus."),
                new Zeile(VorratSatz.AUSRUF_EINGABE_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bAusruf an alle"),
                new Zeile(VorratSatz.AUSRUF_EINGABE_TEXT, 1L, Einsatz.von("laenge", 80L),
                        "&#a5b4bfDein Text (hoechstens 80 Zeichen)"),
                new Zeile(VorratSatz.MENUE_AUSRUF_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Ausrufen"),
                new Zeile(VorratSatz.MENUE_AUSRUF_ERKLAERUNG, 1L, Einsatz.von("bestand", 3L),
                        "&#a5b4bfEine Zeile an alle - du hast 3. Klick: Text eingeben"),
                // Das Konfetti [A33].
                new Zeile(VorratSatz.KONFETTI_AN, 1L, Einsatz.keine(),
                        "&#73bf96Dein Konfetti ist an:&#a5b4bf im Ziel eines Rennens und am Ende der Schnitzeljagd faellt je eine Ladung. Ausschalten mit /vorrat konfetti aus"),
                new Zeile(VorratSatz.KONFETTI_AUS, 1L, Einsatz.keine(),
                        "&#73bf96Dein Konfetti ist aus&#a5b4bf - deine Ladungen bleiben liegen. Einschalten mit /vorrat konfetti an"),
                new Zeile(VorratSatz.MENUE_KONFETTI_AN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Konfetti: an"),
                new Zeile(VorratSatz.MENUE_KONFETTI_AN_ERKLAERUNG, 1L, Einsatz.von("bestand", 4L),
                        "&#a5b4bfFaellt im Rennziel und am Ende der Schnitzeljagd - du hast 4. Klick: ausschalten"),
                new Zeile(VorratSatz.MENUE_KONFETTI_AUS_NAME, 1L, Einsatz.keine(),
                        "&#d9564dKonfetti: aus"),
                new Zeile(VorratSatz.MENUE_KONFETTI_AUS_ERKLAERUNG, 1L, Einsatz.von("bestand", 4L),
                        "&#a5b4bfDeine 4 Ladungen bleiben liegen. Klick: einschalten"));
    }

    /**
     * Die Gedenktafeln und Statuen [D2..D17] - aus {@link #tabelle()} ausgelagert, weil deren
     * List.of die 64-KB-Grenze einer Methode erreichte ("Code zu gross"). Probe 11 und 11b
     * lesen beide Quellen.
     */
    private static List<Zeile> tabelleGedenken() {
        return List.of(
                new Zeile(GedenkSatz.KNOPF_NAME, 1L,
                        Einsatz.keine(),
                        "&#edf1f3Gedenktafel stiften"),
                new Zeile(GedenkSatz.KNOPF_ERKLAERUNG, 1L,
                        Einsatz.von("preis", "50.000 Mark").mit("frei", "7"),
                        "&#a5b4bfEine Tafel mit deinem Text in der Spendenhalle - &#c6a15b50.000 Mark&#a5b4bf, noch 7 Plaetze. Das Team gibt sie frei."),
                new Zeile(GedenkSatz.KNOPF_BALD, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Die Gedenktafeln kommen bald."),
                new Zeile(GedenkSatz.EINGABE_TITEL, 1L,
                        Einsatz.keine(),
                        "Gedenktafel stiften"),
                new Zeile(GedenkSatz.EINGABE_FELD, 1L,
                        Einsatz.von("zeilen", "4").mit("zeichen", "24"),
                        "Dein Text: hoechstens 4 Zeilen zu je 24 Zeichen, | trennt die Zeilen"),
                new Zeile(GedenkSatz.JA_SACHE_NAME, 1L,
                        Einsatz.keine(),
                        "&#edf1f3Deine Gedenktafel"),
                new Zeile(GedenkSatz.JA_SACHE_ERKLAERUNG, 1L,
                        Einsatz.von("text", "Zum Gedenken"),
                        "&#a5b4bfZum Gedenken"),
                new Zeile(GedenkSatz.JA_NAME, 1L,
                        Einsatz.von("preis", "50.000 Mark"),
                        "&#73bf96Ja, fuer 50.000 Mark stiften"),
                new Zeile(GedenkSatz.JA_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDer Preis wird sofort abgebucht; das Team prueft deinen Antrag."),
                new Zeile(GedenkSatz.BEANTRAGT, 1L,
                        Einsatz.von("preis", "50.000 Mark"),
                        "&#73bf96Deine Gedenktafel ist beantragt - bezahlt &#c6a15b50.000 Mark&#73bf96.&#a5b4bf Das Team gibt sie frei."),
                new Zeile(GedenkSatz.UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dOb dein Antrag ankam, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Sieh mit /mark verlauf nach, bevor du noch einmal stiftest."),
                new Zeile(GedenkSatz.KEINE_PLAETZE, 1L,
                        Einsatz.keine(),
                        "&#d9564dAlle Plaetze fuer Gedenktafeln sind vergeben - nichts gebucht."),
                new Zeile(GedenkSatz.STEUERSCHULD, 1L,
                        Einsatz.keine(),
                        "&#d9564dErst die Grundsteuer begleichen - solange stiftest du nichts."),
                new Zeile(GedenkSatz.UNGUELTIG, 1L,
                        Einsatz.von("zeilen", "4").mit("zeichen", "24"),
                        "&#d9564dDieser Text passt nicht auf die Tafel.&#a5b4bf Hoechstens 4 Zeilen zu je 24 Zeichen, | trennt die Zeilen."),
                new Zeile(GedenkSatz.AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dGedenktafeln werden gerade nicht gestiftet."),
                new Zeile(GedenkSatz.ZU_WENIG_GELD, 1L,
                        Einsatz.von("preis", "50.000 Mark"),
                        "&#d9564dDafuer fehlt dir Geld - die Tafel kostet 50.000 Mark."),
                new Zeile(GedenkSatz.ABGELEHNT_AN_STIFTER, 1L,
                        Einsatz.von("text", "Zum Gedenken / an Anna").mit("grund", "Zu lang").mit("betrag", "0 Mark"),
                        "&#d9564dDeine Gedenktafel 'Zum Gedenken / an Anna' wurde abgelehnt: Zu lang&#a5b4bf Zurueck: 0 Mark."),
                new Zeile(GedenkSatz.ABGELEHNT_BEITRITT, 1L,
                        Einsatz.von("text", "Zum Gedenken / an Anna").mit("grund", "Zu lang"),
                        "&#d9564dDeine Gedenktafel 'Zum Gedenken / an Anna' wurde abgelehnt: Zu lang&#a5b4bf Ob etwas erstattet wurde, zeigt /mark verlauf."),
                new Zeile(GedenkSatz.TEAM_NAME, 1L,
                        Einsatz.keine(),
                        "&#edf1f3Antraege (Team)"),
                new Zeile(GedenkSatz.TEAM_ERKLAERUNG, 1L,
                        Einsatz.von("offen", "2").mit("stehen", "1"),
                        "&#a5b4bf2 offen, 1 stehen."),
                new Zeile(GedenkSatz.ANTRAG_NAME, 1L,
                        Einsatz.von("nr", "12").mit("name", "Anna"),
                        "&#edf1f3Antrag 12 von Anna"),
                new Zeile(GedenkSatz.ANTRAG_ERKLAERUNG, 1L,
                        Einsatz.von("text", "Zum Gedenken").mit("preis", "50.000 Mark"),
                        "&#a5b4bfZum Gedenken - bezahlt 50.000 Mark"),
                new Zeile(GedenkSatz.STEHT_NAME, 1L,
                        Einsatz.von("nr", "12").mit("platz", "t1"),
                        "&#edf1f3Tafel 12 auf t1"),
                new Zeile(GedenkSatz.STEHT_ERKLAERUNG, 1L,
                        Einsatz.von("name", "Anna").mit("text", "Zum Gedenken"),
                        "&#a5b4bfZum Gedenken - gestiftet von Anna"),
                new Zeile(GedenkSatz.FREIGEBEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Freigeben"),
                new Zeile(GedenkSatz.FREIGEBEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDie Tafel kommt auf den naechsten freien Platz."),
                new Zeile(GedenkSatz.ABLEHNEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#d9564dAblehnen"),
                new Zeile(GedenkSatz.ABLEHNEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfMit Grund; erstattet nach gedenken.erstatten-bei-ablehnung."),
                new Zeile(GedenkSatz.ENTFERNEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#d9564dEntfernen"),
                new Zeile(GedenkSatz.ENTFERNEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfDer Platz wird frei; erstattet nach gedenken.erstatten-bei-entfernung."),
                new Zeile(GedenkSatz.GRUND_TITEL, 1L,
                        Einsatz.von("nr", "12"),
                        "Antrag 12 ablehnen"),
                new Zeile(GedenkSatz.GRUND_FELD, 1L,
                        Einsatz.keine(),
                        "Der Grund fuer den Stifter"),
                new Zeile(GedenkSatz.FREIGEGEBEN, 1L,
                        Einsatz.von("nr", "12").mit("platz", "t1"),
                        "&#73bf96Antrag 12 ist freigegeben - Platz t1."),
                new Zeile(GedenkSatz.ABGELEHNT, 1L,
                        Einsatz.von("nr", "12").mit("betrag", "0 Mark"),
                        "&#73bf96Antrag 12 ist abgelehnt - zurueck 0 Mark."),
                new Zeile(GedenkSatz.ENTFERNT, 1L,
                        Einsatz.von("nr", "12").mit("betrag", "0 Mark"),
                        "&#73bf96Tafel 12 ist entfernt - zurueck 0 Mark."),
                new Zeile(GedenkSatz.SCHON_ENTSCHIEDEN, 1L,
                        Einsatz.von("nr", "12"),
                        "&#d9564dUeber 12 ist schon entschieden."),
                new Zeile(GedenkSatz.TEAM_KEINE_PLAETZE, 1L,
                        Einsatz.keine(),
                        "&#d9564dKein Platz frei - erst eine Tafel entfernen."),
                new Zeile(GedenkSatz.TEAM_UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dOb das ankam, liess sich nicht feststellen - sieh in der Liste nach, bevor du es wiederholst."),
                new Zeile(GedenkSatz.TAFEL_ZEILE, 1L,
                        Einsatz.von("zeile", "Zum Gedenken"),
                        "&#edf1f3Zum Gedenken"),
                new Zeile(GedenkSatz.TAFEL_STIFTER, 1L,
                        Einsatz.von("name", "Anna").mit("monat", "Dezember").mit("jahr", "2026"),
                        "&#6e7a82gestiftet von Anna, Dezember 2026"),
                new Zeile(GedenkSatz.STIFTER_FREIGEGEBEN, 1L,
                        Einsatz.von("text", "Zum Gedenken / an Anna").mit("platz", "t1"),
                        "&#73bf96Deine Gedenktafel steht jetzt - Platz t1:&#a5b4bf Zum Gedenken / an Anna"),
                new Zeile(GedenkSatz.STIFTER_ENTFERNT, 1L,
                        Einsatz.von("text", "Weg").mit("grund", "veraltet"),
                        "&#d9564dDeine Gedenktafel 'Weg' wurde entfernt: veraltet&#a5b4bf Ob etwas erstattet wurde, zeigt /mark verlauf."),
                // D15: die Statue (Knopf, Vorlagen-Seite, Absage).
                new Zeile(GedenkSatz.KNOPF_STATUE_NAME, 1L,
                        Einsatz.keine(),
                        "&#edf1f3Statue stiften"),
                new Zeile(GedenkSatz.KNOPF_STATUE_ERKLAERUNG, 1L,
                        Einsatz.von("preis", "750.000 Mark").mit("frei", "4"),
                        "&#a5b4bfEine Figur im Ratsgarten mit deinem Namen - &#c6a15b750.000 Mark&#a5b4bf, noch 4 Sockel. Das Team gibt sie frei."),
                new Zeile(GedenkSatz.KNOPF_STATUE_BALD, 1L,
                        Einsatz.keine(),
                        "&#6e7a82Die Statuen kommen bald."),
                new Zeile(GedenkSatz.VORLAGE_NAME, 1L,
                        Einsatz.von("figur", "Wilhelm der Seefahrer"),
                        "&#edf1f3Wilhelm der Seefahrer"),
                new Zeile(GedenkSatz.VORLAGE_ERKLAERUNG, 1L,
                        Einsatz.von("preis", "750.000 Mark"),
                        "&#a5b4bfDiese Figur stiften - &#c6a15b750.000 Mark&#a5b4bf. Dein Name steht auf der Inschrift."),
                new Zeile(GedenkSatz.VORLAGE_UNBEKANNT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDiese Figur ist nicht mehr zu haben - nichts gebucht."),
                // D16: nicht baubar (grauer Freigeben-Knopf und Antwort an das Team).
                new Zeile(GedenkSatz.NICHT_BAUBAR_WELT, 1L,
                        Einsatz.keine(),
                        "&#d9564dStatue nicht baubar: die Gedenkwelt ist nicht geladen.&#a5b4bf Ablehnen erstattet nach gedenken.erstatten-bei-ablehnung."),
                new Zeile(GedenkSatz.NICHT_BAUBAR_VORLAGE, 1L,
                        Einsatz.keine(),
                        "&#d9564dStatue nicht baubar: die Vorlage fehlt oder ist kaputt.&#a5b4bf Ablehnen erstattet nach gedenken.erstatten-bei-ablehnung."),
                new Zeile(GedenkSatz.NICHT_BAUBAR_SOCKEL, 1L,
                        Einsatz.keine(),
                        "&#d9564dStatue nicht baubar: kein Sockel auf der Bauseite.&#a5b4bf Ablehnen erstattet nach gedenken.erstatten-bei-ablehnung."),
                // D17: Grund beim Entfernen, die Saetze der Statue ({text} = Figur).
                new Zeile(GedenkSatz.GRUND_TITEL_ENTFERNEN, 1L,
                        Einsatz.von("nr", "12"),
                        "Nr. 12 entfernen"),
                new Zeile(GedenkSatz.STATUE_JA_NAME, 1L,
                        Einsatz.von("text", "Wilhelm der Seefahrer"),
                        "&#edf1f3Deine Statue (Wilhelm der Seefahrer)"),
                new Zeile(GedenkSatz.STATUE_STEHT_NAME, 1L,
                        Einsatz.von("nr", "12").mit("text", "Wilhelm der Seefahrer").mit("platz", "s1"),
                        "&#edf1f3Statue 12 (Wilhelm der Seefahrer) auf s1"),
                new Zeile(GedenkSatz.STATUE_FREIGEGEBEN, 1L,
                        Einsatz.von("text", "Wilhelm der Seefahrer").mit("platz", "s1"),
                        "&#73bf96Deine Statue (Wilhelm der Seefahrer) steht jetzt - Sockel s1."),
                new Zeile(GedenkSatz.STATUE_ABGELEHNT, 1L,
                        Einsatz.von("text", "Wilhelm der Seefahrer").mit("grund", "Zu gross").mit("betrag", "0 Mark"),
                        "&#d9564dDeine Statue (Wilhelm der Seefahrer) wurde abgelehnt: Zu gross&#a5b4bf Zurueck: 0 Mark."),
                new Zeile(GedenkSatz.STATUE_ABGELEHNT_BEITRITT, 1L,
                        Einsatz.von("text", "Wilhelm der Seefahrer").mit("grund", "Zu gross"),
                        "&#d9564dDeine Statue (Wilhelm der Seefahrer) wurde abgelehnt: Zu gross&#a5b4bf Ob etwas erstattet wurde, zeigt /mark verlauf."),
                new Zeile(GedenkSatz.STATUE_ENTFERNT, 1L,
                        Einsatz.von("text", "Wilhelm der Seefahrer").mit("grund", "-"),
                        "&#d9564dDeine Statue (Wilhelm der Seefahrer) wurde entfernt: -&#a5b4bf Ob etwas erstattet wurde, zeigt /mark verlauf."),
                new Zeile(GedenkSatz.STATUE_TEAM_ENTFERNT, 1L,
                        Einsatz.von("nr", "12").mit("text", "Wilhelm der Seefahrer").mit("betrag", "0 Mark"),
                        "&#73bf96Statue 12 (Wilhelm der Seefahrer) ist entfernt - zurueck 0 Mark."),
                new Zeile(GedenkSatz.NEU_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Neu setzen"),
                new Zeile(GedenkSatz.NEU_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfSetzt die Statue auf ihrem Sockel neu - kostenlos. Wer im Kasten steht, wird versetzt."),
                new Zeile(GedenkSatz.NEU_JA_NAME, 1L,
                        Einsatz.von("nr", "12").mit("text", "Wilhelm der Seefahrer"),
                        "&#c6a15bJa, Statue 12 (Wilhelm der Seefahrer) neu setzen"),
                new Zeile(GedenkSatz.NEU_GESETZT, 1L,
                        Einsatz.von("nr", "12").mit("text", "Wilhelm der Seefahrer").mit("platz", "s1"),
                        "&#73bf96Statue 12 (Wilhelm der Seefahrer) ist neu gesetzt - Sockel s1."),
                new Zeile(GedenkSatz.NEU_GESCHEITERT, 1L,
                        Einsatz.von("nr", "12").mit("grund", "IllegalStateException: kaputt"),
                        "&#d9564dStatue 12: der Bau ist gescheitert (IllegalStateException: kaputt).&#a5b4bf Vorlage und Welt pruefen; mehr im Server-Protokoll."),
                new Zeile(GedenkSatz.NEU_STEHT_NICHT, 1L,
                        Einsatz.von("nr", "12"),
                        "&#d9564dNr. 12 ist keine stehende Statue - nichts gesetzt."),
                new Zeile(GedenkSatz.NEU_NICHT_WELT, 1L,
                        Einsatz.von("nr", "12"),
                        "&#d9564dStatue 12 nicht gesetzt: die Gedenkwelt ist nicht geladen."),
                new Zeile(GedenkSatz.NEU_NICHT_VORLAGE, 1L,
                        Einsatz.von("nr", "12"),
                        "&#d9564dStatue 12 nicht gesetzt: die Vorlage fehlt oder ist kaputt."),
                new Zeile(GedenkSatz.NEU_NICHT_SOCKEL, 1L,
                        Einsatz.von("nr", "12"),
                        "&#d9564dStatue 12 nicht gesetzt: ihr Sockel fehlt auf der Bauseite."),
                // [D19, Pruefer 18] Grau ohne Eingabe; kein Bau ohne sicheren Stand.
                new Zeile(GedenkSatz.TEAM_OHNE_EINGABE, 1L, Einsatz.keine(),
                        "&#d9564dEingabe nicht verfuegbar&#a5b4bf - ohne Dialog laesst sich kein Grund eingeben."),
                new Zeile(GedenkSatz.STATUE_FREIGEGEBEN_KEIN_STAND, 1L,
                        Einsatz.von("nr", "12").mit("platz", "s1"),
                        "&#d9564dAntrag 12 ist freigegeben (Sockel s1), die Statue aber nicht gesetzt: Spieler oder Begleiter im Kasten und kein sicherer Stand daneben.&#a5b4bf Spaeter mit [neu setzen] setzen."),
                new Zeile(GedenkSatz.NEU_KEIN_STAND, 1L,
                        Einsatz.von("nr", "12"),
                        "&#d9564dStatue 12 nicht gesetzt: Spieler oder Begleiter im Kasten und kein sicherer Stand daneben.&#a5b4bf Erst den Kasten raeumen, dann neu setzen."),
                // [D20] Freigegeben, Bau misslungen aus anderem Grund - mit Grund.
                new Zeile(GedenkSatz.STATUE_FREIGEGEBEN_NICHT_GESETZT, 1L,
                        Einsatz.von("nr", "12").mit("platz", "s1").mit("grund", "wurf"),
                        "&#d9564dAntrag 12 ist freigegeben (Sockel s1), die Statue aber nicht gesetzt (wurf).&#a5b4bf Spaeter mit [neu setzen] setzen; mehr im Server-Protokoll."),
                // [D21, Gutachten 12] Begleiter heim vor der Statue; Tafel erst nach Zeichnen.
                new Zeile(GedenkSatz.STATUE_BEGLEITER_HEIM, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#a5b4bfDein Begleiter ging heim - am Sockel s1 wird eine Statue gesetzt."),
                new Zeile(GedenkSatz.TAFEL_FREIGEGEBEN_NICHT_GEZEICHNET, 1L,
                        Einsatz.von("nr", "12").mit("platz", "t1"),
                        "&#d9564dAntrag 12 ist freigegeben (Platz t1), die Tafel aber noch nicht gezeichnet.&#a5b4bf Sie erscheint beim naechsten Zeichnen; mehr im Server-Protokoll."),
                // [D23] Entfernt, aber nicht neu gezeichnet - die alte Tafel haengt noch.
                new Zeile(GedenkSatz.TAFEL_ENTFERNT_NICHT_GEZEICHNET, 1L,
                        Einsatz.von("nr", "12").mit("platz", "t1").mit("betrag", "0 Mark"),
                        "&#d9564dTafel 12 ist entfernt - zurueck 0 Mark, haengt aber noch auf Platz t1.&#a5b4bf Sie verschwindet beim naechsten Zeichnen; mehr im Server-Protokoll."),
                // [D26] [raeumen]: Reste auf einem Sockel ohne stehende Statue.
                new Zeile(GedenkSatz.RAEUMEN_NAME, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#d9564dSockel s1: Reste raeumen"),
                new Zeile(GedenkSatz.RAEUMEN_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfHier steht keine Statue mehr, aber noch Bloecke im Kasten. Ein Klick leert ihn - kostenlos."),
                new Zeile(GedenkSatz.RAEUMEN_GERAEUMT, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#73bf96Sockel s1 ist geraeumt."),
                new Zeile(GedenkSatz.RAEUMEN_NICHTS, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#a5b4bfAuf Sockel s1 ist nichts zu raeumen."),
                new Zeile(GedenkSatz.RAEUMEN_WELT, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#d9564dSockel s1 nicht geraeumt: die Gedenkwelt ist nicht geladen."),
                new Zeile(GedenkSatz.RAEUMEN_WURF, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#d9564dSockel s1 liess sich nicht raeumen.&#a5b4bf Mehr im Server-Protokoll."),
                new Zeile(GedenkSatz.RAEUMEN_UNLESBAR, 1L,
                        Einsatz.von("platz", "s1"),
                        "&#d9564dSockel s1 nicht geraeumt: das Gedenkbuch ist gerade nicht lesbar.&#a5b4bf Spaeter noch einmal versuchen."));
    }

    /** Das Stadtfest im Stadtmenue [E18] - eigene Methode wegen der 64-KB-Grenze. */
    private static List<Zeile> tabelleBahnE() {
        return List.of(
                new Zeile(StadtmenueSatz.FEST_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bStadtfest"),
                new Zeile(StadtmenueSatz.FEST_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfEin Fest am Festplatz buchen oder absagen - bezahlt aus der Stadtkasse."),
                new Zeile(StadtmenueSatz.FEST_PAKET_NAME, 1L,
                        Einsatz.von("paket", "klein"),
                        "&#c6a15bPaket klein"),
                new Zeile(StadtmenueSatz.FEST_PAKET_ERKLAERUNG, 1L,
                        Einsatz.von("preis", "25.000 Mark").mit("minuten", 5L),
                        "&#a5b4bf25.000 Mark, 5 Minuten."),
                new Zeile(StadtmenueSatz.FEST_SOFORT_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bSofort beginnen"),
                new Zeile(StadtmenueSatz.FEST_SPAETER_NAME, 1L,
                        Einsatz.von("stunden", 3L),
                        "&#c6a15bIn 3 Std. beginnen"),
                new Zeile(StadtmenueSatz.FEST_BEGINN_ERKLAERUNG, 1L,
                        Einsatz.von("paket", "klein"),
                        "&#a5b4bfPaket klein - dein Standort wird der Festplatz."),
                new Zeile(StadtmenueSatz.FEST_JA_NAME, 1L,
                        Einsatz.von("paket", "klein"),
                        "&#c6a15bJa, Fest klein buchen"),
                new Zeile(StadtmenueSatz.FEST_JA_ERKLAERUNG, 1L,
                        Einsatz.von("preis", "25.000 Mark").mit("minuten", 5L).mit("beginn", "09.12. 19:00"),
                        "&#a5b4bf25.000 Mark aus der Stadtkasse, 5 Minuten ab 09.12. 19:00."),
                new Zeile(StadtmenueSatz.FEST_OFFEN_NAME, 1L,
                        Einsatz.von("paket", "klein"),
                        "&#c6a15bFest klein gebucht"),
                new Zeile(StadtmenueSatz.FEST_OFFEN_ERKLAERUNG, 1L,
                        Einsatz.von("beginn", "09.12. 19:00").mit("ende", "09.12. 19:05"),
                        "&#a5b4bfVon 09.12. 19:00 bis 09.12. 19:05."),
                new Zeile(StadtmenueSatz.FEST_ABSAGEN_NAME, 1L,
                        Einsatz.keine(),
                        "&#c6a15bAbsagen"),
                new Zeile(StadtmenueSatz.FEST_ABSAGEN_ERKLAERUNG, 1L,
                        Einsatz.von("erstattung", "22.500 Mark").mit("frist", "09.12. 18:00"),
                        "&#a5b4bf22.500 Mark zurueck in die Stadtkasse, moeglich bis 09.12. 18:00."),
                new Zeile(StadtmenueSatz.FEST_FREMD, 1L,
                        Einsatz.keine(),
                        "&#e3c57eStell dich fuer den Festplatz in deine eigene Stadt."),
                new Zeile(StadtmenueSatz.FEST_GEBUCHT, 1L,
                        Einsatz.von("stadt", "eins").mit("paket", "klein").mit("preis", "25.000 Mark").mit("beginn", "09.12. 19:00"),
                        "&#73bf96Das Stadtfest klein in eins ist gebucht - 25.000 Mark aus der Stadtkasse, Beginn 09.12. 19:00."),
                new Zeile(StadtmenueSatz.FEST_ABGESAGT, 1L,
                        Einsatz.von("erstattung", "22.500 Mark"),
                        "&#73bf96Das Stadtfest ist abgesagt - 22.500 Mark zurueck in die Stadtkasse."),
                new Zeile(StadtmenueSatz.FEST_AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dStadtfeste sind gerade abgeschaltet."),
                new Zeile(StadtmenueSatz.FEST_PAKET_UNBEKANNT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDieses Paket gibt es nicht mehr."),
                new Zeile(StadtmenueSatz.FEST_NEUES_ANGEBOT, 1L,
                        Einsatz.von("preis", "25.000 Mark"),
                        "&#d9564dDer Preis hat sich geaendert - jetzt 25.000 Mark. Nichts gebucht."),
                new Zeile(StadtmenueSatz.FEST_STEUERSCHULD, 1L,
                        Einsatz.keine(),
                        "&#d9564dDie Stadt schuldet Grundsteuer - erst begleichen."),
                new Zeile(StadtmenueSatz.FEST_ABSTAND, 1L,
                        Einsatz.von("beginn", "09.12. 19:00"),
                        "&#d9564dUm diese Zeit ist schon ein Fest (Beginn 09.12. 19:00) - such dir eine andere Zeit."),
                new Zeile(StadtmenueSatz.FEST_ZU_WENIG, 1L,
                        Einsatz.von("preis", "25.000 Mark"),
                        "&#d9564dIn der Stadtkasse fehlt Geld - das Fest kostet 25.000 Mark."),
                new Zeile(StadtmenueSatz.FEST_KEIN_FEST, 1L,
                        Einsatz.keine(),
                        "&#d9564dDeine Stadt hat kein offenes Fest mehr."),
                new Zeile(StadtmenueSatz.FEST_ZU_SPAET, 1L,
                        Einsatz.keine(),
                        "&#e3c57eAbsagen geht nicht mehr - das Fest findet statt."),
                new Zeile(StadtmenueSatz.FEST_UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dUnklar, ob es angekommen ist - vielleicht gebucht. Bitte im Stadtmenue nachsehen, bevor du es noch einmal versuchst."),
                new Zeile(StadtmenueSatz.FEST_ABSAGE_UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dUnklar, ob die Absage angekommen ist - vielleicht abgesagt. Bitte im Stadtmenue oder unter /termine nachsehen, bevor du es noch einmal versuchst."),
                new Zeile(StadtmenueSatz.FEST_ANSAGE_GEDROSSELT, 1L,
                        Einsatz.keine(),
                        "&#e3c57eDie Ansage an alle faellt aus - deine Stadt hat eben erst ein Fest angesagt. Dein Fest bleibt gebucht und steht im Stadtmenue."),
                new Zeile(StadtmenueSatz.JA_NAME, 1L,
                        Einsatz.keine(),
                        "&#73bf96Ja"),
                new Zeile(StadtmenueSatz.FEST_GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDas ging gerade nicht - bitte im Stadtmenue nachsehen und noch einmal versuchen."),
                new Zeile(StadtmenueSatz.FEST_SCHON_GEPLANT, 1L,
                        Einsatz.von("beginn", "09.12. 19:00"),
                        "&#d9564dDeine Stadt hat schon ein Fest (Beginn 09.12. 19:00) - erst danach oder nach einer Absage."),
                new Zeile(StadtmenueSatz.FEST_ZU_WEIT, 1L,
                        Einsatz.von("stunden", 3L),
                        "&#d9564dSo weit voraus geht nicht - hoechstens 3 Std."),
                new Zeile(StadtmenueSatz.FEST_ZU_FRUEH, 1L,
                        Einsatz.von("paket", "gross").mit("stunden", 24L),
                        "&#d9564dDas Fest gross braucht mindestens 24 Std. Vorlauf - bitte einen spaeteren Beginn waehlen."),
                new Zeile(StadtmenueSatz.FEST_BEGINN_VORBEI, 1L,
                        Einsatz.von("beginn", "09.12. 19:00"),
                        "&#d9564dDer Beginn 09.12. 19:00 ist schon vorbei - nichts gebucht. Bitte einen neuen Beginn waehlen."),
                new Zeile(FreistadtSatz.ENDE_FEST, 1L,
                        Einsatz.von("paket", "klein").mit("beginn", "09.12. 21:00")
                                .mit("erstattung", "22.500 Mark"),
                        "&#e3c57eDas geplante Stadtfest (klein, Beginn 09.12. 21:00) wird abgesagt - 22.500 Mark davon gehen zurueck in die Stadtkasse und sind oben mitgezaehlt."),
                new Zeile(FreistadtSatz.FEST_OHNE_ERSTATTUNG, 1L,
                        Einsatz.von("paket", "klein").mit("beginn", "09.12. 21:00"),
                        "&#e3c57eDas geplante Stadtfest (klein, Beginn 09.12. 21:00) faellt weg - ohne Erstattung."),
                new Zeile(StadtmenueSatz.FEST_BEGINNT, 1L,
                        Einsatz.von("stadt", "eins").mit("paket", "klein"),
                        "&#73bf96Das Stadtfest in eins beginnt (klein)!"),
                new Zeile(StadtmenueSatz.FEST_ENDET, 1L,
                        Einsatz.von("stadt", "eins"),
                        "&#a5b4bfDas Stadtfest in eins ist zu Ende."),
                new Zeile(StadtmenueSatz.FEST_ANGEKUENDIGT, 1L,
                        Einsatz.von("stadt", "eins").mit("paket", "gross")
                                .mit("beginn", "10.12. 18:00"),
                        "&#73bf96In eins ist ein Stadtfest (gross) angekuendigt - Beginn 10.12. 18:00."),
                new Zeile(StadtmenueSatz.FEST_ABGESAGT_ANSAGE, 1L,
                        Einsatz.von("stadt", "eins").mit("paket", "gross")
                                .mit("beginn", "10.12. 18:00"),
                        "&#e3c57eDas Stadtfest (gross) in eins am 10.12. 18:00 faellt aus - es wurde abgesagt."),
                new Zeile(StadtmenueSatz.FEST_ERINNERUNG_ANSAGE, 1L,
                        Einsatz.von("stadt", "eins").mit("paket", "gross")
                                .mit("beginn", "10.12. 18:00"),
                        "&#73bf96Erinnerung: In eins beginnt am 10.12. 18:00 ein Stadtfest (gross)."),
                new Zeile(StadtmenueSatz.FEST_ERINNERUNG_GEDROSSELT, 1L,
                        Einsatz.von("stadt", "eins").mit("paket", "gross")
                                .mit("beginn", "10.12. 18:00"),
                        "&#e3c57eDie Erinnerung an dein Stadtfest (gross) in eins am 10.12. 18:00 ging nicht an alle - deine Stadt hatte kurz davor schon eine Ansage. Das Fest bleibt gebucht."),
                new Zeile(StadtmenueSatz.FEST_HINREISEN, 1L,
                        Einsatz.von("stadt", "eins"),
                        "&#edf1f3[Hinreisen nach eins]"),
                new Zeile(StadtmenueSatz.FEST_LEISTE, 1L,
                        Einsatz.von("stadt", "eins").mit("minuten", 5L),
                        "&#edf1f3Stadtfest in eins - noch 5 Min."));
    }

    /** Stehende Shops und verlorene Auflage [B43] - eigene Methode, tabelle() steht an der 64-KB-Grenze. */
    private static List<Zeile> tabelleKantenB43() {
        return List.of(
                new Zeile(MietSatz.ABSAGE_SHOPS_STEHEN, 1L,
                        Einsatz.von("laden", "halle-1").mit("orte", "3/71/5, 9/71/5"),
                        "&#d9564dhalle-1 ist noch nicht gekuendigt - dort stehen noch Kistenshops,"
                                + " die sich nicht abbauen liessen: 3/71/5, 9/71/5.\n"
                                + "&#a5b4bfNichts ist verloren. Versuch es spaeter noch einmal oder"
                                + " sag es dem Team."),
                new Zeile(FreistadtSatz.AUFLAGE_VERLOREN, 1L,
                        Einsatz.von("stadt", "annastadt").mit("was", "ein vergebenes Grundstueck")
                                .mit("folge", "der Teleporter fuer Fremde"),
                        "&#d9564dannastadt erfuellt die Auflage nicht mehr.\n"
                                + "&#a5b4bfEs fehlt: ein vergebenes Grundstueck. Solange ruht der"
                                + " Teleporter fuer Fremde; bestehende Kistenshops handeln weiter."
                                // [N48] und wie er es zurueckbekommt
                                + " Ist es wieder da, gilt alles von selbst: Ein Grundstueck"
                                + " bietest du mit /freistadt grundstueck anbieten an, Regeln"
                                + " setzt du mit /freistadt regeln."),
                // Nacharbeit B43: stehende Shops bei Stadt/Grundstueck/Parzelle, /shop loesen.
                new Zeile(FreistadtSatz.SHOPS_STEHEN, 1L,
                        Einsatz.von("orte", "3/71/5, 9/71/5"), "&#d9564dEs ist nichts geschehen - auf dem Grund stehen noch Kistenshops, die sich nicht abbauen liessen: 3/71/5, 9/71/5.\n&#a5b4bfNichts ist verloren. Versuch es spaeter noch einmal oder sag es dem Team."),
                new Zeile(ParzellenSatz.AUFGEBEN_SHOPS_STEHEN, 1L,
                        Einsatz.von("x", 2).mit("z", -1).mit("orte", "3/71/5"), "&#d9564dParzelle 2/-1 ist nicht aufgegeben - dort stehen noch Kistenshops, die sich nicht abbauen liessen: 3/71/5.\n&#a5b4bfNichts ist verloren. Versuch es spaeter noch einmal oder sag es dem Team."),
                new Zeile(ShopSatz.SHOP_LOESEN_KEINER, 1L,
                        Einsatz.von("x", "4").mit("y", "71").mit("z", "5"), "&#d9564dBei 4 71 5 steht kein Spielershop (weder Schild noch Kiste)."),
                new Zeile(ShopSatz.SHOP_LOESEN_FRAGE, 1L,
                        Einsatz.von("x", "4").mit("y", "71").mit("z", "5")
                                .mit("orte", "3/71/5"), "&#e3c57eKistenshops bei 4 71 5 loesen? Betroffen (Schilder): 3/71/5.\n&#a5b4bf  Ist die Kiste erreichbar, geht ihr Inhalt wie beim Mietende ins Abholfach des Besitzers. Sonst werden die Eintraege ohne Inhalt geloescht - der ist nicht nachweisbar.\n&#d9564d  /shop loesen 4 71 5 bestaetigen"),
                new Zeile(ShopSatz.SHOP_LOESEN_ERGEBNIS, 1L,
                        Einsatz.von("abgebaut", "0").mit("geloest", "2").mit("stehen", "0"),
                        "&#73bf96Erledigt: 0 regulaer abgebaut, 2 ohne Kiste geloescht, 0 stehen noch.\n&#a5b4bfBesitzer, Ware und Preise stehen im Serverprotokoll."),
                new Zeile(ShopSatz.SHOP_LOESEN_GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Kistenshops liessen sich gerade nicht lesen - es ist nichts geschehen.&#a5b4bf Der Grund steht im Serverprotokoll."));
    }

    /** [43d] Die Rastersperre von /parzelle. */
    private static List<Zeile> tabelleRaster43d() {
        return List.of(
                new Zeile(ParzellenSatz.RASTER_GESPERRT, 1L, Einsatz.keine(),
                        "&#d9564d  Parzellen sind gerade gesperrt: Das Raster der Markstadt"
                                + " wird geprueft. Bitte melde dich beim Team."));
    }

    /** Der Verteiler auf dem Ankunftsfeld [E43n] - eigene Methode, tabelle() steht an der 64-KB-Grenze (Merge 43). */
    private static List<Zeile> tabelleVerteilerE43() {
        return List.of(
                new Zeile(FreistadtSatz.VERTEILER_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bOffene Freistaedte"),
                new Zeile(FreistadtSatz.VERTEILER_ZEILE, 1L, Einsatz.von("name", "neustadt"),
                        "&#a5b4bf  neustadt"),
                new Zeile(FreistadtSatz.VERTEILER_LEER, 1L, Einsatz.keine(),
                        "&#6e7a82  Noch hat keine Stadt einen Teleporter."),
                new Zeile(FreistadtSatz.VERTEILER_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82Rechtsklick: Liste zum Anklicken"));
    }

    /** Die Suchzeile von /markt suchen [I42] - eigene Methode, tabelle() steht an der 64-KB-Grenze. */
    private static List<Zeile> tabelleMarktI42() {
        return List.of(
                new Zeile(MarktSatz.SUCHE_ZEILE, 1L,
                        Einsatz.von("anbieter", "Anna").mit("welt", "freimarken:altfurt")
                                .mit("x", 100).mit("y", -60).mit("z", 19).mit("menge", 5)
                                .mit("ware", "STONE")
                                .mit("besonders", " (mit Besonderheit)")
                                .mit("kauf", " · Kauf 2 Mark")
                                .mit("verkauf", ""),
                        "&#a5b4bf  &#edf1f3Anna&#a5b4bf freimarken:altfurt 100/-60/19 · 5x"
                                + " STONE (mit Besonderheit) · Kauf 2 Mark"));
    }

    /** Die Auktion [H44b] - eigene Methode, tabelle() steht an der 64-KB-Grenze. */
    private static List<Zeile> tabelleAuktion() {
        return List.of(
                new Zeile(AuktionSatz.NUTZUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfBeim Auktionator oder mit /auktion liste ansehen, /auktion einstellen Stunden Startgebot und wahlweise Sofortkaufpreis (Stapel in der Hand), /auktion bieten Nummer Betrag, /auktion zurueckziehen Nummer. Gewonnene Ware holst du mit /laden abholfach."),
                new Zeile(AuktionSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#a5b4bf/auktion gehoert einem Spieler - die Konsole bietet nicht."),
                new Zeile(AuktionSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas Auktionshaus ist gerade nicht erreichbar - nichts gebucht. Versuche es gleich noch einmal."),
                new Zeile(AuktionSatz.STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dDu hast Grundsteuerschuld - bis sie bezahlt ist, stellst du nichts ein und bietest nicht.\n&#a5b4bfZurueckziehen und Abholen gehen weiter. Begleichen: /steuer zahlen"),
                new Zeile(AuktionSatz.STAND_EIGENE, 1L, Einsatz.keine(),
                        "&#c6a15bDeine Auktionen"),
                new Zeile(AuktionSatz.STAND_GEBOTE, 1L, Einsatz.keine(),
                        "&#c6a15bHier bietest du am hoechsten"),
                new Zeile(AuktionSatz.STAND_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfDu hast keine laufende Auktion und kein Hoechstgebot."),
                new Zeile(AuktionSatz.LISTE_KOPF, 1L, Einsatz.von("seite", 2L),
                        "&#c6a15bLaufende Auktionen, Seite 2"),
                new Zeile(AuktionSatz.LISTE_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfGerade laeuft keine Auktion."),
                new Zeile(AuktionSatz.ZEILE, 1L, Einsatz.von("nr", "a1b2c3d4").mit("ware", "16x Diamant").mit("gebot", "120 Mark").mit("naechstes", "126 Mark").mit("stunden", 5L),
                        "&#a5b4bf - a1b2c3d4: 16x Diamant, Gebot 120 Mark, naechstes ab 126 Mark, noch 5 Std."),
                new Zeile(AuktionSatz.ZEILE_SOFORT, 1L, Einsatz.von("nr", "a1b2c3d4").mit("ware", "16x Diamant").mit("gebot", "120 Mark").mit("naechstes", "126 Mark").mit("stunden", 5L).mit("sofort", "500 Mark"),
                        "&#a5b4bf - a1b2c3d4: 16x Diamant, Gebot 120 Mark, naechstes ab 126 Mark, Sofortkauf 500 Mark, noch 5 Std."),
                new Zeile(AuktionSatz.UNBEKANNT, 1L, Einsatz.von("nr", "a1b2c3d4"),
                        "&#d9564dEine laufende Auktion a1b2c3d4 gibt es nicht - die Nummer steht in /auktion liste."),
                new Zeile(AuktionSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dDas Auktionshaus hat geschlossen - laufende Auktionen werden trotzdem abgerechnet."),
                new Zeile(AuktionSatz.LEERE_HAND, 1L, Einsatz.keine(),
                        "&#d9564dNimm den Stapel, den du versteigern willst, in die Hand."),
                new Zeile(AuktionSatz.NICHT_NEHMBAR, 1L, Einsatz.keine(),
                        "&#d9564dLeihgaben und gebundene Werkzeuge lassen sich nicht versteigern."),
                new Zeile(AuktionSatz.EINGESTELLT, 1L, Einsatz.von("nr", "a1b2c3d4").mit("ware", "16x Diamant").mit("start", "10 Mark").mit("stunden", 5L).mit("gebuehr", "10 Mark"),
                        "&#73bf96Eingestellt als a1b2c3d4: 16x Diamant, Startgebot 10 Mark, 5 Std.&#a5b4bf Die Einstellgebuehr von 10 Mark ist bezahlt."),
                new Zeile(AuktionSatz.VERBOTEN, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#d9564d16x Diamant darf nicht versteigert werden - der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.LAUFZEIT, 1L, Einsatz.von("laufzeiten", "12, 24, 48, 72"),
                        "&#d9564dWaehle eine dieser Laufzeiten in Stunden: 12, 24, 48, 72. Der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.STARTGEBOT, 1L, Einsatz.von("mindestens", "15 Mark"),
                        "&#d9564dDas Startgebot muss mindestens 15 Mark sein. Der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.SOFORTKAUF, 1L, Einsatz.keine(),
                        "&#d9564dDer Sofortkaufpreis muss ueber dem Startgebot liegen. Der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.SOFORTKAUF_AUS, 1L, Einsatz.keine(),
                        "&#d9564dEinen Sofortkaufpreis gibt es gerade nicht - stelle ohne ihn ein. Der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.ZU_VIELE, 1L, Einsatz.von("hoechstens", 5L),
                        "&#d9564dDu hast schon 5 laufende Auktionen - mehr gehen nicht. Der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.EINSTELLGEBUEHR_FEHLT, 1L, Einsatz.von("gebuehr", "10 Mark"),
                        "&#d9564dDas Einstellen kostet 10 Mark - so viel hast du nicht. Der Stapel bleibt bei dir."),
                new Zeile(AuktionSatz.ABGELEGT, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#d9564dOb die Auktion ankam, war unklar - sie steht nicht.&#a5b4bf 16x Diamant liegt in deinem Abholfach (/laden abholfach), die Gebuehr ist nicht bezahlt."),
                new Zeile(AuktionSatz.NICHT_EINGESTELLT, 1L, Einsatz.keine(),
                        "&#d9564dDas Auktionshaus antwortete nicht - nichts gebucht, der Stapel ist zurueck bei dir."),
                new Zeile(AuktionSatz.EINSTELLEN_UNGEWISS, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#d9564dOb die Auktion fuer 16x Diamant ankam, liess sich nicht feststellen.&#a5b4bf Die Ware ist beim Auktionshaus. Schau mit /auktion und im Abholfach nach, bevor du etwas wiederholst - sonst melde dich beim Team."),
                new Zeile(AuktionSatz.GEBOTEN, 1L, Einsatz.von("nr", "a1b2c3d4").mit("ware", "16x Diamant").mit("gebot", "120 Mark"),
                        "&#73bf96Dein Gebot von 120 Mark auf 16x Diamant (a1b2c3d4) steht.&#a5b4bf Das Geld liegt in der Treuhand; wirst du ueberboten, kommt es zurueck."),
                new Zeile(AuktionSatz.SOFORT_GEKAUFT, 1L, Einsatz.von("nr", "a1b2c3d4").mit("ware", "16x Diamant").mit("preis", "500 Mark"),
                        "&#73bf96Sofort gekauft: 16x Diamant (a1b2c3d4) fuer 500 Mark.&#a5b4bf Die Ware liegt in deinem Abholfach (/laden abholfach)."),
                new Zeile(AuktionSatz.VORBEI, 1L, Einsatz.von("nr", "a1b2c3d4"),
                        "&#d9564dDie Auktion a1b2c3d4 ist schon zu Ende - abgerechnet wird gleich."),
                new Zeile(AuktionSatz.EIGENE, 1L, Einsatz.keine(),
                        "&#d9564dAuf die eigene Auktion bietest du nicht."),
                new Zeile(AuktionSatz.ZWEITKONTO, 1L, Einsatz.keine(),
                        "&#d9564dDu teilst eine Adresse mit dem Einsteller - darum bietest du hier nicht."),
                new Zeile(AuktionSatz.SCHON_HOECHSTER, 1L, Einsatz.keine(),
                        "&#d9564dDu bietest hier schon am hoechsten."),
                new Zeile(AuktionSatz.ZU_NIEDRIG, 1L, Einsatz.von("mindestens", "15 Mark"),
                        "&#d9564dDas naechste Gebot muss mindestens 15 Mark sein."),
                new Zeile(AuktionSatz.GEBOT_NICHT_GEDECKT, 1L, Einsatz.von("gebot", "120 Mark"),
                        "&#d9564dSo viel hast du nicht (120 Mark) - nichts gebucht."),
                new Zeile(AuktionSatz.VERALTET, 1L, Einsatz.keine(),
                        "&#d9564dJemand war schneller - nichts gebucht. Sieh dir das neue Gebot an."),
                new Zeile(AuktionSatz.NICHT_GEBOTEN, 1L, Einsatz.keine(),
                        "&#d9564dDas Auktionshaus antwortete nicht - nichts gebucht. Versuche es gleich noch einmal."),
                new Zeile(AuktionSatz.BIETEN_UNGEWISS, 1L, Einsatz.von("nr", "a1b2c3d4"),
                        "&#d9564dOb dein Gebot auf a1b2c3d4 ankam, liess sich nicht feststellen - vielleicht gebucht.&#a5b4bf Schau mit /auktion nach, bevor du nochmal bietest."),
                new Zeile(AuktionSatz.UEBERBOTEN, 1L, Einsatz.von("ware", "16x Diamant").mit("gebot", "120 Mark"),
                        "&#d9564dDu bist ueberboten: 16x Diamant steht jetzt bei 120 Mark.&#a5b4bf Dein Gebot ist zurueck auf deinem Konto."),
                new Zeile(AuktionSatz.ZURUECKGEZOGEN, 1L, Einsatz.von("nr", "a1b2c3d4").mit("ware", "16x Diamant"),
                        "&#73bf96Zurueckgezogen: 16x Diamant (a1b2c3d4).&#a5b4bf Die Ware liegt in deinem Abholfach (/laden abholfach); die Einstellgebuehr bleibt bezahlt."),
                new Zeile(AuktionSatz.FREMD, 1L, Einsatz.keine(),
                        "&#d9564dDas ist nicht deine Auktion."),
                new Zeile(AuktionSatz.HAT_GEBOT, 1L, Einsatz.keine(),
                        "&#d9564dAuf diese Auktion wurde schon geboten - zurueckziehen geht nicht mehr."),
                new Zeile(AuktionSatz.NICHT_ZURUECKGEZOGEN, 1L, Einsatz.keine(),
                        "&#d9564dDas Auktionshaus antwortete nicht - nichts geaendert. Versuche es gleich noch einmal."),
                new Zeile(AuktionSatz.RUECKZUG_UNGEWISS, 1L, Einsatz.von("nr", "a1b2c3d4"),
                        "&#d9564dOb a1b2c3d4 zurueckgezogen ist, liess sich nicht feststellen.&#a5b4bf Schau mit /auktion und im Abholfach nach."),
                new Zeile(AuktionSatz.ENDE_VERKAUFT, 1L, Einsatz.von("ware", "16x Diamant").mit("gebot", "120 Mark").mit("gebuehr", "10 Mark"),
                        "&#73bf96Versteigert: 16x Diamant fuer 120 Mark.&#a5b4bf Der Erloes ist auf deinem Konto, abzueglich 10 Mark Marktgebuehr."),
                new Zeile(AuktionSatz.ENDE_GEWONNEN, 1L, Einsatz.von("ware", "16x Diamant").mit("gebot", "120 Mark"),
                        "&#73bf96Ersteigert: 16x Diamant fuer 120 Mark.&#a5b4bf Die Ware liegt in deinem Abholfach (/laden abholfach)."),
                new Zeile(AuktionSatz.ENDE_ZURUECK, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#a5b4bfAuf 16x Diamant hat niemand geboten - die Ware liegt wieder in deinem Abholfach (/laden abholfach)."),
                new Zeile(AuktionSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Auktionshaus"),
                new Zeile(AuktionSatz.MENUE_AUKTION_NAME, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#c6a15b16x Diamant"),
                new Zeile(AuktionSatz.MENUE_AUKTION_ERKLAERUNG, 1L, Einsatz.von("nr", "a1b2c3d4").mit("gebot", "120 Mark").mit("naechstes", "126 Mark").mit("stunden", 5L),
                        "&#a5b4bfa1b2c3d4 - Gebot 120 Mark, naechstes ab 126 Mark, noch 5 Std."),
                new Zeile(AuktionSatz.MENUE_AUKTION_SOFORT_ERKLAERUNG, 1L, Einsatz.von("nr", "a1b2c3d4").mit("gebot", "120 Mark").mit("naechstes", "126 Mark").mit("stunden", 5L).mit("sofort", "500 Mark"),
                        "&#a5b4bfa1b2c3d4 - Gebot 120 Mark, naechstes ab 126 Mark, Sofortkauf 500 Mark, noch 5 Std."),
                new Zeile(AuktionSatz.MENUE_LEER_NAME, 1L, Einsatz.keine(),
                        "&#6e7a82Nichts im Angebot"),
                new Zeile(AuktionSatz.MENUE_LEER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Hier laeuft gerade keine Auktion."),
                new Zeile(AuktionSatz.MENUE_LAUFEND_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Laufende Auktionen"),
                new Zeile(AuktionSatz.MENUE_LAUFEND_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfAlles, was gerade versteigert wird"),
                new Zeile(AuktionSatz.MENUE_EIGENE_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Meine Auktionen"),
                new Zeile(AuktionSatz.MENUE_EIGENE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWas du eingestellt hast"),
                new Zeile(AuktionSatz.MENUE_GEBOTE_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Meine Gebote"),
                new Zeile(AuktionSatz.MENUE_GEBOTE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWo du am hoechsten bietest"),
                new Zeile(AuktionSatz.MENUE_EINSTELLEN_NAME, 1L, Einsatz.von("stunden", 5L),
                        "&#73bf96Einstellen fuer 5 Std."),
                new Zeile(AuktionSatz.MENUE_EINSTELLEN_ERKLAERUNG, 1L, Einsatz.von("gebuehr", "10 Mark"),
                        "&#a5b4bfDen Stapel in deiner Hand - Gebuehr 10 Mark. Klick: Preis eingeben"),
                new Zeile(AuktionSatz.MENUE_ABHOLEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Abholen"),
                new Zeile(AuktionSatz.MENUE_ABHOLEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfGewonnene und zurueckgegebene Ware"),
                new Zeile(AuktionSatz.MENUE_BIETEN_NAME, 1L, Einsatz.von("gebot", "120 Mark"),
                        "&#73bf96120 Mark bieten"),
                new Zeile(AuktionSatz.MENUE_BIETEN_ERKLAERUNG, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#a5b4bfDas naechste Mindestgebot auf 16x Diamant. Klick: bieten"),
                new Zeile(AuktionSatz.MENUE_SOFORT_NAME, 1L, Einsatz.von("sofort", "500 Mark"),
                        "&#73bf96Sofort kaufen fuer 500 Mark"),
                new Zeile(AuktionSatz.MENUE_SOFORT_ERKLAERUNG, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#a5b4bf16x Diamant gehoert dir sofort. Klick: kaufen"),
                new Zeile(AuktionSatz.MENUE_RUECKZUG_NAME, 1L, Einsatz.keine(),
                        "&#d9564dZurueckziehen"),
                new Zeile(AuktionSatz.MENUE_RUECKZUG_ERKLAERUNG, 1L, Einsatz.von("ware", "16x Diamant"),
                        "&#a5b4bf16x Diamant geht in dein Abholfach; die Gebuehr bleibt bezahlt."),
                new Zeile(AuktionSatz.MENUE_WEITER_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Weiter"),
                new Zeile(AuktionSatz.MENUE_VORHER_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Zurueck"),
                new Zeile(AuktionSatz.MENUE_ZURUECK_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Zur Liste"),
                new Zeile(AuktionSatz.MENUE_BLAETTERN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#6e7a82Blaettern"),
                new Zeile(AuktionSatz.EINGABE_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bAuktion einstellen"),
                new Zeile(AuktionSatz.EINGABE_PREIS, 1L, Einsatz.von("mindestens", "15 Mark").mit("stunden", 5L),
                        "&#a5b4bfStartgebot (mindestens 15 Mark), wahlweise ein Leerzeichen und der Sofortkaufpreis - 5 Std."));
    }

    /** Die Gegner [12.12.2026, Q45] - eigene Methode. */
    private static List<Zeile> tabelleGegnerQ45() {
        return List.of(
                new Zeile(GegnerSatz.ANKUENDIGUNG, 1L, Einsatz.von("name", "Hirschkoenig"),
                        "&#d9564dHirschkoenig ist erschienen!&#a5b4bf Wer mitkaempft, teilt den Topf nach Beitrag."),
                new Zeile(GegnerSatz.SIEG, 1L, Einsatz.von("name", "Hirschkoenig").mit("mark", "300 Mark"),
                        "&#73bf96Hirschkoenig ist besiegt.&#a5b4bf Dein Anteil: 300 Mark. Deine Beute liegt in deinem Inventar."),
                new Zeile(GegnerSatz.SIEG_OHNE_GELD, 1L, Einsatz.von("name", "Der Vogt"),
                        "&#73bf96Der Vogt ist besiegt.&#a5b4bf Deine Beute liegt in deinem Inventar."),
                new Zeile(GegnerSatz.RUECKZUG, 1L, Einsatz.von("name", "Hirschkoenig"),
                        "&#e3c57eHirschkoenig zieht sich zurueck - niemand war mehr in der Naehe."),
                new Zeile(GegnerSatz.LEINE, 1L, Einsatz.von("name", "Hirschkoenig"),
                        "&#e3c57eHirschkoenig kehrt an seinen Ort zurueck und heilt sich."),
                new Zeile(GegnerSatz.NETZ, 1L, Einsatz.von("rest", 2L),
                        "&#d9564dDas Rettungsnetz hat dich aufgefangen.&#a5b4bf Noch 2-mal in diesem Kampf."),
                new Zeile(GegnerSatz.NETZ_AUS, 1L, Einsatz.keine(),
                        "&#d9564dDas Rettungsnetz traegt dich in diesem Kampf nicht mehr."),
                new Zeile(GegnerSatz.BEUTE_VOLL, 1L, Einsatz.keine(),
                        "&#e3c57eDein Inventar ist voll - der Rest der Beute liegt in deinem Abholfach."),
                new Zeile(GegnerSatz.LOCKMITTEL_VORLAUF, 1L, Einsatz.von("name", "Gorm der Wolkenriese").mit("sekunden", 10L),
                        "&#d9564dGorm der Wolkenriese naht - noch 10 Sekunden."),
                new Zeile(GegnerSatz.LOCKMITTEL_ORT, 1L, Einsatz.keine(),
                        "&#d9564dHier kann das Lockmittel nicht wirken - nicht auf fremdem Grund, nicht in der Stadt."),
                new Zeile(GegnerSatz.LOCKMITTEL_WELT, 1L, Einsatz.keine(),
                        "&#d9564dDieses Lockmittel wirkt in dieser Welt nicht."),
                new Zeile(GegnerSatz.LOCKMITTEL_VOLL, 1L, Einsatz.keine(),
                        "&#d9564dZu viele Gegner gleichzeitig - versuche es gleich noch einmal."),
                new Zeile(GegnerSatz.LOCKMITTEL_INSELSTUFE, 1L, Einsatz.von("stufe", 3L),
                        "&#d9564dErst ab Insel-Stufe 3 ist deine Insel gross genug fuer diesen Kampf."),
                new Zeile(GegnerSatz.TITEL_NEU, 1L, Einsatz.von("siege", 1L),
                        "&#73bf96Ein neuer Titel ist dein!&#a5b4bf Siege in dieser Welt: 1. Anlegen kannst du ihn bei deiner Kosmetik."),
                new Zeile(GegnerSatz.BEUTE_BODEN, 1L, Einsatz.keine(),
                        "&#e3c57eDein Inventar ist voll - ein Teil der Beute liegt zu deinen Fuessen."),
                new Zeile(GegnerSatz.LOCKMITTEL_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDas Lockmittel wirkt gerade nicht - versuche es gleich noch einmal. Es ist nichts verbraucht."),
                new Zeile(GegnerSatz.LOCKMITTEL_LAEUFT, 1L, Einsatz.keine(),
                        "&#d9564dDein Lockmittel wirkt schon - warte, bis der Gegner da ist. Es ist nichts verbraucht."),
                new Zeile(GegnerSatz.HAENDLER_ZEILE, 1L, Einsatz.von("name", "Waldhorn").mit("gegner", "Hirschkoenig").mit("art", "hirschkoenig").mit("preis", "900 Mark"),
                        "&#c6a15bWaldhorn&#a5b4bf ruft Hirschkoenig - 900 Mark (/lockmittel kaufen hirschkoenig und der Preis als Zahl)"),
                new Zeile(GegnerSatz.HAENDLER_HINWEIS, 1L, Einsatz.keine(),
                        "&#6e7a82Ein Lockmittel wirkt mit Rechtsklick an einem erlaubten Ort. Lockmittel erzeugen kein Geld - sie kosten so viel wie der Topf."),
                new Zeile(GegnerSatz.HAENDLER_LEER, 1L, Einsatz.keine(),
                        "&#e3c57eGerade gibt es keine Lockmittel."),
                new Zeile(GegnerSatz.HAENDLER_UNBEKANNT, 1L, Einsatz.von("art", "drache"),
                        "&#d9564dEin Lockmittel drache gibt es nicht. /lockmittel zeigt die Liste."),
                new Zeile(GegnerSatz.HAENDLER_PREIS, 1L, Einsatz.von("preis", "1.300 Mark"),
                        "&#d9564dDer Preis hat sich gerade geaendert - jetzt 1.300 Mark. Es ist nichts gebucht."),
                new Zeile(GegnerSatz.HAENDLER_PLATZ, 1L, Einsatz.keine(),
                        "&#d9564dDein Inventar ist voll - mach ein Fach frei. Es ist nichts gebucht."),
                new Zeile(GegnerSatz.HAENDLER_GELD, 1L, Einsatz.von("preis", "900 Mark"),
                        "&#d9564dDafuer reicht dein Geld nicht (900 Mark)."),
                new Zeile(GegnerSatz.HAENDLER_UNGEWISS, 1L, Einsatz.keine(),
                        "&#d9564dUnklar, ob der Kauf gebucht ist - bitte nicht noch einmal kaufen und dem Team Bescheid geben."),
                new Zeile(GegnerSatz.HAENDLER_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDer Haendler ist gerade gestoert. Es ist nichts gebucht."),
                new Zeile(GegnerSatz.HAENDLER_GEKAUFT, 1L, Einsatz.von("name", "Waldhorn").mit("preis", "900 Mark"),
                        "&#73bf96Waldhorn gekauft fuer 900 Mark.&#a5b4bf Rechtsklick an einem erlaubten Ort ruft den Gegner."),
                new Zeile(GegnerSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Lockmittel-Haendler"),
                new Zeile(GegnerSatz.MENUE_ART_NAME, 1L, Einsatz.von("name", "Waldhorn"),
                        "&#c6a15bWaldhorn"),
                new Zeile(GegnerSatz.MENUE_ART_ERKLAERUNG, 1L, Einsatz.von("gegner", "Hirschkoenig").mit("preis", "900 Mark"),
                        "&#a5b4bfRuft Hirschkoenig - 900 Mark. Klick: kaufen"),
                new Zeile(GegnerSatz.MENUE_JA_NAME, 1L, Einsatz.von("name", "Waldhorn"),
                        "&#73bf96Waldhorn kaufen"),
                new Zeile(GegnerSatz.MENUE_JA_ERKLAERUNG, 1L, Einsatz.von("gegner", "Hirschkoenig").mit("preis", "900 Mark"),
                        "&#a5b4bfFuer 900 Mark - ruft Hirschkoenig."),
                new Zeile(GegnerSatz.MENUE_ZURUECK_NAME, 1L, Einsatz.keine(),
                        "&#6e7a82Zurueck"),
                new Zeile(GegnerSatz.MENUE_ZURUECK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfZur Liste"));
    }

    /** Die Drachenfluege [E40, Merge 40] - eigene Methode, tabelle() steht an der 64-KB-Grenze. */
    private static List<Zeile> tabelleDrachen() {
        return List.of(
                new Zeile(DrachenSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDer Drachenhorst ist gerade nicht erreichbar - nichts gebucht. Versuche es gleich noch einmal."),
                new Zeile(DrachenSatz.AUS, 1L, Einsatz.keine(),
                        "&#d9564dDie Drachen ruhen gerade - heute fliegt niemand."),
                new Zeile(DrachenSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Drachenwart"),
                new Zeile(DrachenSatz.MENUE_FREI_NAME, 1L, Einsatz.von("preis", "25 Goldmark"),
                        "&#c6a15bDrachenfluege freischalten - 25 Goldmark"),
                new Zeile(DrachenSatz.MENUE_FREI_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfEinmalig. Danach fliegst du von hier zu jedem Ziel - jeder Flug kostet Mark. Klick: weiter"),
                new Zeile(DrachenSatz.MENUE_FREI_JA_NAME, 1L, Einsatz.von("preis", "25 Goldmark"),
                        "&#73bf96Ja, fuer 25 Goldmark freischalten"),
                new Zeile(DrachenSatz.MENUE_FREI_JA_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: kaufen"),
                new Zeile(DrachenSatz.MENUE_ROUTE_NAME, 1L, Einsatz.von("ziel", "Hafen").mit("preis", "400 Mark"),
                        "&#c6a15bHafen - 400 Mark"),
                new Zeile(DrachenSatz.MENUE_ROUTE_ERKLAERUNG, 1L, Einsatz.von("sekunden", 20L),
                        "&#a5b4bfEtwa 20 Sekunden auf dem Ruecken des Drachen. Klick: weiter"),
                new Zeile(DrachenSatz.MENUE_FLUG_JA_NAME, 1L, Einsatz.von("ziel", "Hafen").mit("preis", "400 Mark"),
                        "&#73bf96Ja, nach Hafen fliegen fuer 400 Mark"),
                new Zeile(DrachenSatz.MENUE_FLUG_JA_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: aufsitzen"),
                new Zeile(DrachenSatz.MENUE_KEINE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bKein Flug von hier"),
                new Zeile(DrachenSatz.MENUE_KEINE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfVon diesem Horst fliegt gerade kein Drache."),
                new Zeile(DrachenSatz.FREIGESCHALTET, 1L, Einsatz.von("preis", "25 Goldmark"),
                        "&#73bf96Die Drachenfluege sind freigeschaltet&#a5b4bf - bezahlt 25 Goldmark. Waehle jetzt dein Ziel."),
                new Zeile(DrachenSatz.NEUES_ANGEBOT, 1L, Einsatz.von("preis", "30 Goldmark"),
                        "&#d9564dDer Preis hat sich gerade geaendert - jetzt 30 Goldmark. Bitte noch einmal bestaetigen."),
                new Zeile(DrachenSatz.STEUERSCHULD, 1L, Einsatz.keine(),
                        "&#d9564dErst die Steuerschuld begleichen - bis dahin schaltet der Drachenwart nichts frei."),
                new Zeile(DrachenSatz.ZU_WENIG_GOLDMARK, 1L, Einsatz.von("preis", "25 Goldmark"),
                        "&#d9564dDafuer fehlen dir Goldmark - die Freischaltung kostet 25 Goldmark."),
                new Zeile(DrachenSatz.FERN, 1L, Einsatz.von("reichweite", 6L),
                        "&#d9564dKomm naeher an den Drachenwart - hoechstens 6 Bloecke."),
                new Zeile(DrachenSatz.GESPERRT, 1L, Einsatz.keine(),
                        "&#d9564dErst die Drachenfluege freischalten."),
                new Zeile(DrachenSatz.KAMPF, 1L, Einsatz.von("sekunden", 12L),
                        "&#d9564dMitten im Kampf steigt niemand auf einen Drachen - noch 12 Sekunden."),
                new Zeile(DrachenSatz.SCHON_IM_FLUG, 1L, Einsatz.keine(),
                        "&#d9564dDu fliegst doch schon."),
                new Zeile(DrachenSatz.VOLL, 1L, Einsatz.keine(),
                        "&#d9564dAlle Drachen sind gerade unterwegs - versuche es gleich noch einmal."),
                new Zeile(DrachenSatz.RENNEN, 1L, Einsatz.keine(),
                        "&#d9564dWaehrend eines Rennens fliegt niemand."),
                new Zeile(DrachenSatz.FALSCHE_WELT, 1L, Einsatz.keine(),
                        "&#d9564dDieser Drache fliegt von einem anderen Horst ab."),
                new Zeile(DrachenSatz.START, 1L, Einsatz.von("ziel", "Hafen").mit("sekunden", 20L),
                        "&#73bf96Festhalten - der Drache fliegt nach Hafen.&#a5b4bf Etwa 20 Sekunden."),
                new Zeile(DrachenSatz.GELANDET, 1L, Einsatz.von("ziel", "Hafen"),
                        "&#73bf96Gelandet: Hafen."),
                new Zeile(DrachenSatz.NOTLANDUNG, 1L, Einsatz.von("ziel", "Hafen"),
                        "&#e3c57eDein Drachenflug endete unterwegs - du bist sicher in Hafen gelandet."));
    }

    private static List<Zeile> tabelleBahnF40() {
        Einsatz um = Einsatz.von("x", "2").mit("z", "-1");
        return List.of(
                new Zeile(ChunkgrenzeSatz.ZU_VIELE, 1L,
                        Einsatz.von("gruppe", "Trichter").mit("hoechstens", 32L),
                        "&#d9564dIn diesem Chunk stehen schon 32 Trichter - mehr laesst die Stadt nicht zu. Bau den Rest im Nachbarchunk."),
                new Zeile(BodennachzugSatz.NICHT_BEREIT, 1L, Einsatz.keine(),
                        "&#a5b4bf/freimarken boden ist nicht bereit - ohne Markstadt gibt es keinen Weg nachzuziehen."),
                new Zeile(BodennachzugSatz.HILFE, 1L, Einsatz.keine(),
                        "&#a5b4bfBenutzung: /freimarken boden x z zeigt, was am Weg um Parzelle x/z nicht zur Ablage passt; mit ok dahinter wird nachgezogen."),
                new Zeile(BodennachzugSatz.NACHGEZOGEN, 1L,
                        um.mit("spalten", 5L).mit("bloecke", 9L),
                        "&#a5b4bfBoden um Parzelle 2/-1 nachgezogen: 5 Spalten, 9 Bloecke gesetzt."),
                new Zeile(BodennachzugSatz.PASST, 1L, um,
                        "&#a5b4bfBoden um Parzelle 2/-1: Weg und Mauer passen zur Ablage - nichts zu tun."),
                new Zeile(BodennachzugSatz.VORSCHAU, 1L, um.mit("spalten", 5L)
                        .mit("von-x", "64").mit("bis-x", "70").mit("von-z", "-7").mit("bis-z", "3")
                        .mit("verschwindet", 3L).mit("verfuellt", 4L),
                        "&#a5b4bfBoden um Parzelle 2/-1: 5 Spalten passen nicht zur Ablage.\n&#a5b4bfBetroffen: x 64 bis 70, z -7 bis 3 - Weg-Schmuck der Stadt dort wuerde mit geraeumt.\n&#a5b4bfDabei verschwinden 3 Bloecke, 4 Fehlstellen werden gefuellt.\n&#a5b4bfNachziehen mit /freimarken boden 2 -1 ok"),
                new Zeile(BodennachzugSatz.ABGEBROCHEN, 1L, um,
                        "&#a5b4bfBoden um Parzelle 2/-1: abgebrochen, siehe Serverprotokoll."));
    }

    /** Truhenbuch [G42 Nacharbeit] - eigene Tafel, tabelle() ist an der Grenze der Methodengroesse. */
    private static List<Zeile> tabelleBahnG42() {
        return List.of(
                new Zeile(BlockSatz.TRUHE_ZEILE, 1L,
                        Einsatz.von("zeit", "12.12.2026 18:00").mit("wer", "Anna")
                                .mit("menge", "-3").mit("ware", "minecraft:diamond"),
                        "&#a5b4bf  12.12.2026 18:00  Anna Behaelter -3 minecraft:diamond"),
                new Zeile(BlockSatz.TRUHE_ZEILE_UNSICHER, 1L,
                        Einsatz.von("zeit", "12.12.2026 18:00").mit("wer", "Anna")
                                .mit("menge", "+2").mit("ware", "minecraft:dirt"),
                        "&#6e7a82  12.12.2026 18:00  Anna Behaelter +2 minecraft:dirt (unsicher)"),
                new Zeile(BlockSatz.RUECKWEG_TRUHEN, 1L,
                        Einsatz.von("zurueck", 2L).mit("teilweise", 1L).mit("offen", 0L)
                                .mit("gemeldet", 1L),
                        "&#a5b4bf  Behaelter: 2 zurueck, 1 teilweise, 0 offen gelassen&#6e7a82 - 1"
                                + " Zeilen nur gemeldet (kein Spieler genannt oder unsicher)."),
                new Zeile(BlockSatz.RUECKWEG_TRUHEN_ZU_VIELE, 1L,
                        Einsatz.von("zeilen", 501L).mit("grenze", 500L),
                        "&#d9564d  Behaelter: mindestens 501 Zeilen&#6e7a82 - die Grenze liegt bei 500,"
                                + " an den Behaeltern wurde NICHTS getan."));
    }

    /** Rang Buerger "eigene Parzelle bebaut" [K44] - eigene Tafel wegen der Methodengroesse. */
    private static List<Zeile> tabelleBahnK44() {
        return List.of(
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_PARZELLE_BEBAUT, 1L,
                        Einsatz.von("zahl", 1L),
                        "&#a5b4bf- 1 selbst gesetzter Block auf deiner Parzelle"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_PARZELLE_BEBAUT, 2L,
                        Einsatz.von("zahl", 500L),
                        "&#a5b4bf- 500 selbst gesetzte Bloecke auf deiner Parzelle"),
                new Zeile(MarkSatz.MUENZHAUS_BEDINGUNG_PARZELLE_BEBAUT, 0L,
                        Einsatz.von("zahl", 0L),
                        "&#a5b4bf- 0 selbst gesetzte Bloecke auf deiner Parzelle"));
    }

    /** Die Shopbesitzer-Meldung [13.12.2026, K44 Nacharbeit]: fuenfzehn Saetze, alle SATZ. */
    private static List<Zeile> tabelleShopmeldungK44() {
        return List.of(
                new Zeile(ShopSatz.SHOP_MELDUNG_SOFORT_VERKAUFT, 1L,
                        Einsatz.von("kunde", "Anna").mit("stueck", 16L).mit("ware", "Diamant").mit("betrag", "95 Mark"),
                        "&#a5b4bfAnna hat an deinem Shop 16x Diamant gekauft - &#c6a15b+95 Mark"),
                new Zeile(ShopSatz.SHOP_MELDUNG_SOFORT_ANGEKAUFT, 1L,
                        Einsatz.von("kunde", "Anna").mit("stueck", 16L).mit("ware", "Diamant").mit("betrag", "80 Mark"),
                        "&#a5b4bfAnna hat deinem Shop 16x Diamant verkauft - &#c6a15b-80 Mark"),
                new Zeile(ShopSatz.SHOP_MELDUNG_SAMMEL_VERKAUFT, 1L,
                        Einsatz.von("stueck", 32L).mit("betrag", "190 Mark"),
                        "&#a5b4bfDeine Shops haben seit der letzten Meldung 32 Stueck verkauft - &#c6a15b+190 Mark"),
                new Zeile(ShopSatz.SHOP_MELDUNG_SAMMEL_ANGEKAUFT, 1L,
                        Einsatz.von("stueck", 64L).mit("betrag", "160 Mark"),
                        "&#a5b4bfDeine Shops haben seit der letzten Meldung 64 Stueck angekauft - &#c6a15b-160 Mark"),
                new Zeile(ShopSatz.SHOP_MELDUNG_GESETZT_SAMMEL, 1L,
                        Einsatz.keine(),
                        "&#73bf96Shopmeldung: gesammelt&#a5b4bf - beim Einloggen und regelmaessig eine Zeile je Richtung."),
                new Zeile(ShopSatz.SHOP_MELDUNG_GESETZT_SOFORT, 1L,
                        Einsatz.keine(),
                        "&#73bf96Shopmeldung: sofort&#a5b4bf - jeder Handel eine Zeile, solange du online bist; sonst gesammelt."),
                new Zeile(ShopSatz.SHOP_MELDUNG_GESETZT_AUS, 1L,
                        Einsatz.keine(),
                        "&#73bf96Shopmeldung: aus&#a5b4bf - du bekommst keine Meldung mehr ueber deine Shops."),
                new Zeile(ShopSatz.SHOP_MELDUNG_GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDie Shopmeldung liess sich nicht speichern&#a5b4bf - es bleibt die alte. Der Grund steht im Serverprotokoll."),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_TITEL, 1L,
                        Einsatz.keine(),
                        "&#c6a15bShopmeldung"),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_SAMMEL, 1L,
                        Einsatz.keine(),
                        "&#73bf96Gesammelt"),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_SAMMEL_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfBeim Einloggen und regelmaessig eine Zeile"),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_SOFORT, 1L,
                        Einsatz.keine(),
                        "&#73bf96Sofort"),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_SOFORT_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfJeder Handel eine Zeile, solange du online bist"),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dAus"),
                new Zeile(ShopSatz.SHOP_MELDUNG_MENUE_AUS_ERKLAERUNG, 1L,
                        Einsatz.keine(),
                        "&#a5b4bfKeine Meldung ueber deine Shops"));
    }

    @Test
    @DisplayName("11k44n - die Tafel der Shopmeldung haelt fuenfzehn Zeilen")
    void tabelleShopmeldungK44HatFuenfzehnZeilen() {
        assertEquals(15, tabelleShopmeldungK44().size());
    }

    @Test
    @DisplayName("11k44 - die Tafel K44 haelt drei Zeilen (Anzahl 1, 2 und 0)")
    void tabelleK44HatDreiZeilen() {
        assertEquals(3, tabelleBahnK44().size());
    }

    /** Die Hochwald-Sicherung [13.12.2026, V45]: zwei Handbalken und neunzehn Saetze, alle SATZ. */
    private static List<Zeile> tabelleBahnV45() {
        return List.of(
                new Zeile(WacheSatz.SCHUTZ_HOCHWALD_FREMD, 1L,
                        Einsatz.von("eigentuemer", "Anna"),
                        "&#d9564dDieses Feld ist gesichert - es gehoert &#edf1f3Anna"),
                new Zeile(WacheSatz.SCHUTZ_HOCHWALD_GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDie Hochwald-Sicherungen sind gerade nicht nachsehbar - hier wird nichts veraendert."),
                new Zeile(HochwaldSatz.HIER_FREI, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1").mit("preis", "5.000 Mark"),
                        "&#a5b4bfFeld &#edf1f332..63 / -32..-1&#a5b4bf ist frei. Fuer &#c6a15b5.000 Mark&#a5b4bf sicherst du es mit /hochwald sichern - dann baust und oeffnest nur du darin."),
                new Zeile(HochwaldSatz.HIER_EIGENE, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1"),
                        "&#73bf96Feld 32..63 / -32..-1 ist deine Sicherung."),
                new Zeile(HochwaldSatz.HIER_FREMD, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1").mit("besitzer", "Anna"),
                        "&#d9564dFeld 32..63 / -32..-1 ist gesichert - es gehoert &#edf1f3Anna&#d9564d."),
                new Zeile(HochwaldSatz.HIER_ANKUNFT, 1L,
                        Einsatz.von("abstand", 48L),
                        "&#e3c57eSo nah an der Ankunft wird nichts gesichert - geh mindestens 48 Bloecke weiter."),
                new Zeile(HochwaldSatz.GESICHERT, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1").mit("preis", "5.000 Mark"),
                        "&#73bf96Feld 32..63 / -32..-1 ist jetzt deine Sicherung - bezahlt: &#c6a15b5.000 Mark&#73bf96. Die Grenze leuchtet kurz auf."),
                new Zeile(HochwaldSatz.ABSAGE_AUS, 1L,
                        Einsatz.keine(),
                        "&#d9564dHochwald-Sicherungen sind gerade nicht zu kaufen."),
                new Zeile(HochwaldSatz.ABSAGE_GENUG, 1L,
                        Einsatz.von("hoechstzahl", 3L),
                        "&#d9564dDu hast schon 3 Sicherungen - gib erst eine auf (/hochwald aufgeben)."),
                new Zeile(HochwaldSatz.ABSAGE_STEUERSCHULD, 1L,
                        Einsatz.keine(),
                        "&#d9564dMit offener Steuerschuld kaufst du nichts Neues - erst /steuer bezahlen."),
                new Zeile(HochwaldSatz.ABSAGE_FREMDER_BAU, 1L,
                        Einsatz.keine(),
                        "&#d9564dIn diesem Feld steht noch, was ein anderer Spieler gebaut hat - das sicherst du nicht. Ist es dein Bau an der Feldkante, sichere das Feld, in dem er steht."),
                new Zeile(HochwaldSatz.ABSAGE_ZU_WENIG, 1L,
                        Einsatz.von("preis", "5.000 Mark"),
                        "&#d9564dEine Sicherung kostet &#c6a15b5.000 Mark&#d9564d - so viel hast du nicht."),
                new Zeile(HochwaldSatz.ABSAGE_UNGEWISS, 1L,
                        Einsatz.keine(),
                        "&#d9564dUnklar, ob der Kauf angekommen ist - vielleicht ist er gebucht. Sieh mit /hochwald nach, bevor du es noch einmal versuchst."),
                new Zeile(HochwaldSatz.ABSAGE_GESTOERT, 1L,
                        Einsatz.keine(),
                        "&#d9564dDie Sicherungen sind gerade nicht erreichbar - nichts gebucht. Versuche es gleich noch einmal."),
                new Zeile(HochwaldSatz.ABSAGE_FALSCHE_WELT, 1L,
                        Einsatz.keine(),
                        "&#d9564dSichern geht nur im Hochwald - durchs Forsttor in Altfurt."),
                new Zeile(HochwaldSatz.ABSAGE_KEINE_WELT, 1L,
                        Einsatz.keine(),
                        "&#d9564dAuf diesem Server gibt es keinen Hochwald."),
                new Zeile(HochwaldSatz.LISTE_KOPF, 1L,
                        Einsatz.von("anzahl", 2L).mit("preis", "5.000 Mark"),
                        "&#c6a15bDeine Hochwald-Sicherungen: 2 &#a5b4bf(eine weitere: &#c6a15b5.000 Mark&#a5b4bf)"),
                new Zeile(HochwaldSatz.LISTE_ZEILE, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1"),
                        "&#a5b4bf  Feld 32..63 / -32..-1"),
                new Zeile(HochwaldSatz.LISTE_LEER, 1L,
                        Einsatz.von("preis", "5.000 Mark"),
                        "&#a5b4bfDu hast im Hochwald nichts gesichert. Stell dich auf ein Feld und sichere es mit /hochwald sichern (&#c6a15b5.000 Mark&#a5b4bf)."),
                new Zeile(HochwaldSatz.AUFGEBEN_FRAGE, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1"),
                        "&#d9564dFeld 32..63 / -32..-1 aufgeben? Es gibt KEIN Geld zurueck, und danach darf hier jeder bauen. Bestaetigen: /hochwald aufgeben bestaetigen"),
                new Zeile(HochwaldSatz.AUFGEGEBEN, 1L,
                        Einsatz.von("feld", "32..63 / -32..-1"),
                        "&#73bf96Feld 32..63 / -32..-1 ist aufgegeben - hier ist wieder Freibau."),
                new Zeile(HochwaldSatz.AUFGEBEN_KEINE, 1L,
                        Einsatz.keine(),
                        "&#e3c57eHier liegt keine Sicherung."));
    }

    /** Der Pflanzenschutz [R49 Bahn E] - eigene Methode, tabelle() steht an der 64-KB-Grenze. */
    private static List<Zeile> tabelleE49() {
        return List.of(
                new Zeile(PflanzenschutzSatz.KOLBEN, 1L, Einsatz.keine(),
                        "&#d9564dKolben ernten in Freimarken nicht - dieser Kolben bleibt stehen. Geerntet wird von Hand."),
                new Zeile(PflanzenschutzSatz.WASSER, 1L, Einsatz.keine(),
                        "&#d9564dWasser erntet hier nicht - es macht vor dem Feld halt."),
                new Zeile(PflanzenschutzSatz.ZERFALL, 1L, Einsatz.keine(),
                        "&#d9564dWas ohne Spielerhand abbricht, gibt hier nichts her."),
                new Zeile(PflanzenschutzSatz.KAKTUS, 1L, Einsatz.keine(),
                        "&#d9564dKakteen wachsen nicht an Bloecke heran - eine Kaktusfarm bringt hier nichts."),
                new Zeile(PflanzenschutzSatz.SPENDER, 1L, Einsatz.keine(),
                        "&#d9564dSpender duengen nicht - das Knochenmehl bleibt drin. Duengen geht von Hand."),
                new Zeile(PflanzenschutzSatz.BIENENSTOCK, 1L, Einsatz.keine(),
                        "&#d9564dSpender ernten keinen Bienenstock - Schere und Flasche nimmst du selbst."),
                new Zeile(PflanzenschutzSatz.DORFBEWOHNER, 1L, Einsatz.keine(),
                        "&#d9564dDorfbewohner bestellen hier keine Felder - das ist Spielerarbeit."),
                new Zeile(PflanzenschutzSatz.FUCHS, 1L, Einsatz.keine(),
                        "&#d9564dFuechse pfluecken hier keine Beeren - Beerenernte ist Spielerarbeit."),
                new Zeile(PflanzenschutzSatz.SPENDERPFEIL, 1L, Einsatz.keine(),
                        "&#d9564dPfeile aus dem Spender knicken hier keinen Chorus - das ist Spielerarbeit."),
                new Zeile(PflanzenschutzSatz.SPRENGERNTE, 1L, Einsatz.keine(),
                        "&#d9564dWas eine Sprengung ohne Spieler trifft, gibt hier nichts her."),
                new Zeile(PflanzenschutzSatz.BAUHINWEIS, 1L, Einsatz.keine(),
                        "&#e3c57eGut zu wissen: Kolben, Wasser, Spender und Dorfbewohner ernten in Freimarken nichts. Ertrag und Lohn gibt es nur fuer die Ernte von Hand."));
    }

    @Test
    @DisplayName("11e49 - die Tafel E49 haelt elf Zeilen")
    void tabelleE49HatElfZeilen() {
        assertEquals(11, tabelleE49().size());
    }

    /** Der Wochenbeste Bezwinger [13.12.2026, B48] - eigene Methode. */
    private static List<Zeile> tabelleB48() {
        return List.of(
                new Zeile(GegnerSatz.WOCHENBESTER, 1L, Einsatz.von("name", "Anna").mit("siege", 7L),
                        "&#73bf96Bezwinger der Woche: &#edf1f3Anna&#6e7a82 - Siege ueber Minibosse: 7"),
                new Zeile(GegnerSatz.WOCHENBESTER_DU, 1L, Einsatz.von("siege", 7L).mit("betrag", "1.500 Mark"),
                        "&#73bf96Du warst der Bezwinger der Woche (Siege: 7): &#c6a15b1.500 Mark&#a5b4bf Den Titel legst du bei deiner Kosmetik an."));
    }

    /** Vanilla-Bosse und Drachenabend [13.12.2026, R49 Bahn F] - acht Saetze, alle SATZ. */
    private static List<Zeile> tabelleF49() {
        return List.of(
                new Zeile(GegnerSatz.VANILLA_OHNE_TOPF, 1L, Einsatz.von("name", "Der Waerter"),
                        "&#e3c57eDer Waerter kaempft - diesmal ohne Topf und ohne persoenliche Beute. Titel und Chronik zaehlen trotzdem."),
                new Zeile(GegnerSatz.VANILLA_WITHER_ORT, 1L, Einsatz.von("abstand", 128L),
                        "&#d9564dEin Wither erwacht nur im Nether, mindestens 128 Bloecke von der Ankunft - und nur von Hand gebaut."),
                new Zeile(GegnerSatz.VANILLA_WITHER_GRENZE, 1L, Einsatz.von("anzahl", 1L),
                        "&#d9564dDu hast schon 1 Wither in der Luft - mehr gibt es je Erbauer nicht. Erst nach dem Kampf."),
                new Zeile(GegnerSatz.VANILLA_WITHER_KRATER, 1L, Einsatz.von("erbauer", "Friedrich"),
                        "&#d9564dDer Wither reisst Krater - Friedrich steht im Blockbuch."),
                new Zeile(GegnerSatz.DRACHE_RITUAL, 1L, Einsatz.von("termin", "Samstag, 20:00"),
                        "&#d9564dDer Drache erwacht nur am Drachenabend - naechster Termin Samstag, 20:00."),
                new Zeile(GegnerSatz.DRACHE_VORLAUF, 1L, Einsatz.von("minuten", 10L),
                        "&#e3c57eIn 10 Minuten beginnt der Drachenabend - der Enderdrache erwacht im Ende."),
                new Zeile(GegnerSatz.DRACHE_ERWACHT, 1L, Einsatz.keine(),
                        "&#73bf96Der Drachenabend beginnt - der Enderdrache erwacht!"),
                new Zeile(GegnerSatz.DRACHE_WARTET, 1L, Einsatz.keine(),
                        "&#e3c57eDer Drachenabend beginnt - der Drache wartet schon im Ende."));
    }

    @Test
    @DisplayName("11f49 - die Tafel F49 haelt acht Zeilen")
    void tabelleF49HatAchtZeilen() {
        assertEquals(8, tabelleF49().size());
    }

    /**
     * [R49b F49b] Der Rand des Drachenabends - Erstdrache, Ei, Explosion, /termine und die
     * Seite der Drachenwartin: vierzehn Saetze, alle SATZ.
     */
    private static List<Zeile> tabelleF49b() {
        return List.of(
                new Zeile(GegnerSatz.DRACHE_ERSTDRACHE, 1L, Einsatz.keine(),
                        "&#e3c57eDer Drachenabend beginnt - der erste Enderdrache lebt noch und wartet im Ende. Wer ihn heute besiegt, teilt den Topf."),
                new Zeile(GegnerSatz.DRACHE_EI, 1L, Einsatz.keine(),
                        "&#73bf96Das Drachenei des ersten Sieges gehoert dir - im Inventar oder im Abholfach."),
                new Zeile(GegnerSatz.DRACHE_EXPLOSION, 1L, Einsatz.keine(),
                        "&#d9564dBetten, Seelenanker und eigene Endkristalle schaden dem Drachen hier nicht - nur Waffen und die Heilkristalle der Saeulen."),
                new Zeile(GegnerSatz.DRACHE_TERMINE, 1L, Einsatz.von("termin", "Samstag, 19.12., 20:00"),
                        "&#edf1f3Drachenabend&#a5b4bf - Samstag, 19.12., 20:00, im Ende. Jede Woche, ohne Anmeldung."),
                new Zeile(GegnerSatz.DRACHE_MENUE_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bDrachenabend"),
                new Zeile(GegnerSatz.DRACHE_MENUE_KNOPF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDrachenabend"),
                new Zeile(GegnerSatz.DRACHE_MENUE_KNOPF_ERKLAERUNG, 1L, Einsatz.von("termin", "Samstag, 19.12., 20:00"),
                        "&#6e7a82Naechster Termin: Samstag, 19.12., 20:00. Topf und Regeln."),
                new Zeile(GegnerSatz.DRACHE_MENUE_TERMIN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bNaechster Drachenabend"),
                new Zeile(GegnerSatz.DRACHE_MENUE_TERMIN_ERKLAERUNG, 1L, Einsatz.von("termin", "Samstag, 19.12., 20:00").mit("minuten", 60L),
                        "&#a5b4bfSamstag, 19.12., 20:00 im Ende, 60 Minuten lang. Ein Endkristall am Portal weckt den Drachen nicht - das tut der Abend."),
                new Zeile(GegnerSatz.DRACHE_MENUE_LAEUFT_ERKLAERUNG, 1L, Einsatz.von("bis", "21:00"),
                        "&#a5b4bfDer Drachenabend laeuft - bis 21:00. Geh ins Ende!"),
                new Zeile(GegnerSatz.DRACHE_MENUE_TOPF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDer Topf"),
                new Zeile(GegnerSatz.DRACHE_MENUE_TOPF_ERKLAERUNG, 1L, Einsatz.von("topf", "1.300 Mark").mit("mindest", 70L),
                        "&#a5b4bf1.300 Mark fuer den Sieg am Abend, geteilt nach Anteil - mindestens 70 % des Schadens von Spielern. Ein zerstoerter Heilkristall der Saeulen zaehlt als Beitrag. Ausserhalb des Abends bleibt der Drache Vanilla, ohne Topf."),
                new Zeile(GegnerSatz.DRACHE_MENUE_REGEL_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bRegeln"),
                new Zeile(GegnerSatz.DRACHE_MENUE_REGEL_ERKLAERUNG, 1L, Einsatz.von("netz", 5L),
                        "&#a5b4bfBetten und Seelenanker zaehlen nie als Spielerschaden, ein Endkristall fuer den, der ihn zuendet. Wer in die Leere faellt, landet hoechstens 5 Mal am Portal."));
    }

    @Test
    @DisplayName("11f49b - die Tafel F49b haelt vierzehn Zeilen")
    void tabelleF49bHatVierzehnZeilen() {
        assertEquals(14, tabelleF49b().size());
    }

    /** Der Farmschutz-Kern [13.12.2026, R49 Bahn C] - fuenf Saetze, alle SATZ. */
    private static List<Zeile> tabelleC49() {
        return List.of(
                new Zeile(FarmschutzSatz.KEIN_ERTRAG, 1L,
                        Einsatz.von("anteil", 5L).mit("mindest", 50L),
                        "&#d9564dKein Ertrag: Nur was du selbst erlegst, bringt Beute, Erfahrung und Lohn. Dein Anteil: 5 % (noetig 50 %)."),
                new Zeile(FarmschutzSatz.KEIN_ERTRAG_UMGEBUNG, 1L, Einsatz.keine(),
                        "&#e3c57eHier faellt keine Beute - Wesen, die kein Spieler erlegt, geben auf Freimarken nichts."),
                new Zeile(FarmschutzSatz.SPAWNER_ERTRAG, 1L, Einsatz.keine(),
                        "&#e3c57eWesen aus einem Spawner geben hier keinen Ertrag - Farmen sind auf Freimarken nicht moeglich."),
                new Zeile(FarmschutzSatz.HERKUNFT, 1L, Einsatz.von("bloecke", 48L),
                        "&#e3c57eKein Ertrag: Dieses Wesen fiel mehr als 48 Bloecke von seinem Ursprung - Fangfarmen sind auf Freimarken nicht moeglich."),
                new Zeile(FarmschutzSatz.DICHTE, 1L, Einsatz.von("art", "zombie"),
                        "&#e3c57eHier ruht der Ertrag - zu viele Wesen der Art zombie an einem Ort. Jage woanders."));
    }

    /** Die Ueberfaelle [13.12.2026, R49 Bahn G] - eigene Tafel. */
    private static List<Zeile> tabelleG49() {
        return List.of(
                new Zeile(UeberfallSatz.ABGEWIESEN_WELT, 1L, Einsatz.von("welt", "Markstadt"),
                        "&#d9564dHier gibt es keinen Ueberfall - in Markstadt sind Ueberfaelle nicht erlaubt."),
                new Zeile(UeberfallSatz.ABGEWIESEN_BESITZ, 1L, Einsatz.von("umkreis", 112L),
                        "&#d9564dHier gibt es keinen Ueberfall - im Umkreis von 112 Bloecken liegt fremder Besitz."),
                new Zeile(UeberfallSatz.ABGEWIESEN_ZAHL, 1L, Einsatz.von("zahl", 3L),
                        "&#d9564dGerade gibt es keinen weiteren Ueberfall - es laufen schon 3. Versuche es spaeter."),
                new Zeile(UeberfallSatz.ABGEWIESEN_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dGerade gibt es keinen Ueberfall - die Pruefung ist gestoert."),
                new Zeile(UeberfallSatz.FLASCHE, 1L, Einsatz.von("stufe", 3L),
                        "&#73bf96Deine Unheilvolle Flasche (Stufe 3) ist zurueck."),
                new Zeile(UeberfallSatz.FACH, 1L, Einsatz.keine(),
                        "&#e3c57eDein Inventar ist voll - der Rest liegt in deinem Abholfach."),
                new Zeile(UeberfallSatz.BODEN, 1L, Einsatz.keine(),
                        "&#e3c57eDein Inventar ist voll - ein Teil liegt zu deinen Fuessen."),
                new Zeile(UeberfallSatz.BEGINN, 1L, Einsatz.von("x", "812").mit("z", "-340").mit("welt", "Kornmark").mit("wellen", 5L),
                        "&#d9564dUeberfall auf das Dorf bei 812 / -340 (Kornmark)! 5 Wellen."),
                new Zeile(UeberfallSatz.WELLE, 1L, Einsatz.von("welle", 2L).mit("wellen", 5L),
                        "&#d9564dWelle 2 von 5 greift an."),
                new Zeile(UeberfallSatz.SIEG, 1L, Einsatz.von("anteil", 34L),
                        "&#73bf96Das Dorf ist gerettet!&#a5b4bf Dein Anteil: 34 %."),
                new Zeile(UeberfallSatz.SIEG_OHNE_PLATZ, 1L, Einsatz.von("anteil", 34L),
                        "&#73bf96Das Dorf ist gerettet!&#a5b4bf Dein Anteil: 34 %. Persoenliche Beute gibt es in dieser Welt erst spaeter wieder - fuer den Titel zaehlt der Sieg."),
                new Zeile(UeberfallSatz.VERFALLEN, 1L, Einsatz.von("anteil", 60L).mit("mindest", 70L),
                        "&#d9564dDas Dorf ist gerettet - aber nur 60 % des Schadens kam von Spielern (noetig 70 %). Der Sieg zaehlt nicht fuer Titel und Beute."),
                new Zeile(UeberfallSatz.OHNE_WERTUNG, 1L, Einsatz.keine(),
                        "&#e3c57eDas Dorf ist gerettet - dieser Ueberfall wurde unterwegs unterbrochen (etwa durch einen Neustart) und zaehlt nicht fuer Titel und Beute."),
                new Zeile(UeberfallSatz.NIEDERLAGE, 1L, Einsatz.keine(),
                        "&#d9564dDas Dorf ist gefallen."),
                new Zeile(UeberfallSatz.ABGEZOGEN, 1L, Einsatz.keine(),
                        "&#e3c57eDie Angreifer sind abgezogen - der Ueberfall ist vorbei."),
                new Zeile(UeberfallSatz.TITEL_NEU, 1L, Einsatz.von("siege", 1L),
                        "&#73bf96Ein neuer Titel ist dein!&#a5b4bf Abgewehrte Ueberfaelle: 1. Anlegen kannst du ihn bei deiner Kosmetik."),
                new Zeile(UeberfallSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Ueberfaelle"),
                new Zeile(UeberfallSatz.MENUE_KNOPF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bUeberfaelle"),
                new Zeile(UeberfallSatz.MENUE_KNOPF_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfWo sie erlaubt sind und ob die Beute bereit ist. Klick: ansehen"),
                new Zeile(UeberfallSatz.MENUE_WELT_NAME, 1L, Einsatz.von("welt", "Kornmark"),
                        "&#c6a15bKornmark"),
                new Zeile(UeberfallSatz.MENUE_WELT_BEREIT, 1L, Einsatz.keine(),
                        "&#a5b4bfPersoenliche Beute bereit."),
                new Zeile(UeberfallSatz.MENUE_WELT_RUHT, 1L, Einsatz.keine(),
                        "&#a5b4bfDie persoenliche Beute ruht noch - fuer den Titel zaehlt jeder Sieg."),
                new Zeile(UeberfallSatz.MENUE_WELT_BELEGT, 1L, Einsatz.keine(),
                        "&#a5b4bfHier laeuft gerade ein Ueberfall."),
                new Zeile(UeberfallSatz.MENUE_REGEL_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bSo beginnt ein Ueberfall"),
                new Zeile(UeberfallSatz.MENUE_REGEL_ERKLAERUNG, 1L, Einsatz.von("umkreis", 112L).mit("hoechstens", 3L).mit("laufen", 1L).mit("mindest", 70L),
                        "&#a5b4bfUnheilvolle Flasche trinken, ein Dorf betreten. Kein fremder Besitz im Umkreis von 112 Bloecken, hoechstens 3 zugleich (jetzt 1), mindestens 70 % des Schadens von Spielern."),
                new Zeile(UeberfallSatz.MENUE_ZURUECK_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bZurueck"),
                new Zeile(UeberfallSatz.MENUE_ZURUECK_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfZur Startseite"));
    }

    /** Der Rand der Vanilla-Bosse [14.12.2026, R49b Bahn F49c] - drei Saetze, alle SATZ. */
    private static List<Zeile> tabelleF49c() {
        return List.of(
                new Zeile(GegnerSatz.VANILLA_WITHER_ORT_FREI, 1L, Einsatz.keine(),
                        "&#d9564dEin Wither erwacht nur im Nether - und nur von Hand gebaut."),
                new Zeile(GegnerSatz.VANILLA_WITHER_GRENZE_WELT, 1L, Einsatz.von("anzahl", 2L),
                        "&#d9564dHier fliegen schon 2 Wither - mehr erlaubt diese Welt nicht. Erst nach dem Kampf."),
                new Zeile(GegnerSatz.PHASE, 1L, Einsatz.von("name", "Wither")
                        .mit("text", "Der Wither legt seine Panzerung an - Pfeile prallen ab!"),
                        "&#d9564dWither: Der Wither legt seine Panzerung an - Pfeile prallen ab!"));
    }

    @Test
    @DisplayName("11f49c - die Tafel F49c haelt drei Zeilen")
    void tabelleF49cHatDreiZeilen() {
        assertEquals(3, tabelleF49c().size());
    }

    /** Dorfretter-Stand und /ueberfall im Chat [R49b G49b] - eigene Tafel. */
    private static List<Zeile> tabelleG49b() {
        return List.of(
                new Zeile(UeberfallSatz.MENUE_STAND_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDein Dorfretter-Stand"),
                new Zeile(UeberfallSatz.MENUE_STAND_LIEST, 1L, Einsatz.keine(),
                        "&#a5b4bfDein Stand wird gelesen - oeffne die Seite gleich noch einmal."),
                new Zeile(UeberfallSatz.MENUE_STAND_NAECHSTE, 1L, Einsatz.von("siege", 2L).mit("ab", 3L).mit("noch", 1L),
                        "&#a5b4bfAbgewehrte Ueberfaelle: 2. Die naechste Titelstufe gibt es bei 3 - noch 1."),
                new Zeile(UeberfallSatz.MENUE_STAND_HOECHSTE, 1L, Einsatz.von("siege", 3L),
                        "&#a5b4bfAbgewehrte Ueberfaelle: 3. Du hast die hoechste Titelstufe."),
                new Zeile(UeberfallSatz.CHAT_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bUeberfaelle&#a5b4bf - dieselbe Seite wie beim Jaeger im Forsttor."),
                new Zeile(UeberfallSatz.CHAT_WELT_BEREIT, 1L, Einsatz.von("welt", "Kornmark"),
                        "&#a5b4bfKornmark: persoenliche Beute bereit."),
                new Zeile(UeberfallSatz.CHAT_WELT_RUHT, 1L, Einsatz.von("welt", "Kornmark"),
                        "&#a5b4bfKornmark: die persoenliche Beute ruht - fuer den Titel zaehlt jeder Sieg."),
                new Zeile(UeberfallSatz.CHAT_WELT_BELEGT, 1L, Einsatz.von("welt", "Kornmark"),
                        "&#a5b4bfKornmark: hier laeuft gerade ein Ueberfall."),
                new Zeile(UeberfallSatz.CHAT_REGEL, 1L, Einsatz.von("umkreis", 112L).mit("hoechstens", 3L).mit("laufen", 1L).mit("mindest", 70L),
                        "&#a5b4bfUnheilvolle Flasche trinken, ein Dorf betreten. Kein fremder Besitz im Umkreis von 112 Bloecken, hoechstens 3 zugleich (jetzt 1), mindestens 70 % des Schadens von Spielern."),
                new Zeile(UeberfallSatz.CHAT_STAND_NAECHSTE, 1L, Einsatz.von("siege", 2L).mit("ab", 3L).mit("noch", 1L),
                        "&#a5b4bfDein Dorfretter-Stand: 2 abgewehrt, die naechste Titelstufe bei 3 (noch 1)."),
                new Zeile(UeberfallSatz.CHAT_STAND_HOECHSTE, 1L, Einsatz.von("siege", 3L),
                        "&#a5b4bfDein Dorfretter-Stand: 3 abgewehrt - hoechste Titelstufe."),
                new Zeile(UeberfallSatz.CHAT_STAND_STOERUNG, 1L, Einsatz.keine(),
                        "&#d9564dDein Dorfretter-Stand liess sich gerade nicht lesen."),
                new Zeile(UeberfallSatz.CHAT_LEER, 1L, Einsatz.keine(),
                        "&#e3c57eZurzeit sind in keiner Welt Ueberfaelle erlaubt."));
    }

    /** [R50 A50] Hoechstdauer, leere Titelleiter, /ueberfall ohne Wache - eigene Tafel. */
    private static List<Zeile> tabelleA50() {
        return List.of(
                new Zeile(UeberfallSatz.VERFALLEN_ZEIT, 1L, Einsatz.von("minuten", 60L),
                        "&#d9564dDas Dorf ist gerettet - aber der Ueberfall dauerte laenger als 60 Minuten. Der Sieg zaehlt nicht fuer Titel und Beute."),
                new Zeile(UeberfallSatz.MENUE_STAND_OHNE, 1L, Einsatz.von("siege", 0L),
                        "&#a5b4bfAbgewehrte Ueberfaelle: 0. Fuer Ueberfaelle gibt es keine Titelstufen."),
                new Zeile(UeberfallSatz.CHAT_STAND_OHNE, 1L, Einsatz.von("siege", 0L),
                        "&#a5b4bfDein Dorfretter-Stand: 0 abgewehrt - fuer Ueberfaelle gibt es keine Titelstufen."),
                new Zeile(UeberfallSatz.CHAT_AUS, 1L, Einsatz.keine(),
                        "&#e3c57eUeberfaelle sind auf diesem Server aus."));
    }

    @Test
    @DisplayName("11a50 - die Tafel A50 haelt vier Zeilen")
    void tabelleA50HatVierZeilen() {
        assertEquals(4, tabelleA50().size());
    }

    /** Orts-Menues Lotterie und Angelwettbewerb [R50 F50] - eigene Tafel. */
    private static List<Zeile> tabelleF50() {
        return List.of(
                new Zeile(LotterieSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Die Lotterie"),
                new Zeile(LotterieSatz.MENUE_KNOPF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bLotterie"),
                new Zeile(LotterieSatz.MENUE_KNOPF_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDas erste Los am Tag ist gratis. Klick: ansehen"),
                new Zeile(LotterieSatz.MENUE_LOS_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDein naechstes Los"),
                new Zeile(LotterieSatz.MENUE_LOS_GRATIS, 1L, Einsatz.von("gezogen", 0L).mit("hoechste", 20L),
                        "&#a5b4bfDein naechstes Los ist gratis. Heute gezogen: 0 von 20."),
                new Zeile(LotterieSatz.MENUE_LOS_PREIS, 1L, Einsatz.von("preis", "500 Mark").mit("gezogen", 1L).mit("hoechste", 20L),
                        "&#a5b4bfDein naechstes Los kostet 500 Mark. Heute gezogen: 1 von 20."),
                new Zeile(LotterieSatz.MENUE_LOS_GENUG, 1L, Einsatz.von("hoechste", 20L),
                        "&#a5b4bfDu hast heute alle 20 Lose gezogen - morgen ist wieder eines gratis."),
                new Zeile(LotterieSatz.MENUE_LOS_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfIn Altfurt wird gerade nicht gezogen."),
                new Zeile(LotterieSatz.MENUE_LOS_STOERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDie Lotterie antwortet gerade nicht - versuch es gleich noch einmal."),
                new Zeile(LotterieSatz.MENUE_GEWINNE_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDas gibt es zu gewinnen"),
                new Zeile(LotterieSatz.MENUE_GEWINNE_ERKLAERUNG, 1L, Einsatz.von("liste", "700 Mark, 4 x Schoener Stein"),
                        "&#a5b4bf700 Mark, 4 x Schoener Stein"),
                new Zeile(LotterieSatz.MENUE_ZIEHEN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bLos ziehen"),
                new Zeile(LotterieSatz.MENUE_ZIEHEN_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: ein Los ziehen. Der Preis steht links - es gilt derselbe Weg wie bei /lotterie ziehen."),
                new Zeile(WettbewerbSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Der Angelwettbewerb"),
                new Zeile(WettbewerbSatz.MENUE_STOERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDer Wettbewerb antwortet gerade nicht - versuch es gleich noch einmal."),
                new Zeile(WettbewerbSatz.MENUE_FENSTER_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDas Fenster heute"),
                new Zeile(WettbewerbSatz.MENUE_FENSTER_OFFEN, 1L, Einsatz.von("bis", "19:00"),
                        "&#a5b4bfDer Wettbewerb laeuft bis 19:00."),
                new Zeile(WettbewerbSatz.MENUE_FENSTER_GESCHLOSSEN, 1L, Einsatz.von("beginn", "18:00"),
                        "&#a5b4bfGerade laeuft keiner. Der naechste beginnt um 18:00."),
                new Zeile(WettbewerbSatz.MENUE_FENSTER_AUS, 1L, Einsatz.keine(),
                        "&#a5b4bfIn Altfurt wird gerade nicht gewertet."),
                new Zeile(WettbewerbSatz.MENUE_TOPF_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bStartgeld und Topf"),
                new Zeile(WettbewerbSatz.MENUE_TOPF_ERKLAERUNG, 1L, Einsatz.von("startgeld", "250 Mark").mit("topf", "500 Mark").mit("teilnehmer", 2L),
                        "&#a5b4bfStartgeld 250 Mark. Im Topf liegen 500 Mark, dabei sind 2."),
                new Zeile(WettbewerbSatz.MENUE_ANMELDEN_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bAnmelden"),
                new Zeile(WettbewerbSatz.MENUE_ANMELDEN_ERKLAERUNG, 1L, Einsatz.von("startgeld", "250 Mark"),
                        "&#a5b4bfKlick: mitmachen und 250 Mark Startgeld zahlen."),
                new Zeile(WettbewerbSatz.MENUE_DABEI_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDu bist dabei"),
                new Zeile(WettbewerbSatz.MENUE_DABEI_ERKLAERUNG, 1L, Einsatz.von("punkte", 100L).mit("platz", 1L),
                        "&#a5b4bfPlatz 1, Punkte: 100."),
                new Zeile(WettbewerbSatz.MENUE_RANG_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bDie Rangliste"),
                new Zeile(WettbewerbSatz.MENUE_RANG_ERKLAERUNG, 1L, Einsatz.von("liste", "1. Anna (100), 2. Bert (0)"),
                        "&#a5b4bf1. Anna (100), 2. Bert (0)"),
                new Zeile(WettbewerbSatz.MENUE_RANG_LEER, 1L, Einsatz.keine(),
                        "&#a5b4bfNoch ist niemand dabei."));
    }

    @Test
    @DisplayName("11f50 - die Tafel F50 haelt 28 Zeilen")
    void tabelleF50HatAlleZeilen() {
        assertEquals(28, tabelleF50().size());
    }

    @Test
    @DisplayName("11g49b - die Tafel G49b haelt 13 Zeilen")
    void tabelleG49bHatAlleZeilen() {
        assertEquals(13, tabelleG49b().size());
    }

    /** Drachenabend nach dem Sieg [R50 B50] - eigene Tafel. */
    private static List<Zeile> tabelleB50() {
        return List.of(
                new Zeile(GegnerSatz.DRACHE_TERMINE_BESIEGT, 1L, Einsatz.von("termin", "Samstag, 26.12., 20:00"),
                        "&#edf1f3Drachenabend&#a5b4bf - heute schon besiegt. Naechster Drachenabend Samstag, 26.12., 20:00, im Ende."),
                new Zeile(GegnerSatz.DRACHE_MENUE_BESIEGT_ERKLAERUNG, 1L, Einsatz.von("termin", "Samstag, 26.12., 20:00"),
                        "&#a5b4bfHeute schon besiegt - der Topf ist vergeben. Naechster Drachenabend Samstag, 26.12., 20:00."));
    }

    @Test
    @DisplayName("11b50 - die Tafel B50 haelt zwei Zeilen")
    void tabelleB50HatZweiZeilen() {
        assertEquals(2, tabelleB50().size());
    }

    /** Drachenabend nach dem verfallenen Sieg [R52 B52] - eigene Tafel. */
    private static List<Zeile> tabelleB52() {
        return List.of(
                new Zeile(GegnerSatz.DRACHE_TERMINE_VORBEI, 1L, Einsatz.von("termin", "Samstag, 26.12., 20:00"),
                        "&#edf1f3Drachenabend&#a5b4bf - heute vorbei: der Drache ist gefallen, der Topf verfallen. Naechster Drachenabend Samstag, 26.12., 20:00, im Ende."),
                new Zeile(GegnerSatz.DRACHE_MENUE_VORBEI_ERKLAERUNG, 1L, Einsatz.von("termin", "Samstag, 26.12., 20:00"),
                        "&#a5b4bfHeute vorbei - der Drache ist gefallen, der Topf verfallen (unter dem Mindestanteil). Naechster Drachenabend Samstag, 26.12., 20:00."));
    }

    @Test
    @DisplayName("11b52 - die Tafel B52 haelt zwei Zeilen")
    void tabelleB52HatZweiZeilen() {
        assertEquals(2, tabelleB52().size());
    }

    /**
     * Das Stallpferd reist mit [R53] - eigene Tafel. {welt} ist die ZIELWELT mit ihrem
     * Anzeigenamen (nicht das Reiseziel, das bei /tpaccept ein Spielername ist).
     */
    private static List<Zeile> tabelleR53() {
        return List.of(
                new Zeile(ReiseSatz.PFERD_KOMMT_MIT, 1L, Einsatz.keine(),
                        "&#a5b4bfDein Pferd kommt mit."),
                new Zeile(ReiseSatz.PFERD_BLEIBT_IM_STALL, 1L, Einsatz.von("welt", "Hochwald"),
                        "&#e3c57eDein Pferd bleibt im Stall - in Hochwald kannst du es nicht rufen."),
                new Zeile(ReiseSatz.PFERD_IM_STALL, 1L, Einsatz.keine(),
                        "&#e3c57eDein Pferd ist im Stall - rufe es mit /pferd rufen."));
    }

    @Test
    @DisplayName("11r53 - die Tafel R53 haelt drei Zeilen")
    void tabelleR53HatDreiZeilen() {
        assertEquals(3, tabelleR53().size());
    }

    /**
     * Die Auskunft im Chat [19.12.2026, R56 J56] - eigene Tafel. {text} in ki.antwort.text
     * ist die Modellantwort: Sie bleibt Text, ein Tag darin wirkt nicht.
     */
    private static List<Zeile> tabelleJ56() {
        return List.of(
                new Zeile(KiSatz.GESCHLOSSEN, 1L, Einsatz.keine(),
                        "&#e3c57eDie Auskunft ist gerade geschlossen."),
                new Zeile(KiSatz.BENUTZUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfFrag die Auskunft: &#edf1f3/frage <deine Frage>&#a5b4bf - zu Regeln, Befehlen, Orten und Wirtschaft."),
                new Zeile(KiSatz.ZU_LANG, 1L, Einsatz.von("laenge", 200L),
                        "&#d9564dBitte kuerzer fragen - hoechstens 200 Zeichen."),
                new Zeile(KiSatz.ABKLINGZEIT, 0L, Einsatz.von("sekunden", 0L),
                        "&#e3c57eEinen Moment - deine naechste Frage geht in 0 Sekunden."),
                new Zeile(KiSatz.ABKLINGZEIT, 1L, Einsatz.von("sekunden", 1L),
                        "&#e3c57eEinen Moment - deine naechste Frage geht in 1 Sekunde."),
                new Zeile(KiSatz.ABKLINGZEIT, 2L, Einsatz.von("sekunden", 20L),
                        "&#e3c57eEinen Moment - deine naechste Frage geht in 20 Sekunden."),
                new Zeile(KiSatz.TAGESGRENZE, 1L, Einsatz.von("grenze", 20L),
                        "&#e3c57eDu hast heute schon 20 Fragen gestellt (Seite und Chat zusammen). Morgen geht es weiter - bis dahin helfen /hilfe und das Wiki."),
                new Zeile(KiSatz.UNTERWEGS, 1L, Einsatz.von("nr", 3L).mit("grenze", 20L),
                        "&#73bf96Deine Frage ist unterwegs - Frage 3 von 20 heute."),
                new Zeile(KiSatz.HINWEIS, 1L, Einsatz.keine(),
                        "&#c6a15bDie Auskunft ist eine KI.\n&#a5b4bfNur der Text deiner Frage geht an Anthropic in den USA - ohne deinen Namen und ohne Daten ueber dich. Schreib bitte keine persoenlichen Angaben in die Frage."),
                new Zeile(KiSatz.HINWEIS_DATENSCHUTZ, 1L, Einsatz.von("adresse", "https://die-freimarken.mc.friedrich-dietrich.de/datenschutz/spielserver"),
                        "&#a5b4bfMehr dazu in der Datenschutzerklaerung: &#edf1f3https://die-freimarken.mc.friedrich-dietrich.de/datenschutz/spielserver"),
                new Zeile(KiSatz.HINWEIS_VERSTANDEN, 1L, Einsatz.keine(),
                        "&#73bf96[Verstanden]&#6e7a82 - danach stell deine Frage noch einmal."),
                new Zeile(KiSatz.KLICK_VERSTANDEN, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: Hinweis bestaetigen (/frage ok)"),
                new Zeile(KiSatz.BESTAETIGT, 1L, Einsatz.keine(),
                        "&#73bf96Danke. Jetzt kannst du fragen: /frage <deine Frage>"),
                new Zeile(KiSatz.ANTWORT, 1L, Einsatz.von("text", "Mit /parzelle nehmen <red>rot</red>."),
                        "&#e3c57e[Auskunft] &#a5b4bfMit /parzelle nehmen <red>rot</red>."),
                new Zeile(KiSatz.WIKI, 1L, Einsatz.von("seite", "grundstuecke"),
                        "&#a5b4bfMehr im Wiki: &#edf1f3grundstuecke"),
                new Zeile(KiSatz.FUSS, 1L, Einsatz.keine(),
                        "&#6e7a82KI-Antwort, ohne Gewaehr"),
                new Zeile(KiSatz.FEST_FREMD, 1L, Einsatz.keine(),
                        "&#e3c57e[Auskunft] &#a5b4bfIch beantworte nur Fragen zum Freimarkenbund: Regeln, Befehle, Orte, Wirtschaft."),
                new Zeile(KiSatz.FEST_ABGELEHNT, 1L, Einsatz.keine(),
                        "&#e3c57e[Auskunft] &#a5b4bfDazu kann ich nichts sagen."),
                new Zeile(KiSatz.FEST_ALLE_GRENZE, 1L, Einsatz.keine(),
                        "&#e3c57e[Auskunft] &#a5b4bfHeute sind schon sehr viele Fragen gestellt worden. Morgen geht es weiter - bis dahin helfen /hilfe und das Wiki."),
                new Zeile(KiSatz.FEST_PAUSE, 1L, Einsatz.keine(),
                        "&#e3c57e[Auskunft] &#a5b4bfDie Auskunft macht fuer diesen Monat Pause. /hilfe und das Wiki helfen weiter."),
                new Zeile(KiSatz.FEST_ZU_LANG, 1L, Einsatz.keine(),
                        "&#e3c57e[Auskunft] &#a5b4bfDie Antwort wurde zu lang - frag bitte genauer."),
                new Zeile(KiSatz.FEST_STOERUNG, 1L, Einsatz.keine(),
                        "&#e3c57e[Auskunft] &#a5b4bfGerade keine Antwort moeglich - versuch es spaeter. Die Frage zaehlt nicht."));
    }

    @Test
    @DisplayName("11j56 - die Tafel J56 haelt 22 Zeilen")
    void tabelleJ56HatAlleZeilen() {
        assertEquals(22, tabelleJ56().size());
    }

    /** /bugreport [27.12.2026]: Text des Spielers und Antwort des Teams bleiben Text. */
    private static List<Zeile> tabelleFehlerberichte() {
        return List.of(
                new Zeile(FehlerSatz.ANGELEGT, 1L, Einsatz.von("nummer", 7L),
                        "&#73bf96Danke! Dein Fehlerbericht hat die Nummer 7. &#6e7a82Du bekommst Bescheid, sobald er bearbeitet ist."),
                new Zeile(FehlerSatz.HILFE, 1L, Einsatz.keine(),
                        "&#e3c57eFehler gefunden? Schreib /bugreport und dahinter, was passiert ist. &#6e7a82Ort und Uhrzeit kommen von selbst dazu."),
                new Zeile(FehlerSatz.ABKLINGZEIT, 1L, Einsatz.von("sekunden", 1L),
                        "&#e3c57eNoch 1 Sekunde, dann kannst du den naechsten Fehler melden."),
                new Zeile(FehlerSatz.ABKLINGZEIT, 2L, Einsatz.von("sekunden", 2L),
                        "&#e3c57eNoch 2 Sekunden, dann kannst du den naechsten Fehler melden."),
                new Zeile(FehlerSatz.ABKLINGZEIT, 0L, Einsatz.von("sekunden", 0L),
                        "&#e3c57eNoch 0 Sekunden, dann kannst du den naechsten Fehler melden."),
                new Zeile(FehlerSatz.ZU_VIELE_OFFENE, 1L, Einsatz.von("grenze", 1L),
                        "&#e3c57eDu hast schon 1 offenen Fehlerbericht. Sobald er bearbeitet ist, kannst du den naechsten schreiben."),
                new Zeile(FehlerSatz.ZU_VIELE_OFFENE, 2L, Einsatz.von("grenze", 2L),
                        "&#e3c57eDu hast schon 2 offene Fehlerberichte. Sobald einer bearbeitet ist, kannst du den naechsten schreiben."),
                new Zeile(FehlerSatz.ZU_VIELE_OFFENE, 0L, Einsatz.von("grenze", 0L),
                        "&#e3c57eDu hast schon 0 offene Fehlerberichte. Sobald einer bearbeitet ist, kannst du den naechsten schreiben."),
                new Zeile(FehlerSatz.TEXT_UNBRAUCHBAR, 1L, Einsatz.von("mindestens", 10L).mit("hoechstens", 256L),
                        "&#d9564dBeschreib den Fehler in gewoehnlichen Worten, mit 10 bis 256 Zeichen."),
                new Zeile(FehlerSatz.NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dFehler meldet ein Spieler - der Bericht haelt den Ort fest, und die Konsole steht nirgends."),
                new Zeile(FehlerSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDie Fehlerberichte antworten gerade nicht - versuch es spaeter noch einmal."),
                new Zeile(FehlerSatz.ANSAGE, 1L, Einsatz.von("nummer", 7L).mit("melder", "Anna").mit("text", "Tor <red>klemmt"),
                        "&#e3c57eFehlerbericht 7 von Anna: &#a5b4bfTor <red>klemmt&#e3c57e &#6e7a82- im Manager unter Fehlerberichte"),
                new Zeile(FehlerSatz.LISTE_KOPF, 1L, Einsatz.keine(),
                        "&#c6a15bDeine letzten Berichte:"),
                new Zeile(FehlerSatz.LISTE_ZEILE, 1L, Einsatz.von("nummer", 7L).mit("stand", "in Arbeit").mit("text", "Tor <red>klemmt"),
                        "&#a5b4bf  7 - in Arbeit: &#6e7a82Tor <red>klemmt"),
                new Zeile(FehlerSatz.NEU_IN_ARBEIT, 1L, Einsatz.von("nummer", 7L),
                        "&#e3c57eNeues zu deinem Fehlerbericht 7:"),
                new Zeile(FehlerSatz.NEU_BEHOBEN, 1L, Einsatz.von("nummer", 7L),
                        "&#73bf96Dein Fehlerbericht 7 ist behoben. Danke fuers Melden!"),
                new Zeile(FehlerSatz.NEU_KEIN_FEHLER, 1L, Einsatz.von("nummer", 7L),
                        "&#e3c57eDein Fehlerbericht 7 ist geprueft: Das ist kein Fehler."),
                new Zeile(FehlerSatz.NEU_ANTWORT, 1L, Einsatz.von("antwort", "Tor <red>neu"),
                        "&#a5b4bf  Tor <red>neu"));
    }

    @Test
    @DisplayName("11fb - die Tafel zu /bugreport haelt 18 Zeilen")
    void tabelleFehlerberichteHatAlleZeilen() {
        assertEquals(18, tabelleFehlerberichte().size());
    }

    /** Die Nachricht zum Shop-Kauf [24.12.2026]: Werte des Kaeufers bleiben Text. */
    private static List<Zeile> tabelleGeschenk() {
        return List.of(
                new Zeile(GeschenkSatz.KAUF, 1L, Einsatz.von("was", "55 Goldmark"),
                        "&#73bf96Dein Kauf ist freigeschaltet: &#edf1f355 Goldmark&#73bf96."),
                new Zeile(GeschenkSatz.VON, 1L, Einsatz.von("von", "Bert").mit("was", "55 Goldmark"),
                        "&#edf1f3Bert&#73bf96 schenkt dir &#edf1f355 Goldmark&#73bf96."),
                new Zeile(GeschenkSatz.GAST, 1L, Einsatz.von("von", "Bert").mit("was", "55 Goldmark"),
                        "&#edf1f3Bert&#e3c57e (Gast der Spielerseite)&#73bf96 schenkt dir &#edf1f355 Goldmark&#73bf96."),
                new Zeile(GeschenkSatz.ANONYM, 1L, Einsatz.von("was", "30 Tage Foerderer"),
                        "&#73bf96Jemand schenkt dir &#edf1f330 Tage Foerderer&#73bf96."),
                new Zeile(GeschenkSatz.GRUSS, 1L, Einsatz.von("gruss", "Viel <red>Spass</red>!"),
                        "&#a5b4bf\"Viel <red>Spass</red>!\""));
    }

    @Test
    @DisplayName("11ge - die Tafel zum Shop-Kauf haelt fuenf Zeilen")
    void tabelleGeschenkHatAlleZeilen() {
        assertEquals(5, tabelleGeschenk().size());
    }

    @Test
    @DisplayName("11g49 - die Tafel G49 haelt 27 Zeilen")
    void tabelleG49HatAlleZeilen() {
        assertEquals(27, tabelleG49().size());
    }

    @Test
    @DisplayName("11c49 - die Tafel C49 haelt fuenf Zeilen")
    void tabelleC49HatFuenfZeilen() {
        assertEquals(5, tabelleC49().size());
    }

    @Test
    @DisplayName("11b48 - die Tafel B48 haelt zwei Zeilen")
    void tabelleB48HatZweiZeilen() {
        assertEquals(2, tabelleB48().size());
    }

    @Test
    @DisplayName("11v45 - die Tafel V45 haelt zweiundzwanzig Zeilen")
    void tabelleV45HatEinundzwanzigZeilen() {
        assertEquals(22, tabelleBahnV45().size());
    }

    /** Der Farmschutz beim Entstehen und beim Dorf [13.12.2026, R49 Bahn D] - eigene Tafel. */
    private static List<Zeile> tabelleD49() {
        return List.of(
                new Zeile(FarmwesenSatz.ENTSTEHEN, 1L, Einsatz.von("art", "iron golem"),
                        "&#e3c57eHier entsteht kein iron golem - Farmen sind auf Freimarken nicht moeglich."),
                new Zeile(FarmwesenSatz.BODEN, 1L, Einsatz.keine(),
                        "&#e3c57eAuf gebautem Boden entstehen keine Monster."),
                new Zeile(FarmwesenSatz.SPAWNER_LEER, 1L, Einsatz.keine(),
                        "&#e3c57eDieser Spawner ist erschoepft."),
                new Zeile(FarmwesenSatz.KREISCHER, 1L, Einsatz.von("minuten", 12L),
                        "&#e3c57eDie Tiefe ruht - hier ist vor Kurzem ein Waerter gefallen. Fruehestens in 12 Minuten erwacht wieder einer."),
                new Zeile(FarmwesenSatz.SPAWNER_KEIN_ERTRAG, 1L, Einsatz.keine(),
                        "&#e3c57eWesen aus Spawnern geben hier keinen Ertrag."),
                new Zeile(FarmwesenSatz.SCHUR, 1L, Einsatz.keine(),
                        "&#e3c57eSpender scheren hier keine Tiere."),
                new Zeile(FarmwesenSatz.PIGLIN_HAND, 1L, Einsatz.keine(),
                        "&#e3c57ePiglins tauschen nur Gold aus Spielerhand."),
                new Zeile(FarmwesenSatz.CHUNK_VOLL, 1L, Einsatz.keine(),
                        "&#e3c57eHier ist kein Platz fuer weitere Wesen - der Chunk ist voll."),
                new Zeile(FarmwesenSatz.BEFEHL_HILFE, 1L, Einsatz.keine(),
                        "&#a5b4bfBenutzung: /freimarken spawner WESENART setzt (etwa zombie) einen Spawner dieser Art auf den Block, auf den du schaust - nur in einem Farmgebiet (config.yml farmschutz.farmgebiete). Server-Spawner erschoepfen nie."),
                new Zeile(FarmwesenSatz.BEFEHL_GESETZT, 1L,
                        Einsatz.von("wesen", "zombie").mit("gebiet", "eisenfarm"),
                        "&#73bf96Spawner gesetzt: zombie im Farmgebiet eisenfarm."),
                new Zeile(FarmwesenSatz.BEFEHL_KEIN_GEBIET, 1L, Einsatz.keine(),
                        "&#d9564dDieser Ort liegt in keinem Farmgebiet - Server-Spawner stehen nur dort. Die Gebiete stehen in der config.yml unter farmschutz.farmgebiete."),
                new Zeile(FarmwesenSatz.BEFEHL_UNBEKANNT, 1L, Einsatz.von("wesen", "keinwesen"),
                        "&#d9564d\"keinwesen\" ist keine Wesenart, die ein Spawner erzeugen kann."),
                new Zeile(FarmwesenSatz.BEFEHL_KEIN_ORT, 1L, Einsatz.keine(),
                        "&#d9564dSchau auf einen Block (hoechstens sechs Bloecke weit); der Platz davor muss frei sein, oder du schaust auf einen Spawner."),
                new Zeile(FarmwesenSatz.BEFEHL_NUR_SPIELER, 1L, Einsatz.keine(),
                        "&#d9564dDas geht nur im Spiel - der Spawner steht dort, wohin du schaust."),
                new Zeile(DorfschutzSatz.ZUCHT, 1L, Einsatz.keine(),
                        "&#e3c57eDorfbewohner vermehren sich hier nicht - Farmen sind auf Freimarken gesperrt."),
                new Zeile(DorfschutzSatz.RABATT, 1L, Einsatz.keine(),
                        "&#e3c57eKeine Rabatte: Ruf, Heilung und Held des Dorfes senken hier keine Preise."),
                new Zeile(DorfschutzSatz.NACHSCHUB, 1L, Einsatz.keine(),
                        "&#e3c57eAusverkauft bleibt ausverkauft - Dorfbewohner fuellen hier nicht nach."),
                new Zeile(DorfschutzSatz.NEUWURF, 1L, Einsatz.keine(),
                        "&#e3c57eDieser Dorfbewohner behaelt Beruf und Angebote."),
                new Zeile(DorfschutzSatz.HANDEL, 1L, Einsatz.keine(),
                        "&#e3c57eMit Dorfbewohnern wird hier nicht gehandelt - Waren gibt es in den Laeden und am Bundesmarkt."),
                new Zeile(DorfschutzSatz.HEILEN, 1L, Einsatz.keine(),
                        "&#e3c57eZombie-Dorfbewohner lassen sich hier nicht heilen - dein Apfel bleibt dir."),
                new Zeile(DorfschutzSatz.HANDELS_XP, 1L, Einsatz.keine(),
                        "&#e3c57eTauschen gibt hier keine Erfahrung."),
                new Zeile(DorfschutzSatz.WANDERHAENDLER, 1L, Einsatz.keine(),
                        "&#e3c57eFahrende Haendler handeln hier nicht."));
    }

    @Test
    @DisplayName("11d49 - die Tafel D49 haelt zweiundzwanzig Zeilen")
    void tabelleD49HatZweiundzwanzigZeilen() {
        assertEquals(22, tabelleD49().size());
    }

    /** Meine Kosmetik am Muenzhaus [13.12.2026, K48]: dreizehn Saetze, alle SATZ. */
    private static List<Zeile> tabelleK48() {
        return List.of(
                new Zeile(KosmetikSatz.MENUE_TITEL, 1L, Einsatz.keine(),
                        "Meine Kosmetik"),
                new Zeile(KosmetikSatz.MENUE_KNOPF_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Meine Kosmetik"),
                new Zeile(KosmetikSatz.MENUE_KNOPF_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfTitel, Farben und mehr, die du besitzt - anlegen und ablegen."),
                new Zeile(KosmetikSatz.MENUE_POSTEN_NAME, 1L,
                        Einsatz.von("name", "Winterwanderer"),
                        "&#c6a15bWinterwanderer"),
                new Zeile(KosmetikSatz.MENUE_POSTEN_ERKLAERUNG, 1L,
                        Einsatz.von("art", "Titel"),
                        "&#d9564dTitel - nicht angelegt. Klick: anlegen"),
                new Zeile(KosmetikSatz.MENUE_POSTEN_ANGELEGT_ERKLAERUNG, 1L,
                        Einsatz.von("art", "Titel"),
                        "&#73bf96Titel - angelegt. Klick: ablegen"),
                new Zeile(KosmetikSatz.MENUE_POSTEN_RUHT_ERKLAERUNG, 1L,
                        Einsatz.von("art", "Titel"),
                        "&#6e7a82Titel - gerade nicht anlegbar"),
                new Zeile(KosmetikSatz.MENUE_POSTEN_BESITZ_ERKLAERUNG, 1L,
                        Einsatz.von("art", "Haustier"),
                        "&#6e7a82Haustier - wirkt durch den Besitz, nichts anzulegen"),
                new Zeile(KosmetikSatz.MENUE_LEER_NAME, 1L, Einsatz.keine(),
                        "&#6e7a82Noch nichts gekauft"),
                new Zeile(KosmetikSatz.MENUE_LEER_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfDas Angebot zeigt /mark muenzhaus kosmetik."),
                new Zeile(KosmetikSatz.MENUE_WEITER_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Weiter"),
                new Zeile(KosmetikSatz.MENUE_VORHER_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Zurueck blaettern"),
                new Zeile(KosmetikSatz.MENUE_BLAETTERN_ERKLAERUNG, 1L,
                        Einsatz.von("seite", 2L).mit("seiten", 3L),
                        "&#6e7a82Seite 2 von 3"));
    }

    @Test
    @DisplayName("11k48 - die Tafel K48 haelt dreizehn Zeilen")
    void tabelleK48HatDreizehnZeilen() {
        assertEquals(13, tabelleK48().size());
    }

    /** [R61b] Die Ankunftshaeuser: Figur, Heimreise, zufaelliges Feld, Weit hinaus. */
    static List<Zeile> tabelleR61b() {
        return List.of(
                new Zeile(AnkunftsSatz.GESTOERT, 1L, Einsatz.keine(),
                        "&#d9564dDas ist gerade nicht lesbar - versuch es gleich noch einmal."),
                new Zeile(AnkunftsSatz.HEIM_KEINE, 1L, Einsatz.von("was", "Parzelle"),
                        "&#e3c57eDu hast hier noch keine Parzelle."),
                new Zeile(AnkunftsSatz.HEIM_FREMD, 1L, Einsatz.von("was", "Parzelle").mit("feld", "3/-2"),
                        "&#d9564dDie Parzelle 3/-2 gehoert dir nicht."),
                new Zeile(AnkunftsSatz.FRAGE_GRATIS, 1L, Einsatz.von("was", "Parzelle"),
                        "&#a5b4bfEine zufaellige Parzelle nahe der Mitte - sie kostet dich nichts."),
                new Zeile(AnkunftsSatz.FRAGE_PREIS, 1L, Einsatz.von("was", "Insel").mit("preis", "75.000 Mark").mit("guthaben", "80.000 Mark"),
                        "&#a5b4bfEine zufaellige Insel nahe der Mitte fuer 75.000 Mark - du hast 80.000 Mark."),
                new Zeile(AnkunftsSatz.FRAGE_KLICK, 1L, Einsatz.keine(),
                        "&#73bf96[Ja, nehmen]"),
                new Zeile(AnkunftsSatz.FRAGE_HOVER, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: nehmen und hinreisen"),
                new Zeile(AnkunftsSatz.VERALTET, 1L, Einsatz.keine(),
                        "&#e3c57eDiese Frage gilt nicht mehr - Anzahl oder Preis haben sich geaendert. Es wurde nichts gebucht."),
                new Zeile(AnkunftsSatz.KEIN_FELD, 1L, Einsatz.von("was", "Parzelle"),
                        "&#e3c57eGerade ist keine Parzelle frei."),
                new Zeile(AnkunftsSatz.WEIT_NUR_HAUS, 1L, Einsatz.keine(),
                        "&#e3c57eWeit hinaus geht es nur aus dem Ankunftshaus einer Farmwelt."),
                new Zeile(AnkunftsSatz.WEIT_WARTEN, 1L, Einsatz.von("sekunden", "42"),
                        "&#e3c57eWeit hinaus geht es fuer dich in 42 s wieder."),
                new Zeile(AnkunftsSatz.WEIT_SUCHT, 1L, Einsatz.keine(),
                        "&#a5b4bfIch suche dir einen Platz weit draussen ..."),
                new Zeile(AnkunftsSatz.WEIT_NICHTS, 1L, Einsatz.keine(),
                        "&#e3c57eDiesmal war kein guter Platz dabei - versuch es in einer Minute noch einmal."),
                new Zeile(AnkunftsSatz.M_KEINE_NAME, 1L, Einsatz.von("was", "Parzelle"),
                        "&#6e7a82Noch keine Parzelle"),
                new Zeile(AnkunftsSatz.M_KEINE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfNimm dir gleich hier deine erste."),
                new Zeile(AnkunftsSatz.M_HEIM_NAME, 1L, Einsatz.von("was", "Parzelle").mit("feld", "3/-2"),
                        "&#c6a15bParzelle 3/-2"),
                new Zeile(AnkunftsSatz.M_HEIM_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: hinreisen - von hier aus kostenlos"),
                new Zeile(AnkunftsSatz.M_LISTE_NAME, 1L, Einsatz.von("anzahl", "3"),
                        "&#c6a15bDeine Felder (3)"),
                new Zeile(AnkunftsSatz.M_LISTE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfKlick: auswaehlen, wohin du reist"),
                new Zeile(AnkunftsSatz.M_ZUFALL_NAME, 1L, Einsatz.von("was", "Parzelle"),
                        "&#73bf96Zufaellige Parzelle nehmen"),
                new Zeile(AnkunftsSatz.M_ZUFALL_GRATIS, 1L, Einsatz.keine(),
                        "&#a5b4bfNahe der Mitte, kostet dich nichts"),
                new Zeile(AnkunftsSatz.M_ZUFALL_PREIS, 1L, Einsatz.von("preis", "25.000 Mark"),
                        "&#a5b4bfNahe der Mitte, fuer 25.000 Mark"),
                new Zeile(AnkunftsSatz.M_ZUFALL_GENUG, 1L, Einsatz.von("hoechste", "2"),
                        "&#6e7a82Mehr als 2 erlaubt dein Rang noch nicht."),
                new Zeile(AnkunftsSatz.M_JA_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Ja, nehmen"),
                new Zeile(AnkunftsSatz.M_JA_GRATIS, 1L, Einsatz.keine(),
                        "&#a5b4bfKostet nichts. Danach reist du gleich hin."),
                new Zeile(AnkunftsSatz.M_JA_PREIS, 1L, Einsatz.von("preis", "25.000 Mark"),
                        "&#a5b4bfBezahlt werden 25.000 Mark. Danach reist du gleich hin."),
                new Zeile(AnkunftsSatz.M_SELBST_NAME, 1L, Einsatz.keine(),
                        "&#c6a15bLieber selbst aussuchen"),
                new Zeile(AnkunftsSatz.M_SELBST_ERKLAERUNG, 1L, Einsatz.von("befehl", "parzelle nehmen"),
                        "&#a5b4bfGeh hin, stell dich darauf und tippe /parzelle nehmen"),
                new Zeile(AnkunftsSatz.M_WOLKE_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Wolkeninsel nehmen"),
                new Zeile(AnkunftsSatz.M_STADT_NAME, 1L, Einsatz.von("name", "rabenau"),
                        "&#c6a15brabenau"),
                new Zeile(AnkunftsSatz.M_STADT_ERKLAERUNG, 1L, Einsatz.von("preis", "150 Mark"),
                        "&#a5b4bfKlick: hinreisen (Reise: 150 Mark)"),
                new Zeile(AnkunftsSatz.M_STAEDTE_NAME, 1L, Einsatz.von("anzahl", "4"),
                        "&#c6a15bAlle Freistaedte (4)"),
                new Zeile(AnkunftsSatz.M_STAEDTE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfStaedte, die Besucher empfangen"),
                new Zeile(AnkunftsSatz.M_GRUENDEN_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Freistadt gruenden"),
                new Zeile(AnkunftsSatz.M_GRUENDEN_ERKLAERUNG, 1L, Einsatz.von("preis", "400.000 Mark"),
                        "&#a5b4bfKostet 400.000 Mark. Erst der Name, dann die Rueckfrage im Chat."),
                new Zeile(AnkunftsSatz.FENSTER_TITEL, 1L, Einsatz.keine(),
                        "&#c6a15bEine Freistadt gruenden"),
                new Zeile(AnkunftsSatz.FENSTER_FELD, 1L, Einsatz.keine(),
                        "&#a5b4bfWie soll sie heissen?"),
                new Zeile(AnkunftsSatz.M_WEIT_NAME, 1L, Einsatz.keine(),
                        "&#73bf96Weit hinaus"),
                new Zeile(AnkunftsSatz.M_WEIT_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfAn eine zufaellige Stelle weit draussen, kostenlos. Zurueck: /warp oder /zurueck"),
                new Zeile(AnkunftsSatz.M_ENDE_NAME, 1L, Einsatz.keine(),
                        "&#6e7a82Weit hinaus geht es hier nicht"),
                new Zeile(AnkunftsSatz.M_ENDE_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfRund um die Insel ist nur Leere."),
                new Zeile(AnkunftsSatz.M_ALTFURT_NAME, 1L, Einsatz.von("welt", "Altfurt"),
                        "&#c6a15bZurueck nach Altfurt"),
                new Zeile(AnkunftsSatz.M_ALTFURT_ERKLAERUNG, 1L, Einsatz.keine(),
                        "&#a5b4bfImmer kostenlos"));
    }

    @ParameterizedTest(name = "11 - {0}")
    @MethodSource({"tabelle", "tabelleBahnA", "tabelleGedenken", "tabelleBahnE", "tabelleBahnB",
            "tabelleHeirat", "tabelleBuendnisKasse", "tabelleSchutz", "tabelleBahnF40",
            "tabelleDrachen", "tabelleBahnG42", "tabelleMarktI42", "tabelleKantenB43",
            "tabelleRaster43d", "tabelleVerteilerE43", "tabelleAuktion",
            "tabelleBahnK44", "tabelleShopmeldungK44", "tabelleGegnerQ45", "tabelleBahnV45",
            "tabelleK48", "tabelleB48", "tabelleD49", "tabelleE49", "tabelleC49", "tabelleF49",
            "tabelleG49", "tabelleF49b", "tabelleF49c", "tabelleG49b", "tabelleA50", "tabelleB50",
            "tabelleF50", "tabelleB52", "tabelleR53", "tabelleJ56", "tabelleGeschenk", "tabelleFehlerberichte",
            "tabelleR61b"})
    @DisplayName("11 - jede Zeile der Tabelle ist zeichengleich dem heutigen Bild")
    void bildIstZeichengleich(Zeile zeile) {
        Sprache sprache = Sprachprobe.spracheAusDemJar();
        assertEquals(zeile.bild(), Sprachprobe.bild(
                sprache.bau(zeile.schluessel(), zeile.anzahl(), zeile.werte())));
    }

    @Test
    @DisplayName("11b - jeder sendbare Schluessel hat seine Tabellenzeile")
    void jederSchluesselHatSeineTabellenzeile() {
        Set<String> erwartet = new LinkedHashSet<>();
        for (Satz satz : Sprachschluessel.alle()) {
            switch (satz.art()) {
                case SATZ, HANDBALKEN -> erwartet.add(satz.pfad() + "|1");
                case GEZAEHLT -> {
                    erwartet.add(satz.pfad() + "|1");
                    erwartet.add(satz.pfad() + "|2");
                    // Auch die Null: Gemessen an ParzellenBefehle:804-827 hat nenneAufwand
                    // drei Faelle und nicht zwei - bei 0 wird GAR NICHT gesendet. Wer die
                    // Zeile mit Anzahl 0 nicht aufschreibt, merkt nicht, wenn dem Spieler
                    // eines Tages "Dabei verschwinden 0 Bloecke" neben "Es steht nichts
                    // darauf" steht.
                    erwartet.add(satz.pfad() + "|0");
                }
                default -> {
                    // WORT und MUSTER tragen kein Bild - sie werden eingesetzt.
                }
            }
        }
        Set<String> aufgeschrieben = new LinkedHashSet<>();
        tabelle().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnA().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleGedenken().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnE().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnV45().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnB().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleHeirat().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBuendnisKasse().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleSchutz().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnF40().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleDrachen().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnG42().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleMarktI42().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleKantenB43().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleRaster43d().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleVerteilerE43().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleAuktion().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleBahnK44().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleShopmeldungK44().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleGegnerQ45().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleK48().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleB48().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleD49().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleE49().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleC49().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleF49().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleG49().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleF49b().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleF49c().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R49b F49c]
        tabelleG49b().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleA50().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R50 A50]
        tabelleB50().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R50 B50]
        tabelleB52().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R52 B52]
        tabelleR53().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R53 R53]
        tabelleR61b().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R61b]
        tabelleJ56().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R56 J56]
        tabelleGeschenk().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleFehlerberichte().forEach(zeile -> aufgeschrieben.add(zeile.marke()));
        tabelleF50().forEach(zeile -> aufgeschrieben.add(zeile.marke())); // [R50 F50]
        // assertEquals auf die MENGE und nicht contains: Rot, wenn ein Schluessel keine
        // Zeile hat (Menge zu klein) UND wenn eine Zeile zu einem Schluessel steht, den es
        // nicht mehr gibt (Menge zu gross). Ohne das rutscht im Spiel eine Spalte, und
        // kein Probenlauf ist rot.
        assertEquals(erwartet, aufgeschrieben);
    }
}
