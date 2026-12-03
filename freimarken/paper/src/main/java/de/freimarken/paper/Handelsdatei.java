package de.freimarken.paper;

import de.freimarken.kern.Handelskasse;
import de.freimarken.kern.Handelskasse.Fall;
import de.freimarken.kern.Handelskasse.Weg;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Der offene Fall der {@link Handelskasse} als Datei im Ordner des Plugins. Es gibt sie nur,
 * solange einer offen ist.
 */
final class Handelsdatei implements Handelskasse.Merker {

    static final String DATEI = "offener-handel.txt";

    private static final String KOPF = "# Ein ungewisser Handel. Freimarken klaert ihn von"
            + " selbst und loescht diese Datei dann.\n";

    private final File ort;
    private final Logger protokoll;

    Handelsdatei(File ordner, Logger protokoll) {
        this.ort = new File(ordner, DATEI);
        this.protokoll = protokoll;
    }

    @Override
    public boolean merke(Fall fall) {
        try {
            Torbuch.ersetze(ort, schrift(fall));
            return true;
        } catch (IOException | RuntimeException | LinkageError fehler) {
            klage(Level.WARNING, "Der ungewisse Handel laesst sich nicht in " + DATEI
                    + " festhalten", fehler);
            return false;
        }
    }

    @Override
    public boolean vergiss() {
        try {
            Files.deleteIfExists(ort.toPath());
            return true;
        } catch (IOException | RuntimeException | LinkageError fehler) {
            klage(Level.WARNING, DATEI + " ist erledigt und laesst sich nicht loeschen. Bis sie"
                    + " weg ist, wechselt im direkten Handel nur Ware den Besitzer", fehler);
            return false;
        }
    }

    /** Der Fall aus dem vorigen Lauf. Was nicht zu lesen ist, liegt danach beiseite. */
    Optional<Fall> lies() {
        if (!ort.exists()) {
            return Optional.empty();
        }
        String text = "(nicht zu lesen)";
        try {
            text = new String(Files.readAllBytes(ort.toPath()), StandardCharsets.UTF_8);
            return Optional.of(deute(text));
        } catch (IOException | RuntimeException | LinkageError fehler) {
            klage(Level.SEVERE, "EIN UNGEWISSER HANDEL AUS DEM VORIGEN LAUF IST NICHT LESBAR,"
                    + " dem Zahler kann Geld fehlen. " + legeBeiseite()
                    + " Inhalt (Buchungsnummer, dann je Zahlung Zahler, Empfaenger, Betrag und"
                    + " Gebuehr): " + text,
                    fehler);
            return Optional.empty();
        }
    }

    private String legeBeiseite() {
        try {
            Path beiseite = Files.createTempFile(ort.getParentFile().toPath(),
                    "offener-handel-unlesbar-", ".txt");
            Files.move(ort.toPath(), beiseite, StandardCopyOption.REPLACE_EXISTING);
            return "Die Datei liegt jetzt als " + beiseite.getFileName() + " daneben.";
        } catch (IOException | RuntimeException fehler) {
            return DATEI + " BITTE VON HAND WEGLEGEN (" + fehler.getClass().getSimpleName()
                    + "), sonst liest der naechste Start sie noch einmal.";
        }
    }

    private void klage(Level stufe, String was, Throwable fehler) {
        protokoll.log(stufe, was + " (" + fehler.getClass().getSimpleName() + ")", fehler);
    }

    /** Erst die Buchungsnummer, dann je Zeile eine Zahlung. */
    private static String schrift(Fall fall) {
        return fall.wege().stream().map(weg -> weg.von() + " " + weg.an() + " " + weg.betrag()
                        + " " + weg.gebuehr() + "\n")
                .collect(Collectors.joining("", KOPF + fall.vorher() + "\n", ""));
    }

    private static Fall deute(String text) {
        List<String> zeilen = text.lines().filter(zeile -> !zeile.startsWith("#")).toList();
        return new Fall(zeilen.stream().skip(1L).map(Handelsdatei::weg).toList(),
                Long.parseLong(zeilen.getFirst()));
    }

    private static Weg weg(String zeile) {
        String[] teile = zeile.split(" ");
        return new Weg(UUID.fromString(teile[0]), UUID.fromString(teile[1]),
                Long.parseLong(teile[2]), Long.parseLong(teile[3]));
    }
}
