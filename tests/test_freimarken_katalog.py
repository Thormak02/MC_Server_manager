"""Der Feldkatalog darf nicht still veralten.

Der Freimarken-Bereich zeigt fachlich geschnittene Seiten - Wirtschaft, Waehrung, Raenge
- und nicht die config.yml von oben nach unten. Das ist die schoenere Oberflaeche und die
gefaehrlichere: Baut das Plugin einen Abschnitt dazu, erscheint er nirgends, und niemand
merkt es. Die Einstellung ist dann da, wirkt im Spiel, und das Dashboard behauptet durch
Schweigen, es gaebe sie nicht.

Dagegen stehen die Proben hier. Sie lesen die AUSGELIEFERTE config.yml des Plugins - die,
die mit dem Plugin in jeden neuen Serverordner wandert - und halten den Katalog dagegen.
Ein neuer Abschnitt macht sie rot, mit seinem Namen in der Meldung.

Geprueft wird gegen die Datei und nicht gegen den Java-Quelltext: Die Datei ist, was das
Plugin ausliefert und was der Manager liest. Was in einer Klasse steht, aber nicht in der
ausgelieferten Datei, erreicht keinen Server.
"""
from __future__ import annotations

import re
from pathlib import Path

import pytest
import yaml

from app.services import freimarken_service as fs
from app.services import yaml_assistant_service as ya


# Die ausgelieferte Einstellungsdatei des Plugins, von dieser Datei aus gefunden.
VORLAGE = (Path(__file__).resolve().parents[1]
           / "freimarken" / "paper" / "src" / "main" / "resources" / "config.yml")


@pytest.fixture(scope="module")
def felder() -> dict:
    if not VORLAGE.is_file():
        pytest.skip("Das Plugin liegt nicht in diesem Baum: " + str(VORLAGE))
    with open(VORLAGE, "r", encoding="utf-8", newline="") as offen:
        return ya.felder_nach_pfad(offen.read())


def _leer_in_der_vorlage() -> set[str]:
    """Abschnitte, die in der Vorlage als ``name: {}`` stehen - sie haben kein Feld."""
    text = VORLAGE.read_text(encoding="utf-8")
    return set(re.findall(r"(?m)^([a-z0-9][a-z0-9-]*):[ \t]*\{\}[ \t]*$", text))


def _leere_abschnitte() -> set[str]:
    return set((fs.katalog().get("leere-abschnitte") or {}).keys())


@pytest.fixture(scope="module")
def abschnitte(felder: dict) -> set[str]:
    # Ein leerer Abschnitt hat kein Feld und fiele hier stumm heraus [07.12.2026, O1b].
    return ({eintrag["pfad"][0] for eintrag in felder.values()}
            | _leer_in_der_vorlage())


def test_jeder_abschnitt_ist_verortet_oder_begruendet_ausgenommen(abschnitte):
    """Kein Abschnitt faellt stumm durch - er steht auf einer Seite oder mit Grund daneben."""
    # [Q45] Seiten mit eigener Datei (gegner.yml) zaehlen hier nicht - siehe unten.
    verortet = {str(block) for seite in fs.seiten() if not seite.get("datei")
                for block in (seite.get("bloecke") or [])}
    ausgenommen = set((fs.katalog().get("nicht-im-dashboard") or {}).keys())
    vergessen = sorted(abschnitte - verortet - ausgenommen)
    assert not vergessen, (
        "Diese Abschnitte der config.yml stehen in keiner Seite des Feldkatalogs und "
        "auch nicht unter nicht-im-dashboard: " + ", ".join(vergessen)
        + ". Trage sie in app/assets/freimarken_felder.yml ein - entweder bei einer Seite "
        "oder, mit Begruendung, unter nicht-im-dashboard.")


def test_kein_abschnitt_im_katalog_den_es_nicht_gibt(abschnitte):
    """Die Gegenrichtung: ein Tippfehler im Katalog ist eine Seite, die leer bleibt."""
    # [Q45] Seiten mit eigener Datei (gegner.yml) zaehlen hier nicht - siehe unten.
    verortet = {str(block) for seite in fs.seiten() if not seite.get("datei")
                for block in (seite.get("bloecke") or [])}
    ausgenommen = set((fs.katalog().get("nicht-im-dashboard") or {}).keys())
    erfunden = sorted((verortet | ausgenommen) - abschnitte)
    assert not erfunden, (
        "Der Feldkatalog nennt Abschnitte, die es in der ausgelieferten config.yml nicht "
        "gibt: " + ", ".join(erfunden))


