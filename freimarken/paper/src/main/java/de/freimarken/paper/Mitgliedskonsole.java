package de.freimarken.paper;

import de.freimarken.kern.Mitgliedsablage;
import de.freimarken.kern.Mitgliedsbeleg;
import de.freimarken.kern.Mitgliedsweissliste;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;

/**
 * Der Konsolenzweig {@code /freimarken mitglied setze <beleg> <uuid> <knoten> <bis>}
 * [08.12.2026, Teil 8 M1] - EIN Weg fuer Shop-Takt, Handeintrag, Ruecknahme und
 * Stufenwechsel.
 *
 * <p>Reihenfolge: Form des Belegs, Form der Kennung, Weissliste - erst dann die Ablage.
 * Jede Absage schreibt nichts. Protokolliert wird JEDER Versuch, auch der aus dem Spiel.
 * Die Antwortzeile ist fuer Menschen; der Manager liest {@code mitgliedsbelege}.
 *
 * <p>Welten und Stufen werden je Befehl GEFRAGT: {@code /freimarken neuladen} kann die
 * Stufen aendern, und eine beim Start kopierte Liste liesse eine neue Stufe nie zu.
 */
final class Mitgliedskonsole implements BundBefehle.Mitgliedszweig {

    private final Mitgliedsablage ablage;
    private final Supplier<Set<String>> premiumWelten;
    private final Supplier<List<String>> stufen;
    private final Supplier<Instant> uhr;
    private final Logger protokoll;

    /**
     * Nach einem NEU geschriebenen Recht [08.12.2026, Teil 8 M2]: Das Plugin vergibt dem
     * Spieler sofort neu, wenn er anwesend ist (kein Bukkit im Kern, darum ein Haken).
     * Vorgabe: nichts - dann wirkt es beim naechsten Beitritt.
     */
    private volatile java.util.function.Consumer<UUID> nachNeu = kennung -> { };

    /** Setzt den Haken fuer {@link #nachNeu} - einmal, aus richteBahnCEin. */
    Mitgliedskonsole nachNeu(java.util.function.Consumer<UUID> haken) {
        this.nachNeu = haken == null ? kennung -> { } : haken;
        return this;
    }

    Mitgliedskonsole(Mitgliedsablage ablage, Supplier<Set<String>> premiumWelten,
                     Supplier<List<String>> stufen, Supplier<Instant> uhr, Logger protokoll) {
        this.ablage = ablage;
        this.premiumWelten = premiumWelten;
        this.stufen = stufen;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    @Override
    public void setze(Audience empfaenger, String wer, String beleg, String spieler,
                      String knoten, long bis) {
        String versuch = wer + ": mitglied setze " + beleg + " " + spieler + " " + knoten
                + " " + bis;
        if (!Mitgliedsablage.istBeleg(beleg)) {
            absage(empfaenger, versuch, "Der Beleg hat nicht die Form "
                    + Mitgliedsablage.BELEGFORM.pattern());
            return;
        }
        UUID kennung = Mitgliedsablage.kennung(spieler);
        if (kennung == null) {
            absage(empfaenger, versuch, "Die Kennung ist keine UUID mit Strichen"
                    + " (36 Zeichen)");
            return;
        }
        Mitgliedsweissliste weissliste;
        Mitgliedsablage.Ergebnis ergebnis;
        try {
            weissliste = new Mitgliedsweissliste(premiumWelten.get(), stufen.get(),
                    Zutrittsregel.VORSILBE_WELT, Mitgliedsfrage.VORSILBE);
            if (!weissliste.erlaubt(knoten)) {
                absage(empfaenger, versuch, "Der Knoten steht nicht auf der Weissliste"
                        + " (freimarken.extra.<zone>.<1..1000>, Premiumwelt, Stufe)");
                return;
            }
            ergebnis = ablage.setze(new Mitgliedsbeleg(beleg, knoten, kennung,
                    Instant.ofEpochSecond(bis), uhr.get()));
        } catch (RuntimeException | LinkageError stoerung) {
            protokoll.log(Level.SEVERE, "Mitglied GESTOERT - " + versuch + " - die Ablage"
                    + " antwortet nicht. Es ist NICHTS gesetzt.", stoerung);
            sende(empfaenger, "Mitglied " + beleg + ": GESTOERT - es ist NICHTS gesetzt."
                    + " Der Grund steht im Serverprotokoll.");
            return;
        }
        protokoll.info("Mitglied " + ergebnis + " - " + versuch);
        sende(empfaenger, "Mitglied " + beleg + ": " + (switch (ergebnis) {
            case NEU -> "gesetzt - " + knoten + " bis " + Instant.ofEpochSecond(bis) + ".";
            case GLEICH -> "stand schon so da - nichts geaendert.";
            case ABWEICHEND -> "ABWEICHEND - dieser Beleg steht mit anderem Spieler oder"
                    + " Ende da. Es ist nichts geaendert.";
        }));
        if (ergebnis == Mitgliedsablage.Ergebnis.NEU) {
            try {
                nachNeu.accept(kennung);
            } catch (RuntimeException stoerung) {
                protokoll.log(Level.WARNING, "Mitglied " + beleg + ": geschrieben, aber"
                        + " das sofortige Vergeben scheiterte ("
                        + stoerung.getClass().getSimpleName() + ") - es wirkt beim"
                        + " naechsten Beitritt.", stoerung);
            }
        }
    }

    @Override
    public void hilfe(Audience empfaenger) {
        sende(empfaenger, "/freimarken mitglied setze <beleg>"
                + " <spieler-uuid> <knoten> <bis-epochsekunden> - nur von der Konsole,"
                + " gesendet vom Manager. bis in der Vergangenheit beendet das Recht.");
    }

    @Override
    public void nurKonsole(Audience empfaenger, String wer) {
        protokoll.warning("Mitglied ABGELEHNT - " + wer + " versuchte /freimarken mitglied"
                + " ausserhalb der Konsole.");
        sende(empfaenger, "/freimarken mitglied geht nur von der Konsole - der Manager"
                + " sendet es. Im Spiel setzt niemand Rechte.");
    }

    private void absage(Audience empfaenger, String versuch, String grund) {
        protokoll.warning("Mitglied ABGELEHNT - " + versuch + " - " + grund + ".");
        sende(empfaenger, "Mitglied: " + grund + " - es ist nichts geschrieben.");
    }

    /**
     * Die EINE Sendestelle - Klartext ohne Farbe, wie es die Konsole liest. Auch die
     * Antwort "nicht bereit" geht hier hinaus ({@link #NICHT_BEREIT}).
     */
    private static void sende(Audience empfaenger, String zeile) {
        empfaenger.sendMessage(Component.text(zeile));
    }

    /**
     * Die Antwort von {@code BundBefehle}, solange kein Mitgliedszweig eingehaengt ist:
     * "nicht bereit", und es ist nichts gesetzt.
     */
    static final BundBefehle.Mitgliedszweig NICHT_BEREIT = new BundBefehle.Mitgliedszweig() {

        @Override
        public void setze(Audience empfaenger, String wer, String beleg, String spieler,
                          String knoten, long bis) {
            hilfe(empfaenger);
        }

        @Override
        public void hilfe(Audience empfaenger) {
            sende(empfaenger, "/freimarken mitglied ist nicht bereit - die Mitgliedsrechte"
                    + " sind beim Start nicht eingerichtet. Es ist nichts gesetzt.");
        }

        @Override
        public void nurKonsole(Audience empfaenger, String wer) {
            sende(empfaenger, "/freimarken mitglied geht nur von der Konsole.");
        }
    };
}
