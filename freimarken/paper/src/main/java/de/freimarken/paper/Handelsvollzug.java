package de.freimarken.paper;

import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelsrechnung;
import de.freimarken.kern.Handelsrechnung.Stapel;
import de.freimarken.kern.Spielerhandel;
import de.freimarken.kern.Spielerhandel.Posten;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Die Uebergabe eines besiegelten Handels, von der letzten Pruefung bis zur Quittung: Sind
 * beide beisammen, ist die Ware noch da, passt sie hinein - erst dann die Mark, und mit ihr
 * die Ware. Das alles geschieht in einem Takt des Hauptfadens.
 *
 * <p>Bis hierher liegt alles bei seinem Besitzer. Jeder Ausgang ausser dem gelungenen laesst
 * es dort.
 *
 * @param <W> die Ware - im Spiel ein Gegenstand, in der Probe ein Wort
 */
final class Handelsvollzug<W> {

    /** Was die Abfolge aus dem Spiel braucht. */
    interface Gepaeck<W> {

        /** Warum die zwei gerade nicht handeln koennen. */
        Optional<HandelSatz> hindernis(UUID a, UUID b);

        /** Frisch gelesen: was auf welchem Platz liegt. */
        SortedMap<Integer, Stapel<W>> inhalt(UUID wer);

        Handelsrechnung<W> rechnung(UUID wer);

        /** Baut diesen Inhalt, setzt ihn aber noch nicht. */
        Ladung<W> baue(UUID wer, SortedMap<Integer, Stapel<W>> inhalt);

        String beschreibe(Posten<W> posten);

        void speichere(UUID wer);
    }

    /** Ein fertig gebauter Rucksackinhalt. */
    interface Ladung<W> {

        /** Was WIRKLICH gebaut ist - gegengelesen und nicht gemerkt. */
        SortedMap<Integer, Stapel<W>> inhalt();

        void setze();
    }

    /** Was die zwei sehen und lesen. */
    interface Tisch<W> {

        /** Der Handel ist zu Ende. Der Zustand wechselt ZUERST, dann gehen die Fenster zu. */
        void beende(Spielerhandel<W> handel, HandelSatz satz);

        /** Beide lesen diesen Satz, und der Handel geht weiter. */
        void sage(Spielerhandel<W> handel, HandelSatz satz, UUID wen);
    }

    private static final String DANACH = "Der Handel ist vollzogen, ein Schritt danach scheiterte";
    private static final String UNGEWISS = "Handel ungewiss, die Ware ist geblieben";

    private record Uebergabe<W>(List<Ladung<W>> neu, List<Ladung<W>> alt, String zeile) { }

    private final Gepaeck<W> gepaeck;
    private final Handelskasse kasse;
    private final Handelsklaerung klaerung;
    private final Tisch<W> tisch;
    private final Function<UUID, String> name;
    private final LongFunction<String> betrag;
    private final LongSupplier uhr;
    private final Logger protokoll;

    Handelsvollzug(Gepaeck<W> gepaeck, Handelskasse kasse, Handelsklaerung klaerung,
                   Tisch<W> tisch, Function<UUID, String> name, LongFunction<String> betrag,
                   LongSupplier uhr, Logger protokoll) {
        this.gepaeck = gepaeck;
        this.kasse = kasse;
        this.klaerung = klaerung;
        this.tisch = tisch;
        this.name = name;
        this.betrag = betrag;
        this.uhr = uhr;
        this.protokoll = protokoll;
    }

    void vollziehe(Spielerhandel<W> handel) {
        if (handel.zustand() != Spielerhandel.Zustand.BESIEGELT) {
            return; // Einer hat inzwischen abgebrochen, und beide haben es gelesen.
        }
        try {
            bereite(handel).ifPresent(uebergabe -> uebergib(handel, uebergabe));
        } catch (RuntimeException | LinkageError fehler) {
            gestoert(handel, fehler);
        }
    }

    /** @return leer, wenn es nicht geht - dann haben beide den Grund schon gelesen */
    private Optional<Uebergabe<W>> bereite(Spielerhandel<W> handel) {
        Optional<HandelSatz> hindernis = gepaeck.hindernis(handel.a(), handel.b());
        if (hindernis.isPresent()) {
            tisch.beende(handel, hindernis.get());
            return Optional.empty();
        }
        List<UUID> beide = List.of(handel.a(), handel.b());
        for (UUID wer : beide) {
            SortedMap<Integer, Stapel<W>> inhalt = gepaeck.inhalt(wer);
            List<Posten<W>> fehlt = handel.posten(wer).stream()
                    .filter(posten -> !gepaeck.rechnung(wer).liegtDa(inhalt, posten)).toList();
            if (!fehlt.isEmpty()) {
                handel.oeffneWieder(uhr.getAsLong());
                fehlt.forEach(posten -> handel.nimmWeg(wer, posten.platz(), uhr.getAsLong()));
                tisch.sage(handel, HandelSatz.WARE_FEHLT, wer);
                return Optional.empty();
            }
        }
        List<Ladung<W>> neu = new ArrayList<>();
        List<Ladung<W>> alt = new ArrayList<>();
        for (UUID wer : beide) {
            SortedMap<Integer, Stapel<W>> inhalt = gepaeck.inhalt(wer);
            Optional<SortedMap<Integer, Stapel<W>>> danach = gepaeck.rechnung(wer)
                    .neu(inhalt, handel.posten(wer), handel.posten(handel.andere(wer)));
            if (danach.isEmpty()) {
                handel.oeffneWieder(uhr.getAsLong());
                tisch.sage(handel, HandelSatz.KEIN_PLATZ, wer);
                return Optional.empty();
            }
            alt.add(gepaeck.baue(wer, inhalt));
            neu.add(gepaeck.baue(wer, danach.get()));
        }
        pruefeSumme(beide, neu);
        return Optional.of(new Uebergabe<>(neu, alt, beschreibe(handel)));
    }