def test_jeder_sprungschluessel_ist_einem_wert_zugeordnet(felder):
    """Sonst schreibt das Dashboard eine Bestaetigung, die niemand liest.

    Das Plugin verwirft einen Geldwert ueber Faktor 2, solange
    wirtschaft.sprung-bestaetigt.<name> nicht "alt -> neu" traegt. Welcher Name zu welchem
    Wert gehoert, steht im Plugin am Aufruf und ist aus dem Pfad nicht ableitbar
    (wechsel.mark-je-goldmark heisst dort wechsel-hin). Kommt im Plugin ein Sprungschutz
    dazu, erscheint hier ein Name ohne Zuordnung - und diese Probe sagt es.
    """
    vorsatz = fs.PFAD_BESTAETIGT + "."
    in_der_datei = {pfad[len(vorsatz):] for pfad in felder if pfad.startswith(vorsatz)}
    zugeordnet = set((fs.katalog().get("sprung") or {}).values())
    ohne = sorted(in_der_datei - zugeordnet)
    assert not ohne, (
        "Diese Schluessel unter " + fs.PFAD_BESTAETIGT + " sind im Feldkatalog keinem "
        "Wertpfad zugeordnet: " + ", ".join(ohne)
        + ". Ohne Zuordnung kann das Dashboard eine Aenderung ueber Faktor 2 nicht "
        "bestaetigen, und das Plugin verwirft sie beim naechsten Start.")


def test_keine_zuordnung_auf_einen_schluessel_den_es_nicht_gibt(felder):
    vorsatz = fs.PFAD_BESTAETIGT + "."
    in_der_datei = {pfad[len(vorsatz):] for pfad in felder if pfad.startswith(vorsatz)}
    erfunden = sorted(name for name in (fs.katalog().get("sprung") or {}).values()
                      if name not in in_der_datei)
    assert not erfunden, (
        "Der Katalog ordnet Bestaetigungsschluessel zu, die es unter "
        + fs.PFAD_BESTAETIGT + " nicht gibt: " + ", ".join(erfunden))


def test_jeder_genannte_wertpfad_kommt_in_der_datei_vor(felder):
    """Gilt fuer die Sprung-Zuordnung; Muster mit * sind davon ausgenommen."""
    fehlend = sorted(pfad for pfad in (fs.katalog().get("sprung") or {})
                     if pfad not in felder)
    assert not fehlend, (
        "Der Katalog nennt Wertpfade, die in der ausgelieferten config.yml nicht "
        "vorkommen: " + ", ".join(fehlend))


@pytest.mark.parametrize("abteilung", ["gesperrt", "bestandsschutz"])
def test_jedes_muster_trifft_mindestens_ein_feld(felder, abteilung):
    """Ein Muster, das nichts trifft, ist eine Regel, die nie gilt.

    Es sieht aus wie Schutz und ist keiner - genau die Art Zeile, die jahrelang
    unbemerkt danebenliegt, weil ein Pfad umbenannt wurde.
    """
    leer = []
    # Unter einem Abschnitt, der in der Vorlage leer steht, trifft ein Muster dort nie
    # etwas - es wird an einem Beispiel geprueft (test_leerer_abschnitt_*).
    beispiel = ya.felder_nach_pfad(BEISPIEL_LEERE_ABSCHNITTE)
    ausgenommen = _leere_abschnitte() & _leer_in_der_vorlage()
    # Felder, die nur die Bauseite setzt, stehen nicht in der Vorlage - ein Sperrmuster
    # darf sie treffen (test_bauseite_* haelt die Gegenrichtung).
    bauseite = set(_bauseite()) if abteilung == "gesperrt" else set()
    for muster in (fs.katalog().get(abteilung) or {}):
        pruefgrund = beispiel if str(muster).split(".")[0] in ausgenommen else felder
        pruefgrund = set(pruefgrund) | bauseite
        if not any(fs.passt_muster(str(muster), pfad) for pfad in pruefgrund):
            leer.append(str(muster))
    assert not leer, (
        "Diese Muster unter '" + abteilung + "' treffen kein einziges Feld der "
        "ausgelieferten config.yml: " + ", ".join(leer))


