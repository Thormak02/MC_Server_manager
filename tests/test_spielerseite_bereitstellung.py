"""Die Bereitstellung der Spielerseite durch den Manager (spielerseite_bereitstellung_service)."""
from __future__ import annotations

import json
import subprocess
from pathlib import Path

import pytest

from app.services import spielerseite_bereitstellung_service as B

REPO = Path(__file__).resolve().parents[1]
STAND_A = "a" * 40
STAND_B = "b" * 40
# Vor dem Netz unten gemerkt: die echte Funktion, fuer die eine Probe, die sie braucht.
ECHTER_SCHEMALAUF = B.lege_spielschema_an


@pytest.fixture(autouse=True)
def _kein_echter_schemalauf(monkeypatch):
    """Keine Probe startet Gradle oder Java: Ab Werk scheitert der SchemaLauf hier, damit
    die Proben des Wartens den alten Weg sehen. Wer ihn braucht, setzt ihn selbst."""
    aufrufe = []
    monkeypatch.setattr(B, "lege_spielschema_an",
                        lambda **kw: aufrufe.append(kw) or (1, "SchemaLauf: Probe"))
    return aufrufe


@pytest.fixture
def ablage(tmp_path, monkeypatch):
    monkeypatch.setattr(B, "stand_datei", lambda: tmp_path / "bereitstellung.json")
    monkeypatch.setattr(B, "protokoll_datei", lambda: tmp_path / "logs" / "bereitstellung.log")
    return tmp_path


def test_repo_stand_liest_ref_gepackt_und_losgeloest(tmp_path):
    git = tmp_path / ".git"
    (git / "refs" / "heads").mkdir(parents=True)
    (git / "HEAD").write_text("ref: refs/heads/main\n", encoding="utf-8")
    (git / "refs" / "heads" / "main").write_text(STAND_A + "\n", encoding="utf-8")
    assert B.repo_stand(tmp_path) == STAND_A
    (git / "refs" / "heads" / "main").unlink()
    (git / "packed-refs").write_text("# pack-refs\n" + STAND_B + " refs/heads/main\n",
                                     encoding="utf-8")
    assert B.repo_stand(tmp_path) == STAND_B
    (git / "HEAD").write_text(STAND_A + "\n", encoding="utf-8")
    assert B.repo_stand(tmp_path) == STAND_A
    assert B.repo_stand(tmp_path / "fehlt") is None


@pytest.mark.parametrize("stand, letzter, erwartet", [
    (STAND_A, {}, True),
    (STAND_A, {"stand": STAND_B, "ergebnis": 0}, True),
    (STAND_A, {"stand": STAND_A, "ergebnis": 0}, False),
    (STAND_A, {"stand": STAND_A, "ergebnis": 1}, True),
    (None, {}, False),
])
def test_faellig_nach_neuem_stand_oder_gescheitertem_lauf(stand, letzter, erwartet):
    assert B.faellig(stand, letzter) is erwartet


def test_dieser_prozess_ist_nicht_system():
    """Gemessen, nicht vorgegeben: Proben und Entwicklung laufen nie als SYSTEM - dort
    legt die Bereitstellung kein Windows-Konto an."""
    assert B.laeuft_als_system() is False


class _Faden:
    gestartet: list = []
    ziele: list = []

    def __init__(self, *, target, args, daemon, name):
        self.target = target
        self.args = args

    def start(self):
        _Faden.gestartet.append(self.args)
        _Faden.ziele.append(self.target)


@pytest.fixture
def faden(monkeypatch):
    _Faden.gestartet = []
    _Faden.ziele = []
    monkeypatch.setattr(B.threading, "Thread", _Faden)
    monkeypatch.setattr(B, "repo_stand", lambda repo=None: STAND_A)
    return _Faden.gestartet


def test_ohne_system_geschieht_beim_start_nichts(ablage, faden, monkeypatch):
    monkeypatch.setattr(B, "laeuft_als_system", lambda: False)
    assert B.starte_beim_managerstart() is False
    assert faden == []


