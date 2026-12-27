package de.freimarken.paper;

import de.freimarken.kern.Angelwerte;
import de.freimarken.kern.Aufgabenwerte;
import de.freimarken.kern.Erzwerte;
import de.freimarken.kern.Kosmetikwerte;
import de.freimarken.kern.Lotteriewerte;
import de.freimarken.kern.Muenzwerte;
import de.freimarken.kern.Punktwerte;
import de.freimarken.kern.Rangwerte;
import de.freimarken.kern.Teamwerte;
import de.freimarken.kern.Verdienstwerte;
import de.freimarken.kern.Werkzeugwerte;
import de.freimarken.kern.Wettbewerbswerte;
import de.freimarken.kern.Wolkenwerte;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Welche Schluessel der ausgelieferten Vorgabe in der config.yml des Betreibers fehlen
 * [09.12.2026, F7] - EINE Hinweiszeile beim Start und beim Neuladen. Nur ein Hinweis: Es
 * gilt still die Vorgabe, geschrieben wird nichts (eine vorhandene Datei schreibt
 * saveDefaultConfig nie um).
 *
 * <p>Gezaehlt werden Blatt-Schluessel der Vorgabe, gefragt mit {@code isSet} - das sieht
 * die Vorgabe nicht, {@code contains} saehe sie und faende nie etwas. Nicht gezaehlt wird:
 * <ul>
 *   <li>was ein Leser Blatt fuer Blatt selbst meldet (Kosmetikposten, der ganze Stall),</li>
 *   <li>ein ganzer Abschnitt, dessen Fehlen sein Leser selbst meldet [F8] - sonst stuende
 *       derselbe Abschnitt zweimal im Bericht,</li>
 *   <li>die Bauseite, die der Installer schreibt (Welt, Rolle, Tafel, Theke ...),</li>
 *   <li>ein ganzer benannter Eintrag (Rang, Figur, Laden, Haus ...), der fehlt - den hat
 *       der Betreiber bewusst gestrichen. Fehlt ein Blatt in einem VORHANDENEN Eintrag,
 *       zaehlt es.</li>
 * </ul>
 * Fehlt ein Abschnitt ohne eigenen Hinweis ganz, steht er EINMAL als {@code abschnitt.*}
 * da, nicht jedes Blatt einzeln [F8].
 */
final class Vorgabeabgleich {

    /** Hoechstens so viele Namen in der Zeile, der Rest als Zahl. */
    static final int HOECHSTENS = 10;

    /** Blatt fuer Blatt selbst gemeldet: Kosmetikliste.fehlende, die Zeilen der Stallliste. */
    static final List<String> JE_BLATT = List.of(
            Kosmetikwerte.PFAD_POSTEN,
            Stallliste.PFAD);

    /**
     * Pfade, deren Leser es selbst melden, wenn der GANZE Abschnitt (oder die Liste) in der
     * Datei fehlt (fehltText oder "fehlt in der config.yml", gefragt mit
     * {@code contains(pfad, true)}). Fehlt einer ganz, zaehlt der Abgleich ihn gar nicht;
     * fehlt nur ein Blatt in einem vorhandenen Abschnitt, schon.
     * Kosmetikposten und Stall melden auch ganz fehlend selbst, stehen aber unter JE_BLATT.
     * Ein {@code *} steht fuer genau einen Namen [F10].
     */
    static final List<String> EIGENER_HINWEIS = List.of(
            "angeln", Angelwerte.PFAD_FAENGE,
            Auftragsliste.PFAD,
            Auktionsliste.PFAD,
            Bankfachliste.PFAD,
            Buendnisliste.PFAD,
            Drachenliste.PFAD,
            Bundesprojektliste.PFAD, Bundesprojektliste.PFAD_KNOEPFE,
            Bundesprojektliste.PFAD_MEILENSTEINE, Bundesprojektliste.PFAD_TITEL,
            Fertigkeitsliste.PFAD,
            Fundliste.PFAD,
            Gedenkliste.PFAD,
            Hausliste.PFAD,
            Heiratliste.PFAD,
            Hilfeliste.PFAD, Hilfeliste.PFAD_THEMEN,
            Jagdliste.PFAD,
            "lotterie", Lotteriewerte.PFAD_GEWINNE,
            // B40: die Herkunftstafel nennt Marktliste als Ganzes, wenn sie fehlt.
            "bundesmarkt.herkunft", "bundesmarkt.grundpreise",
            Mitgliedschaftsliste.PFAD, Mitgliedschaftsliste.PFAD_STUFEN,
            Muenzwerte.PFAD_KATALOG,
            Rangwerte.PFAD_LEITER,
            Rennliste.PFAD, Rennliste.PFAD_FLUG, Rennliste.PFAD_PFERD, Rennliste.PFAD_PLAN,
            Schmiedeliste.PFAD, Schmiedeliste.PFAD_GRAVUR, Schmiedeliste.PFAD_VERZIERUNG,
            Schmiedeliste.PFAD_AUFSCHLAEGE,
            Seehandel.PFAD,
            Verdienstwerte.PFAD_INSELBONUS,
            Vorratsliste.PFAD,
            Wappenliste.PFAD,
            Werkzeugwerte.PFAD,
            "wettbewerb", Wettbewerbswerte.PFAD_VERTEILUNG, Wettbewerbswerte.PFAD_PUNKTE,
            Aufgabenwerte.PFAD_LISTE, Erzwerte.PFAD_TABELLE, Punktwerte.PFAD_TABELLE,
            Wolkenwerte.PFAD_BIOME, Wolkenwerte.PFAD_STARTTRUHE,
            // [F10, gemessen in BahnF10Test; * = genau ein Name]
            "fundstuecke.alle", "jagd.belohnung.*", "rennen.belohnung.*.*",
            "muenzhaus.kosmetik", "verdienst.minderung.stundenmenge",
            "freistaedte.ausbau.stufen", "freistaedte.ausbau.schmuck-ab-stufe",
            "bericht.warenkorb", "weltregeln.welten", "blockbuch.welten",
            "spezialwerkzeuge.wuenschelrute",
            // [V45] Hochwaldliste meldet den fehlenden Abschnitt selbst.
            "hochwald", Hochwaldliste.PFAD);