def _bauseite() -> list[str]:
    return [str(p) for p in (fs.katalog().get("bauseite") or [])]


def test_bauseite_steht_nicht_in_der_vorlage_und_ist_gesperrt(felder):
    """Ein Bauseiten-Feld steht NICHT in der ausgelieferten config.yml (sonst ist es kein
    Bauseiten-Feld, und das Sperrmuster braucht die Ausnahme nicht) und ist von einem
    Muster unter gesperrt gedeckt (sonst stellt es das Dashboard frei).
    """
    eintraege = _bauseite()
    assert eintraege, "bauseite: fehlt oder ist leer"
    assert len(eintraege) == len(set(eintraege)), eintraege
    in_der_vorlage = sorted(b for b in eintraege
                            if any(p == b or p.startswith(b + ".") or p.startswith(b + "[")
                                   for p in felder))
    assert not in_der_vorlage, ("Diese Bauseiten-Felder stehen in der ausgelieferten "
                                "config.yml: " + ", ".join(in_der_vorlage))
    ungesperrt = sorted(b for b in eintraege if fs.sperrgrund(b) is None)
    assert not ungesperrt, "Bauseiten-Felder ohne Sperrmuster: " + ", ".join(ungesperrt)


def test_bauseiten_muster_gilt_auch_fuer_listeneintraege():
    """Der Installer schreibt Orte als Liste - jeder Eintrag ist gesperrt, der Nachbar frei."""
    assert fs.sperrgrund("werbung.aushang.ort[0]")
    assert fs.sperrgrund("jagd.startknopf[2]")
    assert fs.sperrgrund("werbung.aushang.je-woche") is None
    assert fs.sperrgrund("schmied.radius") is None


def test_jeder_muenzhauspreis_steht_unter_bestandsschutz(felder):
    """Gekauft ist gekauft - das Dashboard sagt es an JEDEM Preis des Muenzhauses.

    Katalog UND Kosmetik: Wer den Preis eines Titels senkt, soll lesen, dass die Kaeufer von
    gestern nichts zurueckbekommen, und wer ihn hebt, dass niemand nachzahlt. Ein neuer
    Unterabschnitt mit Preisen macht diese Probe rot, bis sein Muster eingetragen ist.
    """
    muster = [str(eintrag) for eintrag in (fs.katalog().get("bestandsschutz") or {})]
    preise = sorted(pfad for pfad in felder
                    if pfad.startswith("muenzhaus.") and pfad.endswith(".preis"))
    assert any(pfad.startswith("muenzhaus.kosmetik.posten.") for pfad in preise), (
        "In der ausgelieferten config.yml steht kein Preis der Kosmetik - dann prueft diese "
        "Probe die Haelfte nicht, um die es geht: " + ", ".join(preise))
    ohne = [pfad for pfad in preise if not any(fs.passt_muster(m, pfad) for m in muster)]
    assert not ohne, (
        "Diese Preise des Muenzhauses stehen nicht unter bestandsschutz: " + ", ".join(ohne))


# Die Zeilen eines Kosmetikpostens, die kein Merkmal sind - alles andere beschreibt die Ware.
# monate [08.12.2026, A1] regelt nur, WANN gekauft werden kann; wer den Posten hat, legt
# ihn das ganze Jahr an - das wirkt also nicht rueckwirkend auf einen Kaeufer.
KEIN_MERKMAL = ("art", "preis", "bedingungen", "nur-belohnung", "monate")


def _postenzeilen(felder: dict) -> list[str]:
    """Die Zeilen DIREKT unter einem Kosmetikposten - muenzhaus.kosmetik.posten.<name>.<x>."""
    return sorted(pfad for pfad in felder
                  if pfad.startswith("muenzhaus.kosmetik.posten.") and pfad.count(".") == 4)