def test_als_system_mit_neuem_stand_im_hintergrund(ablage, faden, monkeypatch):
    monkeypatch.setattr(B, "laeuft_als_system", lambda: True)
    assert B.starte_beim_managerstart() is True
    assert faden == [(STAND_A,)]
    assert _Faden.ziele == [B.stelle_im_hintergrund_bereit]
    # Derselbe Stand nach einem gelungenen Lauf: nichts mehr zu tun.
    B.stand_datei().write_text(json.dumps({"stand": STAND_A, "ergebnis": 0}), encoding="utf-8")
    assert B.starte_beim_managerstart() is False
    assert len(faden) == 1


def test_einstellung_aus_schaltet_die_bereitstellung_ab(ablage, faden, monkeypatch):
    monkeypatch.setattr(B, "laeuft_als_system", lambda: True)
    monkeypatch.setattr(B.get_settings(), "spielerseite_bereitstellen", False)
    assert B.starte_beim_managerstart() is False
    assert faden == []


@pytest.mark.parametrize("code, gemeldet", [(0, False), (1, True)])
def test_ausfuehren_haelt_das_ergebnis_fest_und_meldet_ein_scheitern(ablage, monkeypatch,
                                                                     code, gemeldet):
    aufrufe = []

    def lauf(befehl, **kw):
        aufrufe.append(befehl)
        kw["stdout"].write("Ausgabe des Skripts\n")
        return subprocess.CompletedProcess(befehl, code)

    meldungen = []
    from app.services import meldung_service

    monkeypatch.setattr(B.subprocess, "run", lauf)
    monkeypatch.setattr(meldung_service, "melde",
                        lambda titel, inhalt, **kw: meldungen.append(titel) or (True, ""))
    assert B.fuehre_aus(STAND_A) == code
    assert aufrufe[0][-2:] == ["-File", str(B.skript())]
    assert "-NonInteractive" in aufrufe[0]
    festgehalten = json.loads(B.stand_datei().read_text(encoding="utf-8"))
    assert festgehalten["stand"] == STAND_A and festgehalten["ergebnis"] == code
    assert B.protokoll_datei().read_text(encoding="utf-8") == "Ausgabe des Skripts\n"
    assert (meldungen == ["Spielerseite: Bereitstellung gescheitert"]) is gemeldet
    # Ein gescheiterter Lauf ist beim naechsten Start wieder faellig.
    assert B.faellig(STAND_A, B.letzter_lauf()) is gemeldet


@pytest.mark.parametrize("code, nachgezogen", [(0, False), (1, True), (124, True), (-1, False)])
def test_nur_ein_gescheiterter_lauf_zieht_nach(monkeypatch, code, nachgezogen):
    """-1 heisst: ein anderer Lauf haelt das Schloss - der zieht selbst nach."""
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None, **kw: code)
    gezogen = []
    monkeypatch.setattr(B, "ziehe_nach", lambda stand, **kw: gezogen.append(stand) or 0)
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 0)
    B.stelle_im_hintergrund_bereit(STAND_A)
    assert (gezogen == [STAND_A]) is nachgezogen


@pytest.mark.parametrize("antworten, wartezeiten", [([1, 1, 0], 2), ([1] * 99, 15)])
def test_der_erste_lauf_wartet_auf_die_tabellen_aber_nicht_ewig(monkeypatch, antworten,
                                                               wartezeiten):
    """Sonst meldete jedes Update mit neuen Tabellen erst einmal ein Scheitern."""
    folge = iter(antworten)
    gewartet = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda pfad, protokoll, *argumente:
                        next(folge) if argumente == ("-NurPruefen",) else 1 / 0)
    monkeypatch.setattr(B, "frische_auf", lambda: gewartet.append("aufgefrischt") or 0)
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None, **kw: gewartet.append("bereit") or 0)
    B.stelle_im_hintergrund_bereit(STAND_A, warte=gewartet.append)
    assert gewartet == ["aufgefrischt"] + [60] * wartezeiten + ["bereit"]


