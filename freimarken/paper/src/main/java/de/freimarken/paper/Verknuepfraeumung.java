package de.freimarken.paper;

import de.freimarken.kern.Tagesgrenze;
import de.freimarken.kern.Verknuepfung;
import de.freimarken.kern.Wirtschaftsstand;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.logging.Logger;

/**
 * Raeumt abgelaufene Verknuepfungscodes - einmal am Tag, im Spielzeittakt (Schritt 17,
 * Plan 12b.6: "der Tageslauf raeumt abgelaufene").
 *
 * <p>Kein Bukkit, derselbe Schnitt wie bei {@link Blockraeumung}: Was weg darf,
 * entscheidet allein die Frist, und die steht in jeder Zeile als {@code gilt_bis}.
 *
 * <p><b>Warum es diesen Lauf ueberhaupt braucht</b>, obwohl ein abgelaufener Code nichts
 * mehr oeffnet: Die Seite prueft {@code gilt_bis} selbst, also schadet eine alte Zeile
 * nicht. Aber sie ist ein Hash, der einem Spieler zugeordnet bleibt, und wer die
 * Datenbank sichert, sichert ihn mit. Was nicht mehr gebraucht wird, soll nicht liegen
 * bleiben - und ohne Lauf blieben die Zeilen jedes Spielers, der seinen Code nie
 * erneuert, fuer immer.
 *
 * <p><b>Einmal am Tag und ohne Happen</b>, anders als das Blockbuch: Die Tabelle hat
 * hoechstens eine Zeile je Spieler, ein {@code DELETE} darauf haelt nichts an. Der
 * Tageswechsel richtet sich nach der Zone aus dem {@link Wirtschaftsstand} - derselben,
 * nach der Blockbuch und Ladenmiete raeumen.
 *
 * <p><b>Nichts hiervon wirft nach aussen.</b> Gerufen wird aus dem Spielzeittakt, und
 * eine Ausnahme dort waere die Spielzeit aller Spieler bis zum naechsten Neustart.
 */
final class Verknuepfraeumung {

    /** Was ein Taktschlag getan hat. */
    record Ergebnis(int geloescht, boolean gestoert) {

        /** Der Normalfall: heute ist schon geraeumt. */
        static Ergebnis nichtsZuTun() {
            return new Ergebnis(0, false);
        }
    }

    private final Verknuepfung verknuepfung;
    private final Wirtschaftsstand wirtschaft;
    private final Clock uhr;
    private final Logger protokoll;

    /**
     * Der Tag, an dem zuletzt stoerungsfrei geraeumt wurde - nur im Arbeitsspeicher.
     *
     * <p>Dieselbe Entscheidung wie bei {@link Blockraeumung}: Ein verlorener Merker
     * kostet nach einem Neustart eine Abfrage, keine Zeile.
     */
    private LocalDate zuletzt;

    Verknuepfraeumung(Verknuepfung verknuepfung, Wirtschaftsstand wirtschaft, Clock uhr,
                      Logger protokoll) {
        if (verknuepfung == null || wirtschaft == null || uhr == null
                || protokoll == null) {
            throw new IllegalArgumentException("Verknuepfung, Wirtschaftsstand, Uhr und"
                    + " Protokoll sind Pflicht");
        }
        this.verknuepfung = verknuepfung;
        this.wirtschaft = wirtschaft;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    /**
     * Der Taktschlag: raeumt, wenn heute noch nicht geraeumt ist.
     *
     * <p>Die Tagesabfrage steht VOR dem Loeschen: An fast allen Schlaegen ist nichts zu
     * tun, und ohne die Schranke ginge bei jedem ein {@code DELETE} ueber das Netz.
     */
    Ergebnis imTakt() {
        Instant jetzt = uhr.instant();
        LocalDate heute = Tagesgrenze.tagVon(jetzt, wirtschaft.werte().zeit().zone());
        if (heute.equals(zuletzt)) {
            return Ergebnis.nichtsZuTun();
        }
        Ergebnis ergebnis = raeume(jetzt);
        // NUR nach einem stoerungsfreien Lauf: Sonst kaeme der naechste Versuch erst
        // morgen.
        if (!ergebnis.gestoert()) {
            zuletzt = heute;
        }
        return ergebnis;
    }

    /** EIN Lauf - fuer den Takt und fuer die Probe. */
    Ergebnis raeume(Instant jetzt) {
        try {
            int weg = verknuepfung.raeumeAb(jetzt);
            if (weg > 0) {
                protokoll.info("Verknuepfungscodes aufgeraeumt: " + weg
                        + " abgelaufene geloescht.");
            }
            return new Ergebnis(weg, false);
        } catch (RuntimeException fehler) {
            // Eine WARNUNG und keine schwere Meldung: Ein abgelaufener Code oeffnet
            // nichts mehr, und der naechste Takt versucht es erneut. Der TYP steht in
            // der Zeile, damit ein Programmfehler nicht wie ein Netzausfall aussieht.
            protokoll.warning("Die abgelaufenen Verknuepfungscodes konnten nicht"
                    + " geraeumt werden - der naechste Takt versucht es erneut: "
                    + fehler.getClass().getSimpleName() + ": " + fehler.getMessage());
            return new Ergebnis(0, true);
        }
    }
}