def test_die_art_eines_kosmetikpostens_ist_gesperrt(felder):
    """Art eines verkauften Postens nicht aendern - neuen Schluessel anlegen.

    Das Plugin legt den Besitz unter Art UND Name ab. Unter einer neuen Art liesse sich
    das Gekaufte nicht mehr anlegen (auch beim Wechsel zwischen Spieler und Stadt; einen
    zweiten Kauf weist das Plugin seit Merge 37 auch dann ab) - das Dashboard sperrt das
    Feld darum, mit dem Satz, warum. Die Gegenrichtung: Preis und Merkmal desselben Postens bleiben
    schreibbar, das Muster trifft genau die Art.
    """
    arten = [pfad for pfad in _postenzeilen(felder) if pfad.endswith(".art")]
    assert arten, ("In der ausgelieferten config.yml steht kein Kosmetikposten mit art - "
                   "dann prueft diese Probe nichts")
    satz = "Art eines verkauften Postens nicht aendern - neuen Schluessel anlegen."
    ohne = [pfad for pfad in arten if not (fs.sperrgrund(pfad) or "").startswith(satz)]
    assert not ohne, "Diese Arten von Kosmetikposten sind nicht gesperrt: " + ", ".join(ohne)
    # [R2, R1-G3; D37] Seit Merge 37 zaehlt der Kauf auch das vom Kaeufer selbst bezahlte
    # Stueck unter einer Art der ANDEREN Seite (Besitzlage.aus): Die Abweisung gilt also auch
    # beim Wechsel zwischen Spieler und Stadt. Die alte Warnung "wird ein zweites Mal bezahlt"
    # waere jetzt falsch - der Satz muss den Wechsel nennen und darf das Doppelzahlen nicht.
    grund = " ".join((fs.sperrgrund(arten[0]) or "").split())
    assert "auch wenn die Art zwischen Spieler und Stadt wechselt" in grund, (
        "Der Sperrgrund sagt nicht, dass die Abweisung auch beim Artwechsel gilt: " + grund)
    assert "ein zweites Mal bezahlt" not in grund, (
        "Der Sperrgrund warnt noch vor dem behobenen Doppelkauf: " + grund)
    for frei in ("muenzhaus.kosmetik.posten.namensfarbe-gold.preis",
                 "muenzhaus.kosmetik.posten.namensfarbe-gold.farbe",
                 "muenzhaus.katalog.kuerbishut.preis"):
        assert fs.sperrgrund(frei) is None, frei + " ist gesperrt - gemeint war nur die Art"


def test_jedes_kosmetikmerkmal_steht_unter_bestandsschutz(felder):
    """Ein Merkmal wirkt rueckwirkend auf jeden Kaeufer - das Dashboard sagt es an jedem.

    Merkmal heisst: jede Zeile eines Kosmetikpostens ausser art, preis und bedingungen.
    Kommt mit einem neuen Posten eine neue Zeile in die ausgelieferte Datei (partikel, form,
    zeichen ...), wird diese Probe rot, bis ihr Muster unter bestandsschutz steht.
    """
    abbildung = fs.katalog().get("bestandsschutz") or {}
    merkmale = [pfad for pfad in _postenzeilen(felder)
                if pfad.rsplit(".", 1)[1].split("[")[0] not in KEIN_MERKMAL]
    assert merkmale, ("In der ausgelieferten config.yml steht kein Merkmal eines "
                      "Kosmetikpostens - dann prueft diese Probe nichts")
    ohne = []
    for pfad in merkmale:
        saetze = [str(satz) for muster, satz in abbildung.items()
                  if fs.passt_muster(str(muster), pfad)]
        if not any("rueckwirkend" in satz for satz in saetze):
            ohne.append(pfad)
    assert not ohne, ("Diese Merkmale von Kosmetikposten sagen im Dashboard nicht, dass "
                      "eine Aenderung jeden Kaeufer trifft: " + ", ".join(ohne))


def test_jede_seite_hat_schluessel_name_und_hinweis():
    for seite in fs.seiten():
        for pflicht in ("schluessel", "name", "hinweis"):
            assert seite.get(pflicht), (
                "Seite " + repr(seite.get("schluessel")) + " ohne " + pflicht)