@pytest.mark.parametrize("antworten, erwartet", [
    ([0], ["bereit"]),
    ([1, 0], ["-NurAuffrischen", 60, "bereit"]),
])
def test_fehlen_die_tabellen_startet_die_seite_sofort_neu(ablage, monkeypatch, antworten,
                                                           erwartet):
    """Fund 10.12.2026: Nach dem Update lief 16 Minuten der alte Prozess mit den neuen
    Vorlagen - die Navigation nannte /wiki, der alte Code kannte es nicht (404). Stehen die
    Tabellen schon, startet nur die ganze Bereitstellung die Seite neu (kein doppelter
    Neustart); sonst frischt sie EIN Lauf mit -NurAuffrischen sofort auf, in ein eigenes
    Protokoll, und danach wird wie bisher gewartet."""
    folge = iter(antworten)
    ablauf = []
    protokolle = []

    def lauf(pfad, protokoll, *argumente):
        if argumente == ("-NurPruefen",):
            return next(folge)
        assert pfad == REPO / "scripts" / "spielerseite_bereitstellen.ps1"
        protokolle.append(protokoll.name)
        ablauf.append(argumente[0])
        return 0

    monkeypatch.setattr(B, "_fuehre_skript_aus", lauf)
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None, **kw: ablauf.append("bereit") or 0)
    B.stelle_im_hintergrund_bereit(STAND_A, warte=ablauf.append)
    assert ablauf == erwartet
    assert protokolle == ["spielerseite-auffrischen.log"] * erwartet.count("-NurAuffrischen")


def test_auffrischen_laesst_einem_laufenden_lauf_den_vortritt(monkeypatch):
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 1 / 0)
    assert B._schloss.acquire(blocking=False)
    try:
        assert B.frische_auf() == -1
    finally:
        B._schloss.release()


def test_skript_kennt_nur_auffrischen_ohne_datenbank_und_caddy():
    text = (REPO / "scripts" / "spielerseite_bereitstellen.ps1").read_text(encoding="utf-8")
    assert "[switch]$NurAuffrischen," in text
    teil = text[text.index("if ($NurAuffrischen) {"):text.index("function Neues-Kennwort")]
    assert teil.index("& $steuerung -Was stoppen") < teil.index("& $startSkript -NurEinrichten")
    assert teil.index("finally {") < teil.index("& $steuerung -Was starten")
    for fremd in ("$datenbank", "Caddy", "$kennwort", "Register-ScheduledTask"):
        assert fremd not in teil, fremd
    assert teil.rstrip().endswith("exit 0" + chr(10) + "}")


def test_nachzug_fragt_nur_bis_die_tabellen_stehen_dann_einmal_bereitstellen(ablage,
                                                                           monkeypatch):
    """Die Tabellen des Spielservers kommen erst mit seinem naechsten Start; bis dahin nur
    das Datenbankskript mit -NurPruefen (es schreibt nichts, die Seite laeuft), danach EINE
    ganze Bereitstellung. Die Erwartungen sind feste Werte, nicht die geprueften Funktionen."""
    ergebnisse = iter([1, 1, 0])
    skripte = []

    def lauf(pfad, protokoll, *argumente):
        skripte.append((pfad, protokoll.name, argumente))
        return next(ergebnisse)

    bereitgestellt = []
    gewartet = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lauf)
    monkeypatch.setattr(B, "fuehre_aus",
                        lambda stand=None, **kw: bereitgestellt.append((stand, kw)) or 7)
    assert B.ziehe_nach(STAND_A, warte=gewartet.append) == 7
    assert gewartet == [15 * 60] * 3
    datenbank = REPO / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"
    assert skripte == [(datenbank, "spielerseite-datenbank-nachzug.log", ("-NurPruefen",))] * 3
    assert bereitgestellt == [(STAND_A, {"aus_dem_nachzug": True})]


