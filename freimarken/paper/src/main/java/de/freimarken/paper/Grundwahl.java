package de.freimarken.paper;

import de.freimarken.kern.Parzelle;
import de.freimarken.kern.Reisekostenwerte;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;
import java.util.function.ToLongFunction;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Zum eigenen Grund reisen und einen zufaelligen nehmen [R61b] - fuer Parzellen und
 * Meerinseln derselbe Ablauf, die Unterschiede stehen in {@link Grund}.
 *
 * <p><b>ZUFAELLIG, ABER NAHE DER MITTE</b> [Nutzer 23.12.2026]: gezogen wird aus den
 * {@link #AUSWAHL} naechsten freien Feldern.
 *
 * <p><b>Die Bestaetigung traegt Anzahl und Preis.</b> Die erste Parzelle ist gratis, die
 * zweite kostet 25.000 Mark: Ein zweiter Klick auf dieselbe Frage darf nie die zweite
 * kaufen. Passt eine der beiden Zahlen nicht mehr, wird nichts genommen und neu gefragt.
 */
final class Grundwahl {

    /** Aus so vielen freien Feldern wird gezogen. */
    static final int AUSWAHL = 20;

    static final String HEIM = "heim";
    static final String ZUFALL = "zufall";
    static final String BESTAETIGEN = "bestaetigen";

    /** Was Parzelle und Meerinsel unterscheidet. */
    interface Grund {

        /** "Parzelle" oder "Insel". */
        AnkunftsSatz wort();

        /** Die Wurzel des Befehls, ohne Schraegstrich. */
        String befehl();

        /** Ob es die Welt in diesem Lauf gibt und sie nicht gesperrt ist. */
        boolean da();

        List<Parzelle> meine(UUID wer);

        int anzahl(UUID wer);

        /** Was der naechste kostet. */
        long preis(UUID wer);

        /** Wie viele er haben darf. */
        int hoechstens(Player wer);

        /** Ob er ueberhaupt nehmen darf - dasselbe Recht wie am Befehl. */
        boolean darfNehmen(Player wer);

        List<int[]> freie(int anzahl);

        /**
         * Ob er in der Welt dieses Grundes steht - sonst ist die Absage schon gesagt. Wer
         * nimmt, muss dort sein: Sonst kaufte jemand Grund in einer Welt, die er gar nicht
         * betreten darf, und die freie erste Fahrt waere ein Warp umsonst.
         */
        boolean steht(Player wer);

        /** Nimmt genau dieses Feld und SAGT das Ergebnis; leer, wenn nichts genommen ist. */
        Optional<Parzelle> nimm(Player wer, int feldX, int feldZ);

        /** Die Absage "du hast genug" des Befehls. */
        void sagGenug(Player wer);

        /** Die Mitte des Feldes auf Fusshoehe. */
        Location mitte(int feldX, int feldZ);

        /** Wo man auf derselben Hoehe steht, wenn die Mitte bebaut ist: je {@code [x, z]}. */
        List<int[]> ausweichen(int feldX, int feldZ);
    }

    private final Reise reise;
    private final Sprache sprache;
    private final ToLongFunction<UUID> guthaben;
    private final Chunkbereit chunk;
    private final Function<World, Ankunftspunkt.Weltgriff> boden;
    /** Zieht eine Zahl von 0 bis ausschliesslich zur gegebenen. */
    private final IntUnaryOperator wuerfel;

    Grundwahl(Reise reise, Sprache sprache, ToLongFunction<UUID> guthaben, Chunkbereit chunk,
              Function<World, Ankunftspunkt.Weltgriff> boden, IntUnaryOperator wuerfel) {
        this.reise = reise;
        this.sprache = sprache;
        this.guthaben = guthaben;
        this.chunk = chunk;
        this.boden = boden;
        this.wuerfel = wuerfel;
    }

    /** {@code heim}: zum ersten eigenen Feld. */
    void heim(Player wer, Grund grund) {
        List<Parzelle> meine = meine(wer, grund);
        if (meine == null) {
            return;
        }
        if (meine.isEmpty()) {
            sage(wer, AnkunftsSatz.HEIM_KEINE, wort(grund));
            return;
        }
        fuehre(wer, grund, meine.get(0).x(), meine.get(0).z(), true);
    }

    /** {@code heim <x> <z>}: zu genau diesem eigenen Feld. */
    void heim(Player wer, Grund grund, int feldX, int feldZ) {
        List<Parzelle> meine = meine(wer, grund);
        if (meine == null) {
            return;
        }
        if (meine.stream().noneMatch(p -> p.x() == feldX && p.z() == feldZ)) {
            sage(wer, AnkunftsSatz.HEIM_FREMD, wort(grund).mit("feld", feldX + "/" + feldZ));
            return;
        }
        fuehre(wer, grund, feldX, feldZ, true);
    }

    /** {@code zufall}: fragt mit Preis; genommen wird erst mit der Bestaetigung. */
    void frage(Player wer, Grund grund) {
        if (!darfReisen(wer) || !grund.steht(wer)) {
            return;
        }
        int anzahl;
        long preis;
        try {
            anzahl = grund.anzahl(wer.getUniqueId());
            preis = grund.preis(wer.getUniqueId());
        } catch (RuntimeException fehler) {
            sage(wer, AnkunftsSatz.GESTOERT, Einsatz.keine());
            return;
        }
        if (anzahl >= grund.hoechstens(wer)) {
            grund.sagGenug(wer);
            return;
        }
        if (preis == 0L) {
            sage(wer, AnkunftsSatz.FRAGE_GRATIS, wort(grund));
        } else {
            sage(wer, AnkunftsSatz.FRAGE_PREIS, wort(grund).mit("preis", sprache.betrag(preis))
                    .mit("guthaben", sprache.betrag(guthaben.applyAsLong(wer.getUniqueId()))));
        }
        for (Component zeile : sprache.bau(AnkunftsSatz.FRAGE_KLICK, 1L, Einsatz.keine())) {
            wer.sendMessage(zeile
                    .clickEvent(ClickEvent.runCommand("/" + bestaetigung(grund, anzahl, preis)))
                    .hoverEvent(HoverEvent.showText(
                            sprache.eineZeile(AnkunftsSatz.FRAGE_HOVER, Einsatz.keine()))));
        }
    }

    /** Der ganze Befehl der Bestaetigung - das Menue tippt denselben. */
    static String bestaetigung(Grund grund, int anzahl, long preis) {
        return grund.befehl() + " " + ZUFALL + " " + BESTAETIGEN + " " + anzahl + " " + preis;
    }

    /** {@code zufall bestaetigen <anzahl> <preis>}. */
    void nimm(Player wer, Grund grund, int gemeinteAnzahl, long gemeinterPreis) {
        if (!darfReisen(wer) || !grund.steht(wer)) {
            return;
        }
        List<int[]> freie;
        try {
            if (grund.anzahl(wer.getUniqueId()) != gemeinteAnzahl
                    || grund.preis(wer.getUniqueId()) != gemeinterPreis) {
                sage(wer, AnkunftsSatz.VERALTET, Einsatz.keine());
                frage(wer, grund);
                return;
            }
            freie = grund.freie(AUSWAHL);
        } catch (RuntimeException fehler) {
            sage(wer, AnkunftsSatz.GESTOERT, Einsatz.keine());
            return;
        }
        if (freie.isEmpty()) {
            sage(wer, AnkunftsSatz.KEIN_FELD, wort(grund));
            return;
        }
        int[] feld = freie.get(wuerfel.applyAsInt(freie.size()));
        // Die erste Fahrt gehoert zum Nehmen und ist frei - wie bei der Wolkeninsel.
        grund.nimm(wer, feld[0], feld[1])
                .ifPresent(neu -> fuehre(wer, grund, neu.x(), neu.z(), false));
    }

    private void fuehre(Player wer, Grund grund, int feldX, int feldZ, boolean bezahlt) {
        Location mitte = grund.mitte(feldX, feldZ);
        Ankunftspunkt.Weltgriff griff = boden.apply(mitte.getWorld());
        Consumer<Location> hin = ziel -> {
            if (wer.isOnline()) {
                reise.fuehre(wer, ziel, sprache.wort(AnkunftsSatz.ZIEL,
                        wort(grund).mit("feld", feldX + "/" + feldZ)), null, bezahlt
                        ? reise.zumEigenen(wer, ziel.getWorld(), Reisekostenwerte.Weg.HEIM)
                        : Reise.FREI);
            }
        };
        chunk.dann(mitte.getWorld(), mitte.getBlockX(), mitte.getBlockZ(), geladen -> {
            // Ohne Stand reist er zur Mitte: Die Reise prueft selbst und sagt, was fehlt.
            if (!geladen || Ankunftspunkt.taugt(griff, mitte.getBlockX(), mitte.getBlockY(),
                    mitte.getBlockZ())) {
                hin.accept(mitte);
                return;
            }
            // Bebaut: erst ALLES laden, was die Suche ansieht - die Ausweichstellen und die
            // Ecken der Ringe -, dann suchen. So laedt nichts davon im Hauptfaden.
            List<int[]> ausweichen = grund.ausweichen(feldX, feldZ);
            List<int[]> laden = new ArrayList<>(ausweichen);
            for (int dx : new int[] {-Ankunftspunkt.RINGE, Ankunftspunkt.RINGE}) {
                for (int dz : new int[] {-Ankunftspunkt.RINGE, Ankunftspunkt.RINGE}) {
                    laden.add(new int[] {mitte.getBlockX() + dx, mitte.getBlockZ() + dz});
                }
            }
            lade(mitte.getWorld(), laden, 0, () -> hin.accept(
                    stand(griff, mitte, ausweichen).orElse(mitte)));
        });
    }

    private void lade(World welt, List<int[]> stellen, int nr, Runnable danach) {
        if (nr == stellen.size()) {
            danach.run();
            return;
        }
        chunk.dann(welt, stellen.get(nr)[0], stellen.get(nr)[1],
                egal -> lade(welt, stellen, nr + 1, danach));
    }

    /** Das Reiserecht, wie bei {@code /warp} - wer nicht reisen darf, kauft hier auch nicht. */
    private boolean darfReisen(Player wer) {
        if (wer.hasPermission(WarpBefehle.RECHT_REISEN)) {
            return true;
        }
        WarpBefehle.keinRechtZeilen(sprache).forEach(wer::sendMessage);
        return false;
    }

    /**
     * Der Stand nahe der Mitte: sie selbst, sonst die gegebenen Ausweichstellen auf
     * derselben Hoehe, sonst der hoechste Boden ringsum.
     */
    static Optional<Location> stand(Ankunftspunkt.Weltgriff griff, Location mitte,
                                    List<int[]> ausweichen) {
        int y = mitte.getBlockY();
        List<int[]> stellen = new ArrayList<>();
        stellen.add(new int[] {mitte.getBlockX(), mitte.getBlockZ()});
        stellen.addAll(ausweichen);
        for (int[] s : stellen) {
            if (Ankunftspunkt.taugt(griff, s[0], y, s[1])) {
                return Optional.of(new Location(mitte.getWorld(), s[0] + 0.5, y, s[1] + 0.5));
            }
        }
        return Ankunftspunkt.suche(griff, mitte.getBlockX(), mitte.getBlockZ())
                .map(s -> new Location(mitte.getWorld(), s.x() + 0.5, s.y(), s.z() + 0.5));
    }

    /** Seine Felder - {@code null}, wenn die Absage schon gesagt ist. */
    private List<Parzelle> meine(Player wer, Grund grund) {
        if (!darfReisen(wer)) {
            return null;
        }
        try {
            return grund.meine(wer.getUniqueId());
        } catch (RuntimeException fehler) {
            sage(wer, AnkunftsSatz.GESTOERT, Einsatz.keine());
            return null;
        }
    }

    private Einsatz wort(Grund grund) {
        return Einsatz.von("was", sprache.wort(grund.wort(), Einsatz.keine()));
    }

    private void sage(Player wer, AnkunftsSatz satz, Einsatz werte) {
        sprache.bau(satz, 1L, werte).forEach(wer::sendMessage);
    }
}