    /**
     * Blaetter, die ihr Leser EINZELN selbst meldet ("steht nicht in deiner config.yml" oder
     * in seiner Sammelzeile "N von M Zeilen ... fehlen") [09.12.2026, F10] - der Abgleich
     * zaehlt sie nie, sonst stuende derselbe Schluessel zweimal im Bericht. Ein Eintrag ist
     * ein Blatt oder ein Abschnitt, dessen Blaetter ALLE so gemeldet werden; ein {@code *}
     * steht fuer genau einen Namen. Gemessen, nicht vermutet: BahnF10Test entfernt jedes
     * Blatt der Jar-config einzeln, laesst alle Leser laufen und haelt die Liste in beiden
     * Richtungen (kein Doppel uebrig, kein Eintrag ohne meldenden Leser). Kommentar = Leser.
     */
    static final List<String> BLATT_GEMELDET = List.of(
            // Angelliste
            "angeln.an",
            // Auftragsliste [A10] - die zwei Geldwerte liest Wirtschaftsliste.betrag still
            "auftraege.abnahme-tage", "auftraege.an", "auftraege.fertig-frist-tage",
            // Auktionsliste [H44b] - meldet jedes Blatt selbst
            "auktionen",
            "auftraege.gebuehr-prozent",
            "auftraege.hoechstens-angenommen-je-spieler", "auftraege.hoechstens-offen-je-spieler",
            "auftraege.laufzeit-tage",
            // Fertigkeitsliste [C39]
            "fertigkeiten.abklingzeit.hoechstens-promille",
            "fertigkeiten.abklingzeit.je-stufe-promille",
            "fertigkeiten.an", "fertigkeiten.berufe.*", "fertigkeiten.erfahrung.abbauen",
            "fertigkeiten.erfahrung.ereignis", "fertigkeiten.erfahrung.ernten", "fertigkeiten.erfahrung.fischen",
            "fertigkeiten.erfahrung.setzen", "fertigkeiten.erfahrung.toeten",
            "fertigkeiten.erfahrung.zuechten", "fertigkeiten.kurve.basis",
            "fertigkeiten.kurve.hoechststufe", "fertigkeiten.kurve.zuwachs",
            // Bankfachliste
            "bankfach.an", "bankfach.groessen.*.reihen", "bankfach.hoechstens-je-spieler",
            "bankfach.mindestlaufzeit-tage", "bankfach.raeumung-nach-wochen",
            // Berichtsliste
            "bericht.mindestens-konten",
            // Berufsstufenliste
            "berufsstufen.an", "berufsstufen.stufen.*.lohn-prozent",
            "berufsstufen.werte.*.abklingzeit", "berufsstufen.werte.*.dauer",
            "berufsstufen.werte.*.hoechstens", "berufsstufen.werte.*.je-tick",
            "berufsstufen.werte.*.ketten-lohn-prozent", "berufsstufen.werte.*.radius",
            "berufsstufen.werte.*.reichweite", "berufsstufen.werte.*.stufen",
            "berufsstufen.werte.ganzer-stamm.mindest-blaetter",
            "berufsstufen.werte.geruest.lebenszeit",
            "berufsstufen.werte.geruest.rueckgabe-beim-abbau",
            "berufsstufen.werte.geruest.sanfter-fall", "berufsstufen.werte.geruest.stapel",
            "berufsstufen.werte.glueckskoeder", "berufsstufen.werte.*.eile",
            "berufsstufen.werte.grubenlicht.nachtsicht",
            "berufsstufen.werte.lockruf.tempo-prozent", "berufsstufen.werte.*.chance-prozent",
            "berufsstufen.werte.saubere-beute.erfahrung-prozent",
            "berufsstufen.werte.schnellbiss", "berufsstufen.werte.tiefseefang.im-wettbewerb",
            // Blockbuchliste
            "blockbuch.aufbewahrung-tage", "blockbuch.benutzbare-bloecke",
            "blockbuch.je-aufraeumen", "blockbuch.reichweite", "blockbuch.rueckweg",
            "blockbuch.taten", "blockbuch.zeilen-je-abfrage",
            // Bonusliste
            "tagesbonus",
            // Bundesprojektliste
            "bundesprojekte.an", "bundesprojekte.hoechstens-offen", "bundesprojekte.tafel",
            "bundesprojekte.welt",
            // Hilfeliste [F32]
            "hilfe.help-umlenken", "hilfe.wiki-adresse",
            // Festliste [E17]
            "stadtfest.abstand-minuten", "stadtfest.absage-bis-minuten",
            "stadtfest.absage-erstattung-prozent", "stadtfest.an",
            "stadtfest.pakete.*.mindest-vorlauf-stunden", "stadtfest.pakete.*.minuten",
            "stadtfest.vorlauf-stunden",
            "stadtfest.ansage-abstand-stunden", "stadtfest.pakete.*.erinnerung-stunden",
            "stadtfest.beginn-stunden", "stadtfest.nachhol-versuche",
            "stadtfest.besitzer-hinweis",
            // Heiratliste [B39]
            "heirat.an", "heirat.antrag-minuten", "heirat.verlobung-minuten",
            "heirat.trauung-zahlt", "heirat.anwesend-bloecke", "heirat.bedenkzeit-stunden",
            "heirat.partner-beitritt", "heirat.ansage", "heirat.pfarrer-bloecke",
            // Freistadtliste
            "freistaedte.auflage", "freistaedte.buergerrechte",
            "freistaedte.erstattung-prozent", "freistaedte.gruendungspreis",
            "freistaedte.hoechstzahl", "freistaedte.hoechstzellen", "freistaedte.ladengebuehr",
            "freistaedte.verfall", "freistaedte.verkaufsgebuehr-prozent", "freistaedte.welt",
            // Fundliste
            "fundstuecke.welt",
            // Gedenkliste [D11]
            "gedenken.an", "gedenken.erstatten-bei-ablehnung",
            "gedenken.erstatten-bei-entfernung",
            // Handelsliste
            "spielerhandel",
            // Hausliste
            "hausmiete.an", "hausmiete.ausfaelle-bis-raeumung", "hausmiete.hoechstens-gaeste",
            "hausmiete.hoechstens-je-spieler", "hausmiete.innenausbau",
            "hausmiete.kaution-wochen", "hausmiete.namensschild-laenge",
            "hausmiete.rueckbau-je-tick",
            // Inselliste
            "inseln",
            // Jagdliste
            "jagd.an", "jagd.stationen-je-woche", "jagd.tafel", "jagd.tipp-nach-minuten",
            "jagd.umland-mindestens", "jagd.welt", "jagd.zeitlimit-minuten",
            // Kalenderliste
            "kalender",
            // Kosmetikliste
            "muenzhaus.kosmetik.*.welten", "muenzhaus.kosmetik.reitspur.reittiere",
            // Ladenliste
            "laeden.welt",
            // Lotterieliste
            "lotterie.an",
            // Marktliste (die Herkunftstafel meldet sie nur als Ganzes - SAMMLUNGEN)
            "bundesmarkt.tagesdeckel", "bundesmarkt.ankauf-hoechstens-lohn-prozent",
            "bundesmarkt.ankauf-ohne-lohn",
            // Messliste
            "messstelle",
            // Mietliste
            "laeden.ausfaelle-bis-raeumung", "laeden.kaution", "laeden.lizenz",
            "laeden.mietdauer-tage", "laeden.miete-je-tag",
            // Muenzliste
            "muenzhaus.an",
            // Platzfeuerwerk [C25]
            "platzfeuerwerk",
            // Chunkgrenze [F40] - welten und die Listen meldet der Leser nicht
            "chunkgrenzen.an", "chunkgrenzen.wesen-hoechstens",
            // Buendnisliste [A39] - die Gebuehren meldet Wirtschaftsliste.betrag selbst.
            "buendnisse.an", "buendnisse.einladung-tage", "buendnisse.hoechstens",
            "buendnisse.name-max", "buendnisse.name-min",
            // Drachenliste [E40, Merge 40] - Freischaltung und Preisvorgabe meldet
            // Wirtschaftsliste.betrag selbst, die Routen sind Bauseite.
            "drachenfluege.an", "drachenfluege.bloecke-je-sekunde",
            "drachenfluege.hoechstens-gleichzeitig", "drachenfluege.kampf-sekunden",
            "drachenfluege.landeschutz-sekunden", "drachenfluege.modell",
            "drachenfluege.modell-groesse", "drachenfluege.reichweite",
            "drachenfluege.sekunden-hoechstens", "drachenfluege.sekunden-mindestens",
            // Hochwaldliste [V45] - den Preis meldet Wirtschaftsliste.betrag selbst.
            "hochwald.sicherung.an", "hochwald.sicherung.ankunftsabstand",
            "hochwald.sicherung.feldgroesse", "hochwald.sicherung.hoechstzahl",
            // Ratsherrliste [E13]
            "ratsherr",
            // Reisekostenliste
            "heimat", "reisekosten",
            // Rennliste
            "rennen.bootsrennen.tage", "rennen.bootsrennen.verteilung-prozent",
            "rennen.pferd.eigen-bonus-hoechstens", "rennen.pferd.eigen-bonus-je-stufe",
            "rennen.welt",
            // Schmiedeliste
            "schmied.an", "schmied.gravur.hoechstlaenge", "schmied.radius", "schmied.welt",
            // Shopliste
            "handel",
            // Truhenliste
            "freie-truhe.entnahme-je-tag", "freie-truhe.verbotene-gegenstaende",
            "freie-truhe.truhen",
            // Umbenennliste
            "umbenennen",
            // Seehandel [J44]
            "seehandel.abklingzeit-minuten", "seehandel.an", "seehandel.mindest-abstand",
            "seehandel.mindest-ladung",
            // Verdienstliste
            "verdienst.generator", "verdienst.minderung.boden-prozent", "verdienst.minderung.faktor-prozent",
            "verdienst.minderung.stufe", "verdienst.minderung.voll-bis", "verdienst.saatgut",
            "verdienst.spawngruende", "verdienst.tagesdeckel", "verdienst.vorrat",
            // Vorratsliste [A31] - form und farben liest sie still, die zaehlt der Abgleich
            "vorrat.*.an", "vorrat.*.hoechstvorrat", "vorrat.*.ladungen", "vorrat.*.preis",
            // Vorratsliste [A32] - Laenge und Abstand des Ausrufs
            "vorrat.ausruf.abstand", "vorrat.ausruf.laenge",
            // Wappenliste
            "wappen",
            // Wechselliste
            "wechsel",
            // Weltregelliste
            "weltregeln.regeln",
            // Werbeliste
            "werbung",
            // Werkzeugliste
            "spezialwerkzeuge.an", "spezialwerkzeuge.arten.*.abnutzung-je-nutzung",
            "spezialwerkzeuge.arten.*.haltbarkeit", "spezialwerkzeuge.laterne",
            "spezialwerkzeuge.sammelbeutel", "spezialwerkzeuge.vermesserstab",
            "spezialwerkzeuge.wuenschelrute.hoechstens-bloecke",
            "spezialwerkzeuge.wuenschelrute.pause", "spezialwerkzeuge.wuenschelrute.radius",
            // Wettbewerbsliste
            "wettbewerb.an", "wettbewerb.beginn", "wettbewerb.tage",
            // Wirtschaftsliste
            "berufe.hoechstens-grundberufe", "berufe.hoechstens-spezialisierungen",
            "berufe.sperrfrist-stunden", "berufe.wechselgebuehr", "hinweise", "kasse",
            "parzellen", "wirtschaft.parzelle", "zeit",
            // Wolkenliste
            "wolken.*.an", "wolken.biomwechsel", "wolken.erze.grund-prozent",
            "wolken.erze.hoechst-prozent", "wolken.erze.je-stufe-prozent", "wolken.erze.marken",
            "wolken.hoechstzahl", "wolken.preis", "wolken.punkte.abklingzeit-sekunden",
            "wolken.punkte.chunks-je-takt", "wolken.welt");

