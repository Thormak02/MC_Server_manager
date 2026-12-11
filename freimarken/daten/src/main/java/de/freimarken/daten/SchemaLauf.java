package de.freimarken.daten;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bringt das Schema der Freimarken-Datenbank auf den Stand dieses Jars - ohne Spielserver
 * [35j-1].
 *
 * <p>Der Manager ruft das bei der Einrichtung auf: Ein Spielserver, der live noch nie lief,
 * hatte sonst keine einzige Freimarken-Tabelle, und die Spielerseite fand nichts.
 *
 * <pre>java -cp freimarken.jar de.freimarken.daten.SchemaLauf --properties datenbank.properties</pre>
 *
 * <p>Gelesen werden {@code url}, {@code benutzer} und {@code passwort} - dieselbe Datei, die
 * {@code freimarken/skripte/mariadb_einrichten.ps1} schreibt. Ausgefuehrt wird
 * {@link Datenbank#migriere()}, also genau das, was das Plugin beim Start tut, unter
 * derselben Sperre.
 *
 * <p>Ausgabe nur der Stand, NIE Zugangsdaten, Host oder Port - auch nicht in einer
 * Fehlermeldung des Treibers, siehe {@link #ohneZugang}. Exit 0: Schema aktuell. 1: Fehler. 2: Datei fehlt
 * oder ist unvollstaendig.
 */
public final class SchemaLauf {

    static final int AKTUELL = 0;
    static final int FEHLER = 1;
    static final int EINSTELLUNG = 2;

    private SchemaLauf() {
    }

    public static void main(String[] argumente) {
        System.exit(lauf(argumente, System.out, System.err));
    }

    static int lauf(String[] argumente, PrintStream aus, PrintStream fehler) {
        Path datei = null;
        for (int i = 0; i + 1 < argumente.length; i++) {
            if ("--properties".equals(argumente[i])) {
                datei = Path.of(argumente[i + 1]);
            }
        }
        if (datei == null) {
            fehler.println("SchemaLauf: Aufruf mit --properties <datenbank.properties>.");
            return EINSTELLUNG;
        }
        if (!Files.isRegularFile(datei)) {
            fehler.println("SchemaLauf: Einstellungsdatei fehlt: " + datei);
            return EINSTELLUNG;
        }
        Properties angaben = new Properties();
        try (InputStream strom = Files.newInputStream(datei)) {
            angaben.load(strom);
        } catch (IOException | IllegalArgumentException e) {
            fehler.println("SchemaLauf: Einstellungsdatei nicht lesbar ("
                    + e.getClass().getSimpleName() + ").");
            return EINSTELLUNG;
        }
        String url = angaben.getProperty("url", "").strip();
        String benutzer = angaben.getProperty("benutzer", "").strip();
        String passwort = angaben.getProperty("passwort", "");
        if (url.isEmpty() || benutzer.isEmpty()) {
            fehler.println("SchemaLauf: In der Einstellungsdatei fehlt "
                    + (url.isEmpty() ? "url" : "benutzer") + ".");
            return EINSTELLUNG;
        }

        try (Datenbank datenbank = new Datenbank(url, benutzer, passwort)) {
            int vorher = datenbank.schemaStand();
            if (vorher != Datenbank.hoechsteFassung()) {
                datenbank.migriere();
            }
            int nachher = datenbank.schemaStand();
            aus.println("Schema vorher " + vorher + ", nachher " + nachher);
            if (nachher != Datenbank.hoechsteFassung()) {
                fehler.println("SchemaLauf: Stand " + nachher + " statt "
                        + Datenbank.hoechsteFassung() + ".");
                return FEHLER;
            }
            return AKTUELL;
        } catch (SQLException | RuntimeException e) {
            fehler.println("SchemaLauf: " + e.getClass().getSimpleName() + ": "
                    + ohneZugang(e.getMessage(), url, benutzer, passwort));
            return FEHLER;
        }
    }

    /**
     * Eine Zeile ohne Kennwort, Benutzer, URL, Host und Port. Der Treiber nennt in seinen
     * Meldungen die Adresse ("Socket fail to connect to host:port", "(host=..)(port=..)")
     * und den Benutzer ("Access denied for user ..."), und die Ausgabe landet im Protokoll
     * des Managers. Der Port wird nur nach ":" oder "port=" verdeckt, damit andere Zahlen
     * der Meldung stehen bleiben.
     */
    static String ohneZugang(String meldung, String url, String benutzer, String passwort) {
        String zeile = meldung == null ? "(ohne Meldung)" : meldung;
        List<String> hosts = new ArrayList<>();
        List<String> ports = new ArrayList<>();
        zerlegeAdresse(url, hosts, ports);
        List<String> geheim = new ArrayList<>();
        geheim.add(passwort);
        geheim.add(url);
        for (int i = 0; i < hosts.size(); i++) {
            if (!ports.get(i).isEmpty()) {
                geheim.add(hosts.get(i) + ":" + ports.get(i));
            }
        }
        geheim.addAll(hosts);
        geheim.add(benutzer);
        for (String wert : geheim) {
            if (wert != null && !wert.isEmpty()) {
                zeile = zeile.replace(wert, "***");
            }
        }
        for (String port : ports) {
            if (!port.isEmpty() && port.chars().allMatch(Character::isDigit)) {
                zeile = zeile.replaceAll("(:|port=)" + port + "(?![0-9])", "$1***");
            }
        }
        return zeile.replaceAll("\\s+", " ").strip();
    }

    /**
     * Host und Port je Eintrag der URL ({@code jdbc:mariadb://h1:p1,h2:p2/schema} oder
     * {@code address=(host=h)(port=p)}); ein fehlender Port ist "".
     */
    static void zerlegeAdresse(String url, List<String> hosts, List<String> ports) {
        if (url == null) {
            return;
        }
        int anfang = url.indexOf("//");
        if (anfang < 0) {
            return;
        }
        String rest = url.substring(anfang + 2);
        int ende = rest.length();
        for (char zeichen : new char[] {'/', '?'}) {
            int stelle = rest.indexOf(zeichen);
            if (stelle >= 0 && stelle < ende) {
                ende = stelle;
            }
        }
        String teil = rest.substring(0, ende);
        int at = teil.lastIndexOf('@');
        if (at >= 0) {
            teil = teil.substring(at + 1);
        }
        for (String eintrag : teil.split(",")) {
            String host;
            String port = "";
            Matcher h = Pattern.compile("host=([^)]+)").matcher(eintrag);
            if (h.find()) {
                host = h.group(1).strip();
                Matcher p = Pattern.compile("port=([0-9]+)").matcher(eintrag);
                if (p.find()) {
                    port = p.group(1);
                }
            } else {
                int doppelpunkt = eintrag.lastIndexOf(':');
                if (doppelpunkt > 0 && !eintrag.endsWith("]")) {
                    host = eintrag.substring(0, doppelpunkt).strip();
                    port = eintrag.substring(doppelpunkt + 1).strip();
                } else {
                    host = eintrag.strip();
                }
            }
            if (!host.isEmpty()) {
                hosts.add(host);
                ports.add(port);
            }
        }
    }
}