def test_skript_bekommt_seine_argumente_hinter_dem_pfad(ablage, monkeypatch):
    aufrufe = []
    monkeypatch.setattr(B.subprocess, "run", lambda befehl, **kw: aufrufe.append(befehl)
                        or subprocess.CompletedProcess(befehl, 0))
    ziel = REPO / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"
    assert B._fuehre_skript_aus(ziel, ablage / "nachzug.log", "-NurPruefen") == 0
    assert aufrufe[0][-3:] == ["-File", str(ziel), "-NurPruefen"]
    assert B._fuehre_skript_aus(ziel, ablage / "nachzug.log") == 0
    assert aufrufe[1][-2:] == ["-File", str(ziel)]


@pytest.mark.parametrize("nachzug", [False, True])
def test_meldung_verspricht_nur_was_noch_kommt(ablage, monkeypatch, nachzug):
    """Nach dem Lauf aus dem Nachzug endet der Faden - die Meldung darf dann keine weitere
    Pruefung in 15 Minuten ankuendigen."""
    from app.services import meldung_service

    texte = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a, **kw: 1)
    monkeypatch.setattr(meldung_service, "melde",
                        lambda titel, inhalt, **kw: texte.append(inhalt) or (True, ""))
    assert B.fuehre_aus(STAND_A, aus_dem_nachzug=nachzug) == 1
    assert len(texte) == 1
    assert ("alle 15 Minuten" in texte[0]) is (not nachzug)
    assert "naechsten Start" in texte[0]


def test_das_skript_gibt_es_und_der_start_ruft_die_bereitstellung():
    """Regel mit Anschluss: Der Start des Managers ruft sie, und das Skript liegt da."""
    assert B.skript() == REPO / "scripts" / "spielerseite_bereitstellen.ps1"
    assert B.datenbank_skript() == REPO / "spielerseite" / "skripte" / "datenbank_einrichten.ps1"
    assert B.skript().is_file() and B.datenbank_skript().is_file()
    start = (REPO / "app" / "main.py").read_text(encoding="utf-8")
    assert "spielerseite_bereitstellung_service.starte_beim_managerstart()" in start
    update = (REPO / "scripts" / "deploy_from_github.ps1").read_text(encoding="utf-8")
    assert "spielerseite_neustarten" not in update and "-NurEinrichten" not in update


# ------------------------------------------------- Das Spielschema ohne Spielserver


def test_fehlende_tabellen_legt_der_manager_selbst_an_und_stellt_sofort_bereit(
        monkeypatch, _kein_echter_schemalauf):
    """Fund 11.12.2026: 29 Tabellen fehlten seit Tagen, weil nur das Plugin beim Start des
    Spielservers sie anlegte. Jetzt legt der Faden sie selbst an - kein Auffrischen, kein
    Warten, und das Ergebnis steht vorn im Bereitstellungsprotokoll."""
    ablauf = []
    # -NurPruefen scheitert, bis der SchemaLauf gelaufen ist - danach steht alles.
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda pfad, protokoll, *argumente:
                        (0 if ablauf else 1) if argumente == ("-NurPruefen",) else 1 / 0)
    monkeypatch.setattr(B, "lege_spielschema_an",
                        lambda **kw: ablauf.append(("schema", kw)) or (0, "Schema vorher 80, nachher 107"))
    monkeypatch.setattr(B, "frische_auf", lambda: ablauf.append("aufgefrischt") or 0)
    monkeypatch.setattr(B, "fuehre_aus",
                        lambda stand=None, **kw: ablauf.append(("bereit", stand, kw)) or 0)
    monkeypatch.setattr(B, "ziehe_nach", lambda *a, **kw: 1 / 0)
    B.stelle_im_hintergrund_bereit(STAND_A, warte=ablauf.append)
    assert [s if isinstance(s, str) else s[0] for s in ablauf] == ["schema", "bereit"]
    assert ablauf[0][1] == {}
    vorspann = ablauf[1][2]["vorspann"]
    assert vorspann.startswith("==> Spielschema ohne Spielserver anlegen (SchemaLauf)")
    assert "    Schema vorher 80, nachher 107" in vorspann
    assert "Code 0" in vorspann