    /** Die Bauseite, wie sie der Manager unter bauseite und gesperrt (bauort) fuehrt. */
    static final List<String> BAUSEITE = List.of(
            "werbung.aushang.welt", "werbung.aushang.ort",
            "bundesprojekte.aushang", "bundesprojekte.spendenstock",
            "jagd.aushang", "jagd.startknopf",
            "schmied.theke", "schmied.tafel",
            "bankfach.schalter",
            "berufsstufen.meisterbuch", "berufsstufen.aushang",
            "wappen.welt", "wappen.rolle", "wappen.tafel",
            "hausmiete.welt", "hausmiete.haeuser",
            "stall.welt", "stall.theke", "stall.tafel", "stall.boxen", "stall.auslauf",
            "bankfach.welt", "bankfach.tafel",
            "auftraege.welt", "auftraege.brett", "auftraege.tafel",
            "mitgliedschaft.stiftertafel",
            "gedenken.welt", "gedenken.tafeln", "gedenken.sockel",
            // Merge 15 (D15): die Statuen-Vorlagen (Datei und Figur) setzt der Installer.
            "gedenken.vorlagen", "gedenken.vorlagen.*.datei", "gedenken.vorlagen.*.figur",
            // F18: die Blaetter der Tafel- und Sockelplaetze (Katalog-Muster, Merge mit Diff).
            "gedenken.tafeln.*", "gedenken.sockel.*", "gedenken.sockel.*.*",
            // E40 [Merge 40]: die Flugrouten setzt der Installer (Bauseite Altfurt).
            "drachenfluege.routen",
            // R59: die Orte der Bundschilder fuer den Startlauf (Bundeinlesung).
            "shop.bund-einlesen.orte");

    /** Abschnitte aus benannten Eintraegen - fehlt ein ganzer Eintrag, zaehlt er nicht. */
    static final List<String> SAMMLUNGEN = List.of(
            "raenge.leiter", "bauten.haeuser", "bauten.torhaeuser", "fundstuecke.stufen",
            "muenzhaus.katalog", "berufe.liste", "verdienst.loehne", "freistaedte.ausbau.stufen",
            "lotterie.gewinne", "wolken.erze.tabelle", "wolken.aufgaben.liste",
            // B40: die Herkunftstafel des Lohnriegels - je Gegenstand eine Zeile.
            "bundesmarkt.herkunft",
            // Die Preisliste - ein gestrichener Gegenstand ist kein Fehler.
            "bundesmarkt.grundpreise",
            "laeden.einheiten", "schmied.verzierung.muster", "spezialwerkzeuge.arten",
            "bankfach.groessen", "berufsstufen.faehigkeiten", "berufsstufen.werte", "welten",
            "berufsstufen.stufen",
            "team.rollen", "hausmiete.stufen", "figuren",
            // Das Stadtfest [E17]: die Pakete.
            "stadtfest.pakete", "chunkgrenzen.gruppen",
            // Die Themen des Mini-Wikis [F32]: ein fehlendes Thema ist kein Fehler.
            "hilfe.themen",
            // [R49 Bahn B] Spielregeln je Welt: eine gestrichene Welt behaelt ihre Regeln.
            "weltschutz.spielregeln");

    private Vorgabeabgleich() {
    }

    /**
     * Die Hinweiszeile, oder leer, wenn nichts fehlt. {@code datei} traegt die Vorgabe als
     * {@code getDefaults()} (so liest das Plugin seine config.yml); ohne Vorgabe: leer.
     * NIE die laufende Konfiguration: Ihre Leser legen beim Lesen Abschnitte an, und der
     * Abgleich zaehlte danach anders (gemessen F11: 100 statt 19 Zeilen) - die Datei frisch
     * laden; BahnF11Test C haelt die Aufrufer.
     *
     * <p>Ein Blatt in einem VORHANDENEN Eintrag einer Sammlung (etwa
     * {@code raenge.leiter.siedler.bedingungen.rundgang}) steht in einem eigenen Satz
     * [12.12.2026, F41 Pruefer]: Viele Sammlungsleser nehmen nur, was im Eintrag steht -
     * dort gilt die Vorgabe NICHT sicher, "es gilt die Vorgabe" fuehrte den Betreiber in
     * die Irre (eine fehlende Rundgang-Bedingung wirkt gar nicht).
     */
    static Optional<String> zeile(Configuration datei) {
        List<String> fehlen = fehlende(datei);
        if (fehlen.isEmpty()) {
            return Optional.empty();
        }
        List<String> still = new ArrayList<>();
        List<String> nachtragen = new ArrayList<>();
        for (String pfad : fehlen) {
            (inSammlungseintrag(pfad) ? nachtragen : still).add(pfad);
        }
        List<String> saetze = new ArrayList<>();
        if (!still.isEmpty()) {
            saetze.add(satz(still, "es gilt die Vorgabe"));
        }
        if (!nachtragen.isEmpty()) {
            saetze.add(satz(nachtragen, "in einem vorhandenen Eintrag gilt die Vorgabe NICHT"
                    + " sicher - bitte nachtragen"));
        }
        return Optional.of(String.join(" ", saetze));
    }

