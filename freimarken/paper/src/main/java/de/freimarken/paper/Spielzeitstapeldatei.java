package de.freimarken.paper;

import de.freimarken.kern.Spielzeitablage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Die Absturzsicherung des Spielzeit-Stapels als Datei im Plugin-Ordner [L44].
 *
 * <p>Je Zuschlag eine Zeile {@code spieler;tag;sekunden;taetig}. Geschrieben wird erst in
 * eine Nebendatei und dann umbenannt - ein Absturz mitten im Schreiben laesst so die alte
 * Fassung stehen und keine halbe.
 *
 * <p>Die Datei lebt nur, solange die Spielzeit-Sperre steht: Im Normalbetrieb ist der
 * Stapel nach jedem Takt leer, und dann gibt es sie nicht.
 */
final class Spielzeitstapeldatei implements Spielzeitbuch.Stapelsicherung {

    /** Der Dateiname im Plugin-Ordner. */
    static final String DATEI = "spielzeit-stapel.txt";

    private final Path datei;
    private final Logger protokoll;

    Spielzeitstapeldatei(Path ordner, Logger protokoll) {
        this.datei = ordner.resolve(DATEI);
        this.protokoll = protokoll;
    }

    @Override
    public List<Spielzeitablage.Zuschlag> nimm() {
        if (!Files.isRegularFile(datei)) {
            return List.of();
        }
        List<String> zeilen;
        try {
            zeilen = Files.readAllLines(datei, StandardCharsets.UTF_8);
        } catch (IOException fehler) {
            protokoll.warning("Spielzeit: Die Absturzsicherung " + datei + " liess sich"
                    + " nicht lesen (" + fehler.getClass().getSimpleName() + ": "
                    + fehler.getMessage() + ") - nichts uebernommen.");
            return List.of();
        }
        try {
            Files.delete(datei);
        } catch (IOException fehler) {
            // Lieber verlieren als doppelt zaehlen: Bliebe die Datei stehen, faende der
            // naechste Start dieselben Sekunden noch einmal.
            protokoll.severe("Spielzeit: Die Absturzsicherung " + datei + " liess sich"
                    + " nicht loeschen (" + fehler.getClass().getSimpleName() + ") - nichts"
                    + " uebernommen, sonst zaehlte der naechste Start sie doppelt. Bitte"
                    + " von Hand loeschen.");
            return List.of();
        }
        List<Spielzeitablage.Zuschlag> gelesen = new ArrayList<>();
        int unlesbar = 0;
        for (String zeile : zeilen) {
            if (zeile.isBlank() || zeile.startsWith("#")) {
                continue;
            }
            Spielzeitablage.Zuschlag zuschlag = ausZeile(zeile);
            if (zuschlag == null) {
                unlesbar++;
            } else {
                gelesen.add(zuschlag);
            }
        }
        if (unlesbar > 0) {
            protokoll.warning("Spielzeit: " + unlesbar + " unlesbare Zeile(n) in der"
                    + " Absturzsicherung uebergangen.");
        }
        return List.copyOf(gelesen);
    }

    @Override
    public boolean sichere(List<Spielzeitablage.Zuschlag> stapel) {
        try {
            if (stapel.isEmpty()) {
                Files.deleteIfExists(datei);
                return true;
            }
            Files.createDirectories(datei.getParent());
            List<String> zeilen = new ArrayList<>();
            zeilen.add("# Spielzeit hinter der Sperre - nicht von Hand aendern [L44]");
            for (Spielzeitablage.Zuschlag zuschlag : stapel) {
                zeilen.add(alsZeile(zuschlag));
            }
            Path neu = datei.resolveSibling(DATEI + ".neu");
            Files.write(neu, zeilen, StandardCharsets.UTF_8);
            try {
                Files.move(neu, datei, StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ohne) {
                Files.move(neu, datei, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException fehler) {
            return false;
        }
    }

    /** Eine Zeile der Datei. */
    static String alsZeile(Spielzeitablage.Zuschlag zuschlag) {
        return zuschlag.spieler() + ";" + zuschlag.tag() + ";" + zuschlag.sekunden() + ";"
                + zuschlag.taetigSekunden();
    }

    /** Eine Zeile zurueck - {@code null}, wenn sie nicht zu lesen ist. */
    static Spielzeitablage.Zuschlag ausZeile(String zeile) {
        String[] teile = zeile.trim().split(";", -1);
        if (teile.length != 4) {
            return null;
        }
        try {
            return new Spielzeitablage.Zuschlag(UUID.fromString(teile[0]),
                    LocalDate.parse(teile[1]), Long.parseLong(teile[2]),
                    Long.parseLong(teile[3]));
        } catch (RuntimeException unlesbar) {
            return null;
        }
    }
}