    /**
     * Haelt das GEBAUTE gegen die Rucksaecke: Von jeder Ware muss danach gleich viel da sein.
     * Damit faellt auch ein Fehler auf, der erst beim Bauen der Gegenstaende entsteht.
     */
    private void pruefeSumme(List<UUID> beide, List<Ladung<W>> neu) {
        List<Stapel<W>> vorher = beide.stream()
                .flatMap(wer -> gepaeck.inhalt(wer).values().stream()).toList();
        List<Stapel<W>> nachher = neu.stream()
                .flatMap(ladung -> ladung.inhalt().values().stream()).toList();
        if (!gepaeck.rechnung(beide.getFirst()).gleicheSumme(vorher, nachher)) {
            throw new IllegalStateException("Die Summe stimmt nicht: vorher " + vorher
                    + ", nachher " + nachher);
        }
    }

    private void uebergib(Spielerhandel<W> handel, Uebergabe<W> uebergabe) {
        UUID a = handel.a();
        UUID b = handel.b();
        Handelskasse.Ausgang ausgang = kasse.handle(a, handel.mark(a), b, handel.mark(b),
                handel.prozent(), () -> setze(uebergabe));
        // Leise: Der Handel kann schon vollzogen sein.
        leise("Nach dem offenen Fall liess sich nicht sehen", uebergabe, klaerung::sieheNach);
        switch (ausgang.ergebnis()) {
            case VOLLZOGEN -> {
                // Ab hier ist alles uebergeben. Kein Wurf darf das noch anders melden.
                leise(DANACH, uebergabe, () -> tisch.beende(handel, HandelSatz.VOLLZOGEN));
                // Sonst hat nach einem Absturz der eine die Mark und der andere noch die Ware.
                leise(DANACH, uebergabe, () -> gepaeck.speichere(a));
                leise(DANACH, uebergabe, () -> gepaeck.speichere(b));
                leise(DANACH, uebergabe, () -> protokoll.info(uebergabe.zeile()));
            }
            case NICHT_GEDECKT -> {
                handel.oeffneWieder(uhr.getAsLong());
                tisch.sage(handel, HandelSatz.ZU_WENIG_MARK, ausgang.ohneDeckung().orElseThrow());
            }
            case GESTOERT -> gestoert(handel, ausgang.fehler().orElseThrow());
            case UNGEWISS -> {
                leise(UNGEWISS, uebergabe, () -> protokoll.log(Level.SEVERE, UNGEWISS + ". "
                        + klaerung.aussicht() + uebergabe.zeile(),
                        ausgang.fehler().orElseThrow()));
                tisch.beende(handel, HandelSatz.UNGEWISS);
            }
        }
    }

    /** Beide oder keiner. */
    private void setze(Uebergabe<W> uebergabe) {
        try {
            uebergabe.neu().forEach(Ladung::setze);
        } catch (RuntimeException | LinkageError fehler) {
            for (Ladung<W> alt : uebergabe.alt()) {
                leise("Der alte Rucksack liess sich nicht zuruecklegen", uebergabe, alt::setze);
            }
            throw fehler;
        }
    }

    private void gestoert(Spielerhandel<W> handel, Throwable fehler) {
        protokoll.log(Level.WARNING, "Handel zwischen " + name.apply(handel.a()) + " und "
                + name.apply(handel.b()) + " gestoert (" + fehler.getClass().getSimpleName()
                + "). Die Ware ist geblieben, eine gebuchte Zahlung ist schon zurueck.", fehler);
        tisch.beende(handel, HandelSatz.GESTOERT);
    }

    private void leise(String klage, Uebergabe<W> uebergabe, Runnable schritt) {
        try {
            schritt.run();
        } catch (RuntimeException | LinkageError fehler) {
            protokoll.log(Level.SEVERE, klage + " (" + fehler.getClass().getSimpleName() + "). "
                    + uebergabe.zeile(), fehler);
        }
    }

    private String beschreibe(Spielerhandel<W> handel) {
        return "Handel: " + beschreibe(handel, handel.a()) + "; "
                + beschreibe(handel, handel.b());
    }

    private String beschreibe(Spielerhandel<W> handel, UUID wer) {
        return name.apply(wer) + " (" + wer + ") gibt " + Stream.concat(
                        Stream.of(betrag.apply(handel.mark(wer))),
                        handel.posten(wer).stream().map(gepaeck::beschreibe))
                .collect(Collectors.joining(", "));
    }
}