def test_seitenschluessel_sind_eindeutig():
    schluessel = [seite.get("schluessel") for seite in fs.seiten()]
    doppelt = sorted({s for s in schluessel if schluessel.count(s) > 1})
    assert not doppelt, "Doppelte Seitenschluessel: " + ", ".join(doppelt)


def test_ausgenommene_abschnitte_haben_eine_begruendung():
    """Eine gesperrte Einstellung mit Begruendung ist freundlicher als eine fehlende -
    aber nur, wenn die Begruendung auch dasteht."""
    for abschnitt, grund in (fs.katalog().get("nicht-im-dashboard") or {}).items():
        assert str(grund).strip(), (
            "Abschnitt " + str(abschnitt) + " ist ausgenommen, ohne dass dabeisteht warum.")


# ------------------------------------------------------- Der Musterabgleich selbst

@pytest.mark.parametrize("muster,pfad,erwartet", [
    ("welten.*.art", "welten.markstadt.art", True),
    ("welten.*.art", "welten.altfurt.art", True),
    # Der Stern steht fuer GENAU EINEN Abschnitt. Liefe er ueber Punkte hinweg, traefe
    # das Muster auch tiefer liegende Felder - und spaerrte Dinge, die niemand sperren
    # wollte.
    ("welten.*.art", "welten.markstadt.tor.art", False),
    ("welten.*.art", "welten.art", False),
    ("laeden.miete-je-tag", "laeden.miete-je-tag", True),
    ("laeden.miete-je-tag", "laeden.miete-je-tag.extra", False),
    ("muenzhaus.katalog.*.preis", "muenzhaus.katalog.kuerbishut.preis", True),
    ("muenzhaus.katalog.*.preis", "muenzhaus.katalog.kuerbishut.gegenstaende", False),
    # [K6] Ein Muster trifft auch die Eintraege SEINER Liste - der Manager fuehrt sie als
    # farben[0], farben[1]. Sonst stuende der Bestandsschutz an keinem Eintrag.
    ("muenzhaus.kosmetik.posten.*.farben",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.farben[0]", True),
    ("muenzhaus.kosmetik.posten.*.farben",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.farben[12]", True),
    ("muenzhaus.kosmetik.posten.*.farben",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.farben", True),
    # Die Gegenrichtung: nur die Stelle in eckigen Klammern darf folgen. farbe ist nicht
    # farben, und ein Eintrag eines ANDEREN Schluessels bleibt draussen.
    ("muenzhaus.kosmetik.posten.*.farbe",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.farben[0]", False),
    ("muenzhaus.kosmetik.posten.*.farben",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.verblassen[0]", False),
    ("muenzhaus.kosmetik.posten.*.farben",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.farben[x]", False),
    ("muenzhaus.kosmetik.posten.*.farben",
     "muenzhaus.kosmetik.posten.feuerwerk-goldstern.farben[0].name", False),
])
def test_musterabgleich(muster, pfad, erwartet):
    assert fs.passt_muster(muster, pfad) is erwartet


# Ein Eintrag je leerem Abschnitt, so wie der Installer ihn auf dem Server schreibt.
BEISPIEL_LEERE_ABSCHNITTE = """
figuren:
  werkzeugschmied:
    welt: altfurt
    ort: [96, -54, 23, 90]
    beruf: toolsmith
    typ: plains
    name: "Werkzeugschmied Konrad"
    menue: schmied-werkzeug
    plausch: "Guten Tag|Schon wieder stumpf?"
"""


def test_leerer_abschnitt_steht_in_der_vorlage_wirklich_leer():
    """Sonst nimmt die Ausnahme einen Abschnitt aus, der Felder HAT - und ein Sperrmuster,
    das dort nichts trifft, bliebe stumm gruen."""
    katalog = _leere_abschnitte()
    vorlage = _leer_in_der_vorlage()
    assert katalog, "leere-abschnitte ist leer - dann prueft diese Probe nichts"
    assert katalog == vorlage, (
        "leere-abschnitte im Katalog und die leeren Abschnitte (name: {}) der Vorlage "
        "weichen ab: nur Katalog " + ", ".join(sorted(katalog - vorlage))
        + "; nur Vorlage " + ", ".join(sorted(vorlage - katalog)))


def test_leerer_abschnitt_beispiel_deckt_jeden_ab():
    beispiel = {eintrag["pfad"][0] for eintrag
                in ya.felder_nach_pfad(BEISPIEL_LEERE_ABSCHNITTE).values()}
    assert _leere_abschnitte() <= beispiel


def test_figuren_standort_gesperrt_namen_frei():
    """Der Block figuren: Orte gesperrt, Namen, Berufe, Typen und Plausch frei."""
    felder = ya.felder_nach_pfad(BEISPIEL_LEERE_ABSCHNITTE)
    gesperrt = sorted(p for p in felder if fs.sperrgrund(p))
    assert gesperrt == ["figuren.werkzeugschmied.ort[0]", "figuren.werkzeugschmied.ort[1]",
                        "figuren.werkzeugschmied.ort[2]", "figuren.werkzeugschmied.ort[3]",
                        "figuren.werkzeugschmied.welt"], gesperrt
    for frei in ("name", "beruf", "typ", "plausch", "menue"):
        assert fs.sperrgrund("figuren.werkzeugschmied." + frei) is None, frei


# Der Block gedenken, wie der Installer ihn aus config-altfurt.yml schreibt [F18].
BEISPIEL_GEDENKEN = """
gedenken:
  welt: altfurt
  tafeln:
    t1: [-8, -58, -55, 270]
  sockel:
    s1: { ort: [8, -51, -79], drehung: 180, inschrift: [8, -52, -77, 0] }
  vorlagen:
    wilhelm: { datei: statue_wilhelm_seefahrer, figur: "Wilhelm der Seefahrer" }
  statue-preis: 750000
  erstatten-bei-ablehnung: true
"""


def test_gedenken_plaetze_gesperrt_preise_frei():
    """Tafel- und Sockelplaetze bis ins Blatt gesperrt, Preis und Erstattung frei [F18]."""
    for pfad in ("gedenken.tafeln.t1", "gedenken.tafeln.t1[0]", "gedenken.sockel.s1.ort",
                 "gedenken.sockel.s1.ort[0]", "gedenken.sockel.s1.drehung",
                 "gedenken.sockel.s1.inschrift", "gedenken.sockel.s1.inschrift[3]"):
        assert fs.sperrgrund(pfad), pfad
    for frei in ("gedenken.statue-preis", "gedenken.erstatten-bei-ablehnung"):
        assert fs.sperrgrund(frei) is None, frei
    felder = ya.felder_nach_pfad(BEISPIEL_GEDENKEN)
    offen = sorted(p for p in felder if not fs.sperrgrund(p))
    assert offen == ["gedenken.erstatten-bei-ablehnung", "gedenken.statue-preis"], offen


def test_jede_plugin_tabelle_ist_verortet_oder_begruendet():
    """Die Tafel der TABELLEN [43g]: wie die der Abschnitte, nur fuer die Datenbank.

    Gelesen wird Datenbank.java des Plugins. Jede dort angelegte Tabelle steht in
    tabellen-seiten (mit einer Seite, die es gibt) oder in tabellen-ohne-seite (mit Grund) -
    und nicht in beiden. Ein Eintrag fuer eine Tabelle, die es nicht gibt, faellt ebenfalls auf.
    """
    quelle = (VORLAGE.parents[4] / "daten" / "src" / "main" / "java" / "de" / "freimarken"
              / "daten" / "Datenbank.java")
    if not quelle.is_file():
        pytest.skip("Das Plugin liegt nicht in diesem Baum: " + str(quelle))
    tabellen = set(re.findall(r"CREATE\s+TABLE(?:\s+IF\s+NOT\s+EXISTS)?\s+`?(\w+)",
                              quelle.read_text(encoding="utf-8")))
    assert len(tabellen) > 50, "die Tabellen wurden nicht gefunden: " + str(sorted(tabellen))
    mit = fs.katalog().get("tabellen-seiten") or {}
    ohne = fs.katalog().get("tabellen-ohne-seite") or {}
    assert not set(mit) & set(ohne), "in beiden Listen: " + ", ".join(sorted(set(mit) & set(ohne)))
    vergessen = sorted(tabellen - set(mit) - set(ohne))
    assert not vergessen, (
        "Diese Tabellen des Plugins stehen weder in tabellen-seiten noch in tabellen-ohne-seite "
        "(app/assets/freimarken_felder.yml): " + ", ".join(vergessen))
    erfunden = sorted((set(mit) | set(ohne)) - tabellen)
    assert not erfunden, "Tabellen im Katalog, die es nicht gibt: " + ", ".join(erfunden)
    seitenschluessel = {seite["schluessel"] for seite in fs.seiten()}
    for tabelle, seite in mit.items():
        assert seite in seitenschluessel, tabelle + " nennt eine Seite, die es nicht gibt: " + seite
    for tabelle, grund in ohne.items():
        assert str(grund).strip(), tabelle + " steht ohne Begruendung da"


# ------------------------------------------------------- [Q45] Seiten mit eigener Datei

def _eigene_dateien() -> list[dict]:
    return [s for s in fs.seiten() if s.get("datei")]


def test_45q_seite_mit_eigener_datei_deckt_deren_abschnitte_genau():
    """Die Gegner-Seite liest gegner.yml: jeder Abschnitt der ausgelieferten Datei steht in
    ihren bloecken, und kein Block ist erfunden - beide Richtungen."""
    seiten = _eigene_dateien()
    assert [s["schluessel"] for s in seiten] == ["gegner"]
    for s in seiten:
        name = Path(s["datei"]).name
        datei = VORLAGE.parent / name
        assert datei.is_file(), name
        oben = set(yaml.safe_load(datei.read_text(encoding="utf-8")).keys())
        assert set(map(str, s["bloecke"])) == oben, name


def test_45q_eigene_datei_liegt_unter_plugins_freimarken():
    for s in _eigene_dateien():
        assert s["datei"].startswith("plugins/Freimarken/") and ".." not in s["datei"]
        assert fs.datei_der_seite(s) == s["datei"]
    assert fs.datei_der_seite(fs.seite("wirtschaft")) == fs.PFAD_CONFIG


def _gegner_server(tmp_path):
    basis = tmp_path / "45q-seite"
    (basis / "plugins" / "Freimarken").mkdir(parents=True)
    (basis / "plugins" / "Freimarken" / "gegner.yml").write_bytes(
        (VORLAGE.parent / "gegner.yml").read_bytes())
    (basis / fs.PFAD_CONFIG).write_text("an: true\n", encoding="utf-8")
    return type("S", (), {"base_path": str(basis), "id": 1, "name": "45q"})()


def test_45q_gegner_seite_zeigt_die_datei_und_schreibt_nur_sie(tmp_path):
    """Die Seite liest gegner.yml (auch Felder in Flow-Zeilen), nichts ist gesperrt, und
    Speichern schreibt NUR gegner.yml - die config.yml bleibt byte-gleich."""
    server = _gegner_server(tmp_path)
    inhalt = fs.felder_der_seite(server, "gegner")
    pfade = {f["pfad"] for g in inhalt["gruppen"] for f in g["felder"]}
    for pfad in ("leine", "arten.gorm.topf", "arten.gorm.attribute.max_health",
                 "welten.hochwald.grauschatten.abklingzeit-minuten",
                 "beute.gorm.zeilen.zahn.gewicht"):
        assert pfad in pfade, pfad
    assert not [f["pfad"] for g in inhalt["gruppen"] for f in g["felder"] if f["gesperrt"]]
    datei = fs.datei_der_seite(fs.seite("gegner"))
    vorher = (Path(server.base_path) / fs.PFAD_CONFIG).read_bytes()
    ergebnis = fs.speichere(server, {"arten.gorm.topf": "1400"}, datei=datei)
    assert ergebnis["geschrieben"]
    neu = yaml.safe_load((Path(server.base_path) / datei).read_text(encoding="utf-8"))
    assert neu["arten"]["gorm"]["topf"] == 1400
    assert (Path(server.base_path) / fs.PFAD_CONFIG).read_bytes() == vorher