    /** Ein Satz der Hinweiszeile: Zahl, Zusatz in Klammern, hoechstens HOECHSTENS Namen. */
    private static String satz(List<String> fehlen, String zusatz) {
        int gezeigt = Math.min(HOECHSTENS, fehlen.size());
        StringBuilder s = new StringBuilder("Die Vorgabe kennt ").append(fehlen.size())
                .append(fehlen.size() == 1 ? " Schluessel, der" : " Schluessel, die")
                .append(" in deiner config.yml ").append(fehlen.size() == 1 ? "fehlt" : "fehlen")
                .append(" (").append(zusatz).append("): ")
                .append(String.join(", ", fehlen.subList(0, gezeigt)));
        if (fehlen.size() > gezeigt) {
            s.append(" (+").append(fehlen.size() - gezeigt).append(" weitere)");
        }
        return s.toString();
    }

    /** Ob der Pfad UNTER einem benannten Eintrag einer Sammlung liegt (nicht der Eintrag). */
    static boolean inSammlungseintrag(String pfad) {
        for (String sammlung : SAMMLUNGEN) {
            if (pfad.startsWith(sammlung + ".")
                    && pfad.indexOf('.', sammlung.length() + 1) >= 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rechte, die eine eigene Rolle unter {@code team.rollen} gegenueber der Vorgabe des
     * Programms NICHT hat [09.12.2026, F18] - je Rolle ein Eintrag fuer das Protokoll; leer,
     * wenn nichts fehlt. Der Abgleich oben zaehlt {@code team.rollen} als Sammlung und sieht
     * darum kein Recht, das eine vorhandene Rolle nicht hat (Pruefer 16: auftrag.schlichten
     * erreicht bestehende Server sonst stumm nicht).
     *
     * <p>Verglichen wird nur eine Rolle, die in BEIDEN steht ({@link Teamwerte#VORGABE_ROLLEN}
     * und ein eigener Abschnitt der Datei); eine umbenannte, gestrichene oder neue Rolle
     * nicht. Ohne eigenen Abschnitt {@code team.rollen}: nichts - die Datei wird nur dann
     * gelesen, so legt kein Lesen einen Abschnitt an. Gelesen wird mit {@link Teamliste},
     * dem Leser des Plugins (dieselbe Rolle, dieselben Rechte). Geschrieben wird NICHTS.
     * Wer ein Recht absichtlich entzieht, liest den Hinweis bei jedem Start.
     */
    static List<String> fehlendeRollenrechte(Configuration datei) {
        List<String> zeilen = new ArrayList<>();
        if (datei == null || eigener(datei, Teamwerte.PFAD_ROLLEN) == null) {
            return zeilen;
        }
        Map<String, List<String>> eigene = new HashMap<>();
        for (Teamwerte.Rolle rolle : Teamliste.ausKonfiguration(datei).werte().rollen()) {
            eigene.put(rolle.schluessel(), rolle.rechte());
        }
        for (Teamwerte.Rolle vorgabe : Teamwerte.VORGABE_ROLLEN) {
            List<String> hat = eigene.get(vorgabe.schluessel());
            if (hat == null) {
                continue;
            }
            List<String> fehlen = new ArrayList<>();
            for (String recht : vorgabe.rechte()) {
                if (!hat.contains(recht)) {
                    fehlen.add(recht);
                }
            }
            if (fehlen.isEmpty()) {
                continue;
            }
            StringBuilder s = new StringBuilder(Teamwerte.PFAD_ROLLEN).append('.')
                    .append(vorgabe.schluessel()).append(": fehlt ")
                    .append(String.join(", ", fehlen))
                    .append(" (Vorgabe hat sie) - in der config nachtragen,"
                            + " unter ").append(Teamwerte.SCHLUESSEL_RECHTE).append(':');
            for (String recht : fehlen) {
                s.append("\n        - ").append(recht);
            }
            zeilen.add(s.toString());
        }
        return zeilen;
    }

    /**
     * Die fehlenden Blatt-Schluessel in der Reihenfolge der Vorgabe; ein ganz fehlender
     * Abschnitt einmal als {@code abschnitt.*} (der kuerzeste fehlende Vorfahr).
     */
    static List<String> fehlende(Configuration datei) {
        Configuration vorgabe = datei.getDefaults();
        Set<String> fehlen = new LinkedHashSet<>();
        Map<String, Boolean> gemerkt = new HashMap<>();
        if (vorgabe == null) {
            return new ArrayList<>(fehlen);
        }
        for (String pfad : vorgabe.getKeys(true)) {
            if (vorgabe.isConfigurationSection(pfad) || unterEinem(pfad, JE_BLATT)
                    || unterEinem(pfad, BAUSEITE) || unterMuster(pfad, BLATT_GEMELDET)
                    || eintragGestrichen(datei, pfad) || hinweisSchonDa(datei, pfad)) {
                continue;
            }
            if (fehlt(datei, pfad)) {
                fehlen.add(ganzFehlend(datei, pfad, gemerkt));
            }
        }
        return new ArrayList<>(fehlen);
    }

    /**
     * Ob sein Leser den Pfad schon meldet: er IST ein EIGENER_HINWEIS-Pfad (gefragt wird nur,
     * wenn er fehlt) oder liegt unter einem, der in der Datei ganz fehlt.
     */
    private static boolean hinweisSchonDa(Configuration datei, String pfad) {
        for (String abschnitt : EIGENER_HINWEIS) {
            int n = teile(abschnitt);
            if (!passt(abschnitt, pfad)) {
                continue;
            }
            if (teile(pfad) == n || eigener(datei, vorne(pfad, n)) == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * Der kuerzeste Vorfahr, der in der Datei fehlt, als {@code vorfahr.*}; sonst der Pfad.
     * Ein Vorfahr, unter dem ein Leser selbst etwas meldet, wird nicht zusammengefasst
     * [F10] - sein {@code .*} nennte den gemeldeten Schluessel ein zweites Mal.
     */
    private static String ganzFehlend(Configuration datei, String pfad,
            Map<String, Boolean> gemerkt) {
        int punkt = pfad.indexOf('.');
        while (punkt >= 0) {
            String vorfahr = pfad.substring(0, punkt);
            if (eigener(datei, vorfahr) == null
                    && !meldetDarunter(datei.getDefaults(), vorfahr, gemerkt)) {
                return vorfahr + ".*";
            }
            punkt = pfad.indexOf('.', punkt + 1);
        }
        return pfad;
    }

    /**
     * Ob der Pfad in der Datei selbst fehlt - {@code isSet} sieht die Vorgabe nicht. Ein Lesen
     * durch einen fehlenden Abschnitt legt in dieser Bukkit-Fassung nichts an (gemessen
     * 09.12.2026; BahnF7Test legtNichtsAn haelt es).
     */
    private static boolean fehlt(Configuration datei, String pfad) {
        return !datei.isSet(pfad);
    }

    /** Ob der Pfad unter einem benannten Eintrag liegt, den die Datei nicht hat. */
    private static boolean eintragGestrichen(Configuration datei, String pfad) {
        for (String sammlung : SAMMLUNGEN) {
            if (!pfad.startsWith(sammlung + ".")) {
                continue;
            }
            String rest = pfad.substring(sammlung.length() + 1);
            int punkt = rest.indexOf('.');
            String eintrag = sammlung + "." + (punkt < 0 ? rest : rest.substring(0, punkt));
            if (punkt >= 0 && eigener(datei, eintrag) == null) {
                return true;
            }
        }
        return false;
    }

    /** Der Abschnitt so, wie die Datei ihn hat - Schritt fuer Schritt, ohne die Vorgabe. */
    private static ConfigurationSection eigener(ConfigurationSection wurzel, String pfad) {
        ConfigurationSection hier = wurzel;
        for (String teil : pfad.split("\\.")) {
            Object wert = hier.get(teil, null);
            if (!(wert instanceof ConfigurationSection naechster)) {
                return null;
            }
            hier = naechster;
        }
        return hier;
    }

    /** Ob unter {@code abschnitt} der Vorgabe ein Schluessel liegt, den ein Leser selbst meldet. */
    private static boolean meldetDarunter(Configuration vorgabe, String abschnitt,
            Map<String, Boolean> gemerkt) {
        return gemerkt.computeIfAbsent(abschnitt, a -> meldetDarunter(vorgabe, a));
    }

    private static boolean meldetDarunter(Configuration vorgabe, String abschnitt) {
        ConfigurationSection block = vorgabe.getConfigurationSection(abschnitt);
        if (block == null) {
            return false;
        }
        for (String rest : block.getKeys(true)) {
            String pfad = abschnitt + "." + rest;
            if (unterMuster(pfad, BLATT_GEMELDET) || unterEinem(pfad, JE_BLATT)) {
                return true;
            }
            for (String eigen : EIGENER_HINWEIS) {
                if (passt(eigen, pfad) && teile(pfad) == teile(eigen)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Ob {@code pfad} unter einem der Muster liegt (oder eines ist); {@code *} = ein Name. */
    static boolean unterMuster(String pfad, List<String> muster) {
        for (String m : muster) {
            if (passt(m, pfad)) {
                return true;
            }
        }
        return false;
    }

    /** Ob die ersten Teile von {@code pfad} zum Muster passen ({@code *} = genau ein Name). */
    static boolean passt(String muster, String pfad) {
        String[] m = muster.split("\\.");
        String[] p = pfad.split("\\.");
        if (p.length < m.length) {
            return false;
        }
        for (int i = 0; i < m.length; i++) {
            if (!m[i].equals("*") && !m[i].equals(p[i])) {
                return false;
            }
        }
        return true;
    }

    /** Wie viele Namen der Pfad hat ({@code a.b.c} = 3). */
    private static int teile(String pfad) {
        return pfad.length() - pfad.replace(".", "").length() + 1;
    }

    /** Die ersten {@code teile} Teile von {@code pfad}. */
    private static String vorne(String pfad, int teile) {
        String[] p = pfad.split("\\.");
        return String.join(".", java.util.Arrays.copyOf(p, teile));
    }

    private static boolean unterEinem(String pfad, List<String> anfaenge) {
        for (String anfang : anfaenge) {
            if (pfad.equals(anfang) || pfad.startsWith(anfang + ".")) {
                return true;
            }
        }
        return false;
    }

    // --- Geaenderte Vorgaben [10.12.2026, F27] ---------------------------------------

    /**
     * Die Abschrift der Jar-config.yml im Plugin-Ordner - bei jedem Start neu geschrieben,
     * sobald die Ablage steht [F29], nur Lesestoff wie sprache-vorlage.yml. Fehlt die
     * Ablage, saet der naechste Start aus ihr die ALTE Vorgabe.
     */
    static final String DATEI_CONFIG_VORLAGE = "config-vorlage.yml";

    /** Ein laengerer Wert wird nach so vielen Zeichen abgeschnitten und traegt dann "...". */
    static final int HOECHSTENS_ZEICHEN = 80;

    /** Was dieser Lauf beim Start gemerkt hat, je Plugin-Ordner (absolut). */
    private static final Map<Path, List<Aenderung>> GEMERKT = new ConcurrentHashMap<>();

    /**
     * Eine Vorgabe, deren Wert sich zwischen der alten und der neuen Jar geaendert hat - in
     * der config ({@code sprache} falsch) oder in der Sprachvorlage. Werte als Text.
     */
    record Aenderung(boolean sprache, String pfad, String alt, String neu) {
    }

    /**
     * Merkt beim Start, welche Vorgaben die neue Jar anders hat als die alte [F27]. Laeuft
     * VOR {@code Sprachliste.schreibeVorlage}: Die alte sprache-vorlage.yml und die alte
     * config-vorlage.yml tragen noch den alten Wortlaut. Danach wird config-vorlage.yml neu
     * geschrieben. An config.yml und sprache.yml aendert sich nichts - das macht der
     * Betreiber. Ein Wurf ist EINE Zeile im Protokoll, und der Start laeuft weiter.
     */
    static void merkeAlteVorgaben(JavaPlugin plugin) {
        byte[] jarConfig;
        byte[] jarSprache;
        try (InputStream config = plugin.getResource("config.yml");
                InputStream sprache = plugin.getResource(Sprachliste.VORLAGE)) {
            jarConfig = config.readAllBytes();
            jarSprache = sprache.readAllBytes();
        } catch (IOException | RuntimeException fehler) {
            plugin.getLogger().warning(klage("die Vorgaben der Jar", fehler));
            return;
        }
        merkeAlteVorgaben(plugin.getDataFolder().toPath(), jarConfig, jarSprache)
                .forEach(plugin.getLogger()::warning);
    }

    /**
     * Der Kern von {@link #merkeAlteVorgaben(JavaPlugin)}, ohne Server: vergleicht die
     * BESTAETIGTEN Vorgaben ({@link #DATEI_STAND}) mit der Jar, merkt die Aenderungen und
     * schreibt config-vorlage.yml neu [F28: vorher die alten Vorlagen, darum kam die Zeile
     * nur im ersten Lauf]. Fehlt die Ablage, wird sie zuerst aus den alten Vorlagen gesaet
     * ({@link #stand}). Installer-Schluessel ({@link #BAUSEITE}) zaehlen nie. Gibt die
     * Klagen zurueck - hoechstens eine je Wurf, sonst keine. [F29] Steht die Ablage danach
     * nicht (Saeen gescheitert, Ablage oder alte Vorlage kaputt), bleibt config-vorlage.yml
     * unveraendert - sie ist die Saat des naechsten Starts; die Klage sagt es.
     */
    static List<String> merkeAlteVorgaben(Path ordner, byte[] jarConfig, byte[] jarSprache) {
        List<String> klagen = new ArrayList<>();
        List<Aenderung> gemerkt = new ArrayList<>();
        boolean ablageSteht = false;
        int unterschiede = 0;
        try {
            Stand stand = stand(ordner, jarConfig, jarSprache, klagen);
            ablageSteht = klagen.isEmpty();
            for (Aenderung a : aenderungen(false, ladeText(stand.config(), DATEI_STAND),
                    ladeText(new String(jarConfig, StandardCharsets.UTF_8)))) {
                unterschiede++;
                if (!unterEinem(a.pfad(), BAUSEITE)) {
                    gemerkt.add(a);
                }
            }
            List<Aenderung> saetze = aenderungen(true, ladeText(stand.sprache(), DATEI_STAND),
                    ladeText(new String(jarSprache, StandardCharsets.UTF_8)));
            unterschiede += saetze.size();
            gemerkt.addAll(saetze);
        } catch (Unlesbar fehler) {
            gemerkt.clear();
            unterschiede = 0;
            ablageSteht = false;
            klagen.add(unlesbar(fehler));
        } catch (InvalidConfigurationException | RuntimeException fehler) {
            gemerkt.clear();
            unterschiede = 0;
            klagen.add(klage("die Vorgaben der Jar", fehler));
        }
        GEMERKT.put(schluessel(ordner), List.copyOf(gemerkt));
        UNTERSCHIEDE.put(schluessel(ordner), unterschiede);
        // [F29] Die EINE Stelle, die entscheidet: ohne Ablage bleibt die Saat liegen.
        // [F30] Hier und nur hier merkt der Lauf, dass die Ablage nicht steht - sonst
        // sagte /freimarken vorgaben "keine offene Zeile", und ein ok bestaetigte blind.
        if (!ablageSteht) {
            List<String> start = saatBleibt(klagen);
            ABLAGE_KLAGEN.put(schluessel(ordner), start);
            return start;
        }
        ABLAGE_KLAGEN.remove(schluessel(ordner));
        try {
            Files.createDirectories(ordner);
            Files.write(ordner.resolve(DATEI_CONFIG_VORLAGE), jarConfig);
        } catch (IOException | RuntimeException fehler) {
            klagen.add("Vorgabe geaendert: " + DATEI_CONFIG_VORLAGE + " liess sich nicht"
                    + " schreiben - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ". Der naechste Start meldet geaenderte"
                    + " config-Vorgaben darum nicht.");
        }
        return klagen;
    }

    /**
     * Die Zeilen "Vorgabe geaendert: ..." - FRISCH gegen config.yml und sprache.yml im Ordner
     * geprueft: Zieht der Betreiber nach, verschwindet die Zeile. Nur, was er selbst traegt;
     * geschrieben wird nichts. Ein Wurf beim Lesen ist EINE Zeile. Gibt es Zeilen, folgt
     * zuletzt {@link #HINWEIS} [F28].
     */
    static List<String> geaenderteVorgaben(Path ordner) {
        List<Aenderung> gemerkt = GEMERKT.getOrDefault(schluessel(ordner), List.of());
        if (gemerkt.isEmpty()) {
            return List.of();
        }
        try {
            List<String> zeilen = new ArrayList<>(geaenderteVorgaben(gemerkt,
                    ladeDatei(ordner.resolve("config.yml")),
                    ladeDatei(ordner.resolve(Sprachliste.DATEI))));
            if (!zeilen.isEmpty()) {
                zeilen.add(HINWEIS);
            }
            return zeilen;
        } catch (IOException | InvalidConfigurationException | RuntimeException fehler) {
            return List.of(klage("config.yml oder sprache.yml", fehler));
        }
    }

    /**
     * Die Zeilen zu den gemerkten Aenderungen, je Aenderung hoechstens eine. config: Blatt
     * in der Datei des Betreibers gleich alt - "hat noch"; weder alt noch neu - "dein Wert
     * bleibt"; gleich neu oder nicht gesetzt - still. sprache: Schluessel in sprache.yml und
     * nicht schon der neue Wortlaut - eine Zeile; sonst still.
     */
    static List<String> geaenderteVorgaben(List<Aenderung> gemerkt, Configuration config,
            Configuration sprache) {
        List<String> zeilen = new ArrayList<>();
        for (Aenderung a : gemerkt) {
            Configuration datei = a.sprache() ? sprache : config;
            if (!datei.isSet(a.pfad()) || datei.isConfigurationSection(a.pfad())) {
                continue;
            }
            String wert = String.valueOf(datei.get(a.pfad()));
            if (wert.equals(a.neu())) {
                continue;
            }
            if (a.sprache()) {
                zeilen.add("Vorgabe geaendert: sprache " + a.pfad() + ": \"" + kurz(a.alt())
                        + "\" -> \"" + kurz(a.neu()) + "\" (deine " + Sprachliste.DATEI
                        + " ueberdeckt ihn)");
            } else if (wert.equals(a.alt())) {
                zeilen.add("Vorgabe geaendert: " + a.pfad() + " " + kurz(a.alt()) + " -> "
                        + kurz(a.neu()) + " (deine config.yml hat noch " + kurz(a.alt()) + ")");
            } else {
                zeilen.add("Vorgabe geaendert: " + a.pfad() + " " + kurz(a.alt()) + " -> "
                        + kurz(a.neu()) + " (dein Wert " + kurz(wert) + " bleibt)");
            }
        }
        return zeilen;
    }

    /** Je Blatt, das alt und neu beide als Blatt tragen und das sich geaendert hat, eines. */
    private static List<Aenderung> aenderungen(boolean sprache, Configuration alt,
            Configuration neu) {
        List<Aenderung> liste = new ArrayList<>();
        for (String pfad : neu.getKeys(true)) {
            if (neu.isConfigurationSection(pfad) || !alt.isSet(pfad)
                    || alt.isConfigurationSection(pfad)) {
                continue;
            }
            String vorher = String.valueOf(alt.get(pfad));
            String nachher = String.valueOf(neu.get(pfad));
            if (!vorher.equals(nachher)) {
                liste.add(new Aenderung(sprache, pfad, vorher, nachher));
            }
        }
        return liste;
    }

    /** Ein Wert fuer die Zeile: Umbruch als Zeichenfolge, ueber 80 Zeichen abgeschnitten. */
    static String kurz(String wert) {
        String einzeilig = wert.replace("\n", "\\n");
        return einzeilig.length() <= HOECHSTENS_ZEICHEN ? einzeilig
                : einzeilig.substring(0, HOECHSTENS_ZEICHEN) + "...";
    }

    /** YAML aus Text - wirft, statt wie loadConfiguration still leer zu bleiben. */
    private static YamlConfiguration ladeText(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    /** Eine Datei frisch und ohne Vorgabe; fehlt sie, ist sie leer. */
    private static YamlConfiguration ladeDatei(Path datei)
            throws IOException, InvalidConfigurationException {
        if (!Files.exists(datei)) {
            return new YamlConfiguration();
        }
        return ladeText(Files.readString(datei, StandardCharsets.UTF_8));
    }

    private static Path schluessel(Path ordner) {
        return ordner.toAbsolutePath().normalize();
    }

    private static String klage(String was, Exception fehler) {
        return "Vorgabe geaendert: " + was + " liessen sich nicht lesen - "
                + fehler.getClass().getSimpleName() + ": " + fehler.getMessage()
                + ". Geaenderte Vorgaben meldet dieser Lauf darum nicht.";
    }

    // --- Bestaetigte Vorgaben [10.12.2026, F28] --------------------------------------

    /**
     * Die BESTAETIGTEN Vorgaben (Nutzer): der Text der Jar-config.yml und der
     * Jar-sprache-vorlage.yml, die der Betreiber zuletzt bestaetigt hat. Geschrieben nur von
     * {@link #stand} (Saeen, wenn sie fehlt) und von {@link #bestaetige} - so bleibt "Vorgabe
     * geaendert" bei jedem Start stehen, bis {@code /freimarken vorgaben ok} kommt.
     */
    static final String DATEI_STAND = "vorgabe-stand.yml";

    /** Die letzte Zeile unter "Vorgabe geaendert" - wie die Meldung endet. */
    static final String HINWEIS = "Vorgabe geaendert: Diese Zeilen kommen bei jedem Start"
            + " wieder, bis du sie mit /freimarken vorgaben ok bestaetigst.";

    /** Die Antwort, solange die Zweige nicht eingehaengt sind - es ist nichts bestaetigt. */
    static final BundBefehle.Betreiberzweig NICHT_BEREIT = (empfaenger, wer) -> sende(
            empfaenger, List.of("/freimarken vorgaben ist nicht bereit - es ist nichts"
                    + " bestaetigt."));

    /** Die zwei Texte der Ablage, roh wie in der Jar. */
    record Stand(String config, String sprache) {
    }

    /**
     * Die Ablage - oder, fehlt sie (oder ein Teil), GESAET: jeder Teil aus der alten Vorlage
     * im Ordner (config-vorlage.yml, sprache-vorlage.yml, VOR dem Ueberschreiben), fehlt
     * sie, aus der Jar (still). Erst geparst, dann geschrieben. Klappt das Schreiben nicht,
     * gilt der Stand fuer diesen Lauf trotzdem, und {@code klagen} bekommt EINE Zeile.
     *
     * @throws Unlesbar die Ablage oder eine alte Vorlage ist nicht lesbar oder kein YAML -
     *                  mit dem Namen der Datei [F29]
     */
    private static Stand stand(Path ordner, byte[] jarConfig, byte[] jarSprache,
            List<String> klagen) throws Unlesbar {
        String config = null;
        String sprache = null;
        Path datei = ordner.resolve(DATEI_STAND);
        if (Files.exists(datei)) {
            YamlConfiguration da = ladeDatei(datei, DATEI_STAND);
            config = da.isString("config") ? da.getString("config") : null;
            sprache = da.isString("sprache") ? da.getString("sprache") : null;
            if (config != null && sprache != null) {
                return new Stand(config, sprache);
            }
            // [F29] Der Teil, der aus der Ablage bleibt, wird vor dem Schreiben geprueft.
            if (config != null) {
                ladeText(config, DATEI_STAND);
            }
            if (sprache != null) {
                ladeText(sprache, DATEI_STAND);
            }
        }
        if (config == null) {
            config = alteVorlage(ordner, DATEI_CONFIG_VORLAGE, jarConfig);
        }
        if (sprache == null) {
            sprache = alteVorlage(ordner, Sprachliste.VORLAGE, jarSprache);
        }
        schreibeStand(ordner, config, sprache).ifPresent(klagen::add);
        return new Stand(config, sprache);
    }

    /** Der Text der alten Vorlage - fehlt sie, der Text der Jar; geprueft, dass er YAML ist. */
    private static String alteVorlage(Path ordner, String name, byte[] jar) throws Unlesbar {
        try {
            Path datei = ordner.resolve(name);
            String text = Files.exists(datei) ? Files.readString(datei, StandardCharsets.UTF_8)
                    : new String(jar, StandardCharsets.UTF_8);
            ladeText(text);
            return text;
        } catch (IOException | InvalidConfigurationException | RuntimeException fehler) {
            throw new Unlesbar(name, fehler);
        }
    }

    /**
     * Der EINE Schreiber der Ablage: erst ganz im Speicher gebaut, dann daneben in
     * vorgabe-stand.yml.neu geschrieben und an ihren Platz gezogen - atomar, wo das
     * Dateisystem es kann, sonst ersetzend [F29]. Ein Abbruch laesst so die alte oder die
     * neue Ablage liegen, nie eine halbe. Scheitert es, wird eine liegengebliebene .neu
     * (nur eine Datei) entfernt. Leer, wenn es geklappt hat, sonst die Klage mit Typname.
     */
    private static Optional<String> schreibeStand(Path ordner, String config,
            String sprache) {
        YamlConfiguration ablage = new YamlConfiguration();
        ablage.set("config", config);
        ablage.set("sprache", sprache);
        byte[] inhalt = ("# Bestaetigte Vorgaben des Freimarken-Plugins. Nicht von Hand"
                + " aendern -\n# fortgeschrieben nur von /freimarken vorgaben ok.\n"
                + ablage.saveToString()).getBytes(StandardCharsets.UTF_8);
        Path ziel = ordner.resolve(DATEI_STAND);
        Path neu = ordner.resolve(DATEI_STAND_NEU);
        try {
            Files.createDirectories(ordner);
            Files.write(neu, inhalt, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE,
                    StandardOpenOption.DSYNC);
            try {
                Files.move(neu, ziel, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ohneAtom) {
                Files.move(neu, ziel, StandardCopyOption.REPLACE_EXISTING);
            }
            return Optional.empty();
        } catch (IOException | RuntimeException fehler) {
            if (Files.isRegularFile(neu, LinkOption.NOFOLLOW_LINKS)) {
                try {
                    Files.deleteIfExists(neu);
                } catch (IOException | RuntimeException weg) {
                    fehler.addSuppressed(weg);
                }
            }
            return Optional.of("Vorgabe geaendert: " + DATEI_STAND + " liess sich nicht"
                    + " schreiben - " + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ".");
        }
    }

    /**
     * {@code /freimarken vorgaben ok}, ohne Server: bestaetigt ALLES auf einmal - die Ablage
     * traegt danach die Vorgaben dieser Jar, und die Zeilen sind still (auch im selben Lauf).
     * Antwort als Berichtzeilen: die Zahl der Zeilen, die vorher offen standen, und getrennt
     * die stillen Unterschiede (Bauseite, schon nachgezogen) [F29]; ein Wurf ist
     * EINE Zeile mit Typname, und die Zeilen bleiben. [F30, Pruefer 27] Stand die Ablage
     * beim Start nicht, traegt die Erfolgszeile den Zusatz {@link #STAND_JETZT}, und das
     * Merkmal ist danach weg; scheitert das ok, bleibt es.
     */
    static List<String> bestaetige(Path ordner, byte[] jarConfig, byte[] jarSprache) {
        List<String> vorher = geaenderteVorgaben(ordner);
        int offen = vorher.contains(HINWEIS) ? vorher.size() - 1 : 0;
        int still = Math.max(0, UNTERSCHIEDE.getOrDefault(schluessel(ordner), 0) - offen);
        String config;
        String sprache;
        try {
            config = new String(jarConfig, StandardCharsets.UTF_8);
            sprache = new String(jarSprache, StandardCharsets.UTF_8);
            ladeText(config);
            ladeText(sprache);
        } catch (InvalidConfigurationException | RuntimeException fehler) {
            return List.of(nichtBestaetigt(fehler));
        }
        Optional<String> klage = schreibeStand(ordner, config, sprache);
        if (klage.isPresent()) {
            return List.of(klage.get() + " Nichts bestaetigt - die Zeilen bleiben.");
        }
        GEMERKT.put(schluessel(ordner), List.of());
        UNTERSCHIEDE.put(schluessel(ordner), 0);
        boolean standNicht = ABLAGE_KLAGEN.remove(schluessel(ordner)) != null;
        return List.of("Vorgaben bestaetigt: " + offen + " Zeile(n) \"Vorgabe geaendert\""
                + " erledigt, " + still + " stille(r) Unterschied(e) mitbestaetigt - "
                + DATEI_STAND + " traegt jetzt die Vorgaben dieser Jar."
                + (standNicht ? STAND_JETZT : ""));
    }

    private static String nichtBestaetigt(Exception fehler) {
        return "Vorgaben nicht bestaetigt - " + fehler.getClass().getSimpleName() + ": "
                + fehler.getMessage() + ". Die Zeilen bleiben.";
    }

    /**
     * {@code /freimarken vorgaben} ohne ok: zeigt nur, was offen ist - bestaetigt nie.
     * [F30, Pruefer 27] Was gezeigt wird, entscheidet allein {@link #zeige}.
     */
    static BundBefehle.Betreiberzweig zeigezweig(JavaPlugin plugin) {
        return (empfaenger, wer) -> sende(empfaenger, zeige(plugin.getDataFolder().toPath()));
    }

    /** {@code /freimarken vorgaben ok}: liest die Jar, bestaetigt, Antwort und Protokoll. */
    static BundBefehle.Betreiberzweig okzweig(JavaPlugin plugin) {
        return (empfaenger, wer) -> {
            List<String> zeilen;
            try (InputStream config = plugin.getResource("config.yml");
                    InputStream sprache = plugin.getResource(Sprachliste.VORLAGE)) {
                zeilen = bestaetige(plugin.getDataFolder().toPath(), config.readAllBytes(),
                        sprache.readAllBytes());
            } catch (IOException | RuntimeException fehler) {
                zeilen = List.of(nichtBestaetigt(fehler));
            }
            zeilen.forEach(z -> plugin.getLogger().info("vorgaben ok von " + wer + ": " + z));
            sende(empfaenger, zeilen);
        };
    }

    /** Die EINE Sendestelle dieser Klasse - Klartext ohne Farbe, wie es die Konsole liest. */
    private static void sende(Audience empfaenger, List<String> zeilen) {
        zeilen.forEach(zeile -> empfaenger.sendMessage(Component.text(zeile)));
    }

    // --- Ablage haerten [10.12.2026, F29] --------------------------------------------

    /** Die Zwischendatei der Ablage - nur waehrend {@link #schreibeStand} da. */
    static final String DATEI_STAND_NEU = DATEI_STAND + ".neu";

    /** Wie viele Unterschiede Ablage/Jar dieser Lauf beim Start sah, gezeigt oder still. */
    private static final Map<Path, Integer> UNTERSCHIEDE = new ConcurrentHashMap<>();

    /** Eine Datei des Abgleichs ist nicht lesbar oder kein YAML - mit ihrem Namen. */
    private static final class Unlesbar extends Exception {
        private static final long serialVersionUID = 1L;
        private final String datei;

        Unlesbar(String datei, Exception grund) {
            super(grund);
            this.datei = datei;
        }
    }

    /** Eine Datei frisch; ein Wurf traegt ihren Namen. */
    private static YamlConfiguration ladeDatei(Path datei, String name) throws Unlesbar {
        try {
            return ladeDatei(datei);
        } catch (IOException | InvalidConfigurationException | RuntimeException fehler) {
            throw new Unlesbar(name, fehler);
        }
    }

    /** YAML aus Text, der aus der Datei {@code name} kam; ein Wurf traegt ihren Namen. */
    private static YamlConfiguration ladeText(String text, String name) throws Unlesbar {
        try {
            return ladeText(text);
        } catch (InvalidConfigurationException | RuntimeException fehler) {
            throw new Unlesbar(name, fehler);
        }
    }

    /** Die Klage zu einer kaputten Ablage oder alten Vorlage: Datei, Typname, der Weg. */
    private static String unlesbar(Unlesbar fehler) {
        Throwable grund = fehler.getCause();
        return "Vorgabe geaendert: " + fehler.datei + " ist nicht lesbar - "
                + grund.getClass().getSimpleName() + ": " + grund.getMessage()
                + ". Geaenderte Vorgaben meldet dieser Lauf darum nicht; /freimarken vorgaben"
                + " ok schreibt " + DATEI_STAND + " neu.";
    }

    /**
     * Die Ablage steht nicht: config-vorlage.yml bleibt, wie sie ist - die letzte Klage
     * sagt es (keine zweite Zeile).
     */
    private static List<String> saatBleibt(List<String> klagen) {
        List<String> zeilen = new ArrayList<>(klagen);
        String zusatz = DATEI_CONFIG_VORLAGE + " bleibt, bis die Ablage steht.";
        if (zeilen.isEmpty()) {
            zeilen.add("Vorgabe geaendert: " + zusatz);
        } else {
            int letzte = zeilen.size() - 1;
            zeilen.set(letzte, zeilen.get(letzte) + " " + zusatz);
        }
        return zeilen;
    }

    // --- Zeigen, wenn die Ablage nicht steht [10.12.2026, F30] ----------------------

    /**
     * Die Startzeilen je Plugin-Ordner (absolut), wenn die Ablage beim Start NICHT stand
     * [F30, Pruefer 27]. Gesetzt nur an der Entscheidungsstelle in
     * {@link #merkeAlteVorgaben(Path, byte[], byte[])}, entfernt dort (Ablage steht) und
     * von einem gelungenen {@link #bestaetige}.
     */
    private static final Map<Path, List<String>> ABLAGE_KLAGEN = new ConcurrentHashMap<>();

    /**
     * Ob die Ablage beim Start stand [F31, Pruefer 29] - dieselbe Antwort, die {@link #zeige}
     * als Merkmal hat. Nur wer sie fragt, darf sprache-vorlage.yml ueberschreiben: Die alte
     * Vorlage ist die Saat der Ablage ({@link #stand}), und gesaet wird beim naechsten Start
     * erneut, solange die Ablage nicht steht. Wurde {@link #merkeAlteVorgaben(Path, byte[],
     * byte[])} in diesem Lauf nie gefragt, gibt es kein Merkmal - dann ja. Das Merkmal wird
     * bei JEDEM Start neu aus dem Zustand der Ablage gebildet und ueberlebt so den Neustart.
     */
    static boolean ablageSteht(Path ordner) {
        return !ABLAGE_KLAGEN.containsKey(schluessel(ordner));
    }

    /** Die erste Zeile von {@link #zeige}, wenn die Ablage beim Start nicht stand. */
    static final String ABLAGE_STEHT_NICHT = "Vorgaben: Die Ablage " + DATEI_STAND
            + " ist nicht lesbar oder nicht geschrieben - welche Vorgaben sich geaendert"
            + " haben, ist unbekannt. /freimarken vorgaben ok schreibt sie neu und bestaetigt"
            + " die Vorgaben dieser Jar. Beim Start hiess es:";

    /** Der Zusatz an der Erfolgszeile von {@link #bestaetige}, wenn die Ablage nicht stand. */
    static final String STAND_JETZT = " Die Ablage stand vorher nicht - sie steht jetzt.";

    /**
     * Was {@code /freimarken vorgaben} zeigt, ohne Server [F30, Pruefer 27]: offene Zeilen
     * ({@link #geaenderteVorgaben(Path)}) gehen vor; sonst, stand die Ablage beim Start
     * nicht, {@link #ABLAGE_STEHT_NICHT} und darunter die Startzeilen; sonst der Satz, dass
     * nichts offen ist. Bestaetigt nie.
     */
    static List<String> zeige(Path ordner) {
        List<String> zeilen = geaenderteVorgaben(ordner);
        if (!zeilen.isEmpty()) {
            return zeilen;
        }
        List<String> start = ABLAGE_KLAGEN.get(schluessel(ordner));
        if (start != null) {
            List<String> mitKopf = new ArrayList<>();
            mitKopf.add(ABLAGE_STEHT_NICHT);
            mitKopf.addAll(start);
            return mitKopf;
        }
        return List.of("Vorgaben: keine offene Zeile \"Vorgabe geaendert\".");
    }
}