def test_scheitert_der_schemalauf_bleibt_es_beim_warten(monkeypatch, _kein_echter_schemalauf):
    folge = iter([1, 1, 0])
    ablauf = []
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda pfad, protokoll, *argumente:
                        next(folge) if argumente == ("-NurPruefen",) else 1 / 0)
    monkeypatch.setattr(B, "frische_auf", lambda: ablauf.append("aufgefrischt") or 0)
    monkeypatch.setattr(B, "fuehre_aus",
                        lambda stand=None, **kw: ablauf.append(kw["vorspann"]) or 0)
    B.stelle_im_hintergrund_bereit(STAND_A, warte=ablauf.append)
    assert ablauf[:3] == ["aufgefrischt", 60, 60]
    assert "SchemaLauf: Probe" in ablauf[3] and "gescheitert" in ablauf[3]
    # Nur EIN SchemaLauf im Vorlauf: das Warten gilt dann dem Spielserver.
    assert _kein_echter_schemalauf == [{}]


def test_vorspann_steht_vor_der_ausgabe_des_skripts(ablage, monkeypatch):
    def lauf(befehl, **kw):
        kw["stdout"].write("Ausgabe des Skripts\n")
        return subprocess.CompletedProcess(befehl, 0)

    monkeypatch.setattr(B.subprocess, "run", lauf)
    assert B.fuehre_aus(STAND_A, vorspann="==> Spielschema\n\n") == 0
    assert (B.protokoll_datei().read_text(encoding="utf-8")
            == "==> Spielschema\n\nAusgabe des Skripts\n")


def test_nachzug_versucht_den_schemalauf_ohne_neuen_bau(ablage, monkeypatch):
    aufrufe = []
    # -NurPruefen geht erst durch, nachdem der zweite SchemaLauf gelungen ist.
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 0 if len(aufrufe) == 2 else 1)
    monkeypatch.setattr(B, "lege_spielschema_an",
                        lambda **kw: aufrufe.append(kw) or ((0, "Schema vorher 80, nachher 107")
                                                            if len(aufrufe) == 2 else (1, "x")))
    bereit = []
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None, **kw: bereit.append(kw) or 0)
    assert B.ziehe_nach(STAND_A, warte=lambda s: None) == 0
    assert aufrufe == [{"bauen": False}] * 2
    assert bereit[0]["aus_dem_nachzug"] is True
    assert "nachher 107" in bereit[0]["vorspann"]


def test_nachzug_gibt_nicht_auf_wenn_nur_der_schemalauf_gelingt(ablage, monkeypatch):
    """Gegenleser Runde 35: SchemaLauf hebt nur das Spielschema; fehlt etwas im
    Spielprobenschema, scheitert -NurPruefen weiter. Dann wird NICHT bereitgestellt (das
    scheiterte und beendete den Faden), sondern weiter alle 15 Minuten gefragt."""
    monkeypatch.setattr(B, "_fuehre_skript_aus", lambda *a: 1)
    monkeypatch.setattr(B, "lege_spielschema_an",
                        lambda **kw: (0, "Schema vorher 107, nachher 107"))
    bereit = []
    monkeypatch.setattr(B, "fuehre_aus", lambda stand=None, **kw: bereit.append(kw) or 1)
    runden = []

    def warte(sekunden):
        runden.append(sekunden)
        if len(runden) > 4:
            raise StopIteration

    with pytest.raises(StopIteration):
        B.ziehe_nach(STAND_A, warte=warte)
    assert bereit == []
    assert runden == [15 * 60] * 5


def test_schemalauf_wirft_nie(monkeypatch):
    from app.services import freimarken_einrichtung_service as fe

    monkeypatch.setattr(fe, "lege_schema_an", lambda db, **kw: 1 / 0)
    code, text = ECHTER_SCHEMALAUF()
    assert code == 1 and "ZeroDivisionError" in text


@pytest.fixture
def schemalauf(tmp_path, monkeypatch):
    """Ein nachgebauter SchemaLauf: kein Gradle, kein Java, keine echte Zugangsdatei."""
    from app.services import freimarken_einrichtung_service as fe

    jar = tmp_path / "libs" / "paper-0.1.0.jar"
    jar.parent.mkdir()
    jar.write_bytes(b"PK")
    zugang = tmp_path / "datenbank.properties"
    zugang.write_text("url=jdbc:mariadb://127.0.0.1:3306/freimarken\nbenutzer=fm\n"
                      "passwort=GEHEIM123\n", encoding="utf-8")
    heim = tmp_path / "jdk"
    gerufen = {"bau": 0, "befehle": []}
    antwort = {"code": 0, "stdout": "Schema vorher 80, nachher 107\n", "stderr": ""}

    def lauf(befehl, **kw):
        gerufen["befehle"].append((befehl, kw))
        return subprocess.CompletedProcess(befehl, antwort["code"], antwort["stdout"],
                                           antwort["stderr"])

    monkeypatch.setattr(fe, "baue_plugin",
                        lambda db: gerufen.__setitem__("bau", gerufen["bau"] + 1)
                        or (True, "Plugin gebaut: paper-0.1.0.jar"))
    monkeypatch.setattr(fe, "jar_pfad", lambda: jar)
    monkeypatch.setattr(fe, "PFAD_ZUGANG", zugang)
    monkeypatch.setattr(fe, "_java_heim", lambda db: str(heim))
    monkeypatch.setattr(fe.subprocess, "run", lauf)
    return fe, jar, zugang, heim, gerufen, antwort


def test_schemalauf_nach_vertrag(schemalauf):
    fe, jar, zugang, heim, gerufen, _ = schemalauf
    code, text = fe.lege_schema_an(None)
    assert code == 0
    assert gerufen["bau"] == 1
    befehl, kw = gerufen["befehle"][0]
    assert befehl == [str(heim / "bin" / "java.exe"), "-cp", str(jar),
                      "de.freimarken.daten.SchemaLauf", "--properties", str(zugang)]
    assert kw["timeout"] == fe.FRIST_SCHEMA and kw["stdin"] == subprocess.DEVNULL
    assert text == "Plugin gebaut: paper-0.1.0.jar\nSchema vorher 80, nachher 107"
    assert "GEHEIM123" not in text


def test_schemalauf_ohne_bau_und_mit_fehlerzeile(schemalauf):
    fe, _, _, _, gerufen, antwort = schemalauf
    antwort.update(code=1, stdout="", stderr="SchemaLauf: Sperre nicht frei\n")
    assert fe.lege_schema_an(None, bauen=False) == (1, "SchemaLauf: Sperre nicht frei")
    assert gerufen["bau"] == 0


def test_schemalauf_ohne_zugangsdatei_und_ohne_bau(schemalauf, monkeypatch, tmp_path):
    fe, _, zugang, _, gerufen, _ = schemalauf
    monkeypatch.setattr(fe, "PFAD_ZUGANG", tmp_path / "fehlt.properties")
    assert fe.lege_schema_an(None)[0] == 2
    assert gerufen["bau"] == 0   # ohne Datenbank des Plugins auch kein Bau
    monkeypatch.setattr(fe, "PFAD_ZUGANG", zugang)
    monkeypatch.setattr(fe, "baue_plugin", lambda db: (False, "Der Bau ist gescheitert"))
    assert fe.lege_schema_an(None) == (127, "Der Bau ist gescheitert")
    assert gerufen["befehle"] == []


def test_schemalauf_frist(schemalauf, monkeypatch):
    fe = schemalauf[0]

    def zu_lang(befehl, **kw):
        raise subprocess.TimeoutExpired(befehl, kw["timeout"])

    monkeypatch.setattr(fe.subprocess, "run", zu_lang)
    assert fe.lege_schema_an(None)[0] == 124
