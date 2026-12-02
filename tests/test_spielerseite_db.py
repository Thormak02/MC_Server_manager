"""Der Zugang des Managers zur Spielerseite: weisse Liste, kein DDL, kein Kennwort.

Die Tabellen legt spielerseite/schema.py an; der Manager schreibt nur DML, und nur in
die Tabellen, deren Schreiber er ist (Vertrag Abschnitt 3). Der echte Riegel ist das
Datenbankkonto - die Liste hier macht einen Programmfehler frueh und deutsch sichtbar.
"""
from __future__ import annotations

import re
from pathlib import Path

import pytest

import shop_attrappe as sa

DIENST = Path("app/services/spielerseite_db_service.py")
SHOP_DIENSTE = (Path("app/services/shop_service.py"), Path("app/services/shop_takt_service.py"))


@pytest.mark.parametrize("satz", [
    "SELECT nummer FROM bestellungen",
    "SELECT b.nummer FROM bestellungen b LEFT JOIN bestellstand s ON s.nummer = b.nummer",
    "SELECT spieler, stufe, bis FROM mitglieder_spiegel",
])
def test_lesen_auf_der_liste_geht(satz):
    from app.services import spielerseite_db_service as sdb

    assert sdb.pruefe_satz(satz, schreiben=False) == satz


@pytest.mark.parametrize("satz,schreiben", [
    ("CREATE TABLE x (a INT)", True),
    ("DROP TABLE bestellstand", True),
    ("ALTER TABLE shop_sortiment ADD b INT", True),
    ("UPDATE bestellungen SET mail = 'x'", True),          # die Tabelle der SEITE
    ("DELETE FROM bestellungen", True),
    ("INSERT INTO sitzungen (a) VALUES (1)", True),         # nicht auf der Liste
    ("SELECT * FROM sitzungen", False),
    ("SELECT nummer FROM bestellungen; DROP TABLE bestellstand", False),
    ("UPDATE bestellstand SET zustand = 'x'", False),       # Schreiben ueber den Leseweg
    ("SELECT nummer FROM bestellstand", True),              # Lesen ueber den Schreibweg
    ("SELECT 1", False),                                    # nennt keine Tabelle
    ("SELECT a FROM bestellstand WHERE nummer IN (SELECT b FROM spieler)", False),
])
def test_alles_andere_wird_abgewiesen(satz, schreiben):
    from app.services import spielerseite_db_service as sdb

    with pytest.raises(sdb.SpielerseiteDbFehler):
        sdb.pruefe_satz(satz, schreiben=schreiben)


def test_ein_verbotener_satz_in_einer_liste_schreibt_auch_die_anderen_nicht(monkeypatch):
    from app.services import spielerseite_db_service as sdb

    engine = sa.baue_seite(monkeypatch)
    with pytest.raises(sdb.SpielerseiteDbFehler):
        sdb.schreibe_alle([
            ("INSERT INTO mitglieder_spiegel (spieler, stufe, bis) VALUES ('a', 'b', 'c')",
             {}),
            ("DELETE FROM bestellungen", {}),
        ])
    assert sa.zeilen(engine, "SELECT spieler FROM mitglieder_spiegel") == []


def test_ein_zustandswechsel_gilt_nur_aus_dem_erwarteten_zustand(monkeypatch):
    from app.services import spielerseite_db_service as sdb

    engine = sa.baue_seite(monkeypatch)
    with engine.begin() as verbindung:
        verbindung.exec_driver_sql(
            "INSERT INTO bestellstand VALUES ('FM-ABCDEFGH', 'eingegangen', NULL, NULL, ?)",
            (sa.zeit_text(),))

    assert sdb.wechsle_zustand("FM-ABCDEFGH", "bezahlt", "freigeschaltet") is False
    assert sdb.wechsle_zustand("FM-ABCDEFGH", "eingegangen", "bezahlt") is True
    assert sdb.wechsle_zustand("FM-ABCDEFGH", "eingegangen", "bezahlt") is False, \
        "ein zweiter Takt wechselt nicht noch einmal"
    zeile = sa.zeilen(engine, "SELECT zustand, bezahlt_am FROM bestellstand")[0]
    assert zeile["zustand"] == "bezahlt" and zeile["bezahlt_am"] is not None
    with pytest.raises(sdb.SpielerseiteDbFehler):
        sdb.wechsle_zustand("FM-ABCDEFGH", "bezahlt", "irgendwas")


# ------------------------------------------------------------------ Zugang

def _zugangsdatei(tmp_path, monkeypatch, inhalt: str):
    from app.services import spielerseite_db_service as sdb

    pfad = tmp_path / "manager_zugang.properties"
    pfad.write_text(inhalt, encoding="utf-8", newline=chr(10))
    monkeypatch.setattr(sdb, "pfad_zugang", lambda: pfad)


def test_der_zugang_kommt_aus_der_datei_und_nennt_kein_kennwort(tmp_path, monkeypatch):
    from app.services import spielerseite_db_service as sdb

    _zugangsdatei(tmp_path, monkeypatch, chr(10).join((
        "# Zugang des Managers",
        "url=jdbc:mariadb://127.0.0.1:3306/spielerseite",
        "url.test=jdbc:mariadb://127.0.0.1:3306/spielerseite_test",
        "benutzer: spielerseite_manager",
        "passwort=geheim=mit=gleich",
    )))

    zugang = sdb.lies_zugang()
    probe = sdb.lies_zugang(test=True)

    assert (zugang.schema, zugang.benutzer, zugang.passwort) == (
        "spielerseite", "spielerseite_manager", "geheim=mit=gleich")
    assert probe.schema == "spielerseite_test"
    assert "geheim" not in repr(zugang) and "geheim" not in str(zugang)


def test_das_testschema_muss_auf_test_enden(tmp_path, monkeypatch):
    from app.services import spielerseite_db_service as sdb

    _zugangsdatei(tmp_path, monkeypatch, chr(10).join((
        "url=jdbc:mariadb://127.0.0.1:3306/spielerseite",
        "url.test=jdbc:mariadb://127.0.0.1:3306/spielerseite",
        "benutzer=m", "passwort=p")))

    with pytest.raises(sdb.SpielerseiteDbFehler, match="_test"):
        sdb.lies_zugang(test=True)


def test_ohne_datei_gibt_es_einen_deutschen_satz(tmp_path, monkeypatch):
    from app.services import spielerseite_db_service as sdb

    monkeypatch.setattr(sdb, "pfad_zugang", lambda: tmp_path / "fehlt.properties")
    with pytest.raises(sdb.SpielerseiteDbFehler, match="manager_zugang.properties"):
        sdb.lies_zugang()


def test_der_fehlersatz_nennt_das_kennwort_nicht():
    from app.services import spielerseite_db_service as sdb

    zugang = sdb.Zugang("127.0.0.1", 3306, "spielerseite", "m", "streng-geheim")
    fehler = RuntimeError("(1045, \"Access denied for user 'm' using password streng-geheim\")")
    satz = sdb._satz_zum_fehler(fehler, zugang)
    assert "streng-geheim" not in satz and "weist den Zugang" in satz
    unbekannt = sdb._satz_zum_fehler(ValueError("mysql://m:streng-geheim@h"), zugang)
    assert "streng-geheim" not in unbekannt and "ValueError" in unbekannt


class _Treiberfehler(Exception):
    """Wie pymysql: die MariaDB-Nummer als erstes Argument."""


@pytest.mark.parametrize("ursprung", [
    _Treiberfehler(1213, "Deadlock found when trying to get lock; try restarting transaction"),
    _Treiberfehler(1205, "Lock wait timeout exceeded; try restarting transaction"),
    _Treiberfehler(1213, "ohne Wort"),                       # nur die Nummer
    RuntimeError("Deadlock found when trying to get lock"),  # nur das Wort
    RuntimeError("Lock wait timeout exceeded"),
])
def test_ein_deadlock_hat_einen_eigenen_satz(ursprung):
    """Punkt 21: 1213 (Deadlock) und 1205 (Wartefrist einer Sperre) sind keine
    unerreichbare und keine stumme Datenbank - die Transaktion ist zurueckgerollt, und ein
    neuer Versuch ist sicher. Ohne eigenen Zweig hiess es 'nicht erreichbar'."""
    from sqlalchemy.exc import OperationalError

    from app.services import spielerseite_db_service as sdb

    zugang = sdb.Zugang("127.0.0.1", 3306, "spielerseite", "m", "geheim")
    fehler = (OperationalError("UPDATE bestellstand ...", {}, ursprung)
              if isinstance(ursprung, _Treiberfehler) else ursprung)

    satz = sdb._satz_zum_fehler(fehler, zugang)

    assert satz == ("Die Datenbank 127.0.0.1:3306/spielerseite hat den Satz wegen einer "
                    "gleichzeitigen Aenderung zurueckgerollt - geschrieben ist nichts, und "
                    "ein neuer Versuch ist sicher.")


def test_ein_anderer_betriebsfehler_bleibt_nicht_erreichbar():
    """Gegenrichtung zu Punkt 21: Eine abgerissene Verbindung (2013) ist kein Deadlock."""
    from sqlalchemy.exc import OperationalError

    from app.services import spielerseite_db_service as sdb

    zugang = sdb.Zugang("127.0.0.1", 3306, "spielerseite", "m", "geheim")
    fehler = OperationalError("SELECT ...", {}, _Treiberfehler(
        2013, "Lost connection to MySQL server during query"))
    assert sdb._satz_zum_fehler(fehler, zugang) == (
        "Die Datenbank 127.0.0.1:3306/spielerseite ist nicht erreichbar (OperationalError).")


def test_url_test_netz_ist_ein_zweiter_probenzugang(tmp_path, monkeypatch):
    """Punkt 18: Das Einrichtungsskript schreibt url.test.netz fuer Proben von einem
    anderen Rechner. Der Manager bietet ihn neben url.test an; die Probe am echten
    Testschema nimmt den ersten, der antwortet. Der Betriebszugang bleibt url."""
    from app.services import spielerseite_db_service as sdb

    _zugangsdatei(tmp_path, monkeypatch, chr(10).join((
        "url=jdbc:mariadb://127.0.0.1:3306/spielerseite",
        "url.test=jdbc:mariadb://127.0.0.1:3306/spielerseite_test",
        "url.test.netz=jdbc:mariadb://datenrechner:3306/spielerseite_test",
        "benutzer=m", "passwort=p")))

    zugaenge = sdb.lies_testzugaenge()

    assert [(z.host, z.schema) for z in zugaenge] == [
        ("127.0.0.1", "spielerseite_test"), ("datenrechner", "spielerseite_test")]
    assert sdb.lies_zugang().host == "127.0.0.1" and sdb.lies_zugang().schema == "spielerseite"


def test_auch_url_test_netz_muss_auf_test_enden(tmp_path, monkeypatch):
    """Punkt 18: JEDER Probenzugang besteht den Riegel. Ein url.test.netz auf das
    Betriebsschema ist eine Absage - kein Kandidat, den man still ueberspringt."""
    from app.services import spielerseite_db_service as sdb

    _zugangsdatei(tmp_path, monkeypatch, chr(10).join((
        "url=jdbc:mariadb://127.0.0.1:3306/spielerseite",
        "url.test=jdbc:mariadb://127.0.0.1:3306/spielerseite_test",
        "url.test.netz=jdbc:mariadb://datenrechner:3306/spielerseite",
        "benutzer=m", "passwort=p")))

    with pytest.raises(sdb.SpielerseiteDbFehler, match="url.test.netz"):
        sdb.lies_testzugaenge()


# ------------------------------------------------------------------ Quelltext

def test_kein_modell_fuer_die_tabellen_der_seite():
    """create_all legte sonst stumme Doppeltabellen in der Manager-SQLite an."""
    fremde = ("shop_einstellungen", "shop_sortiment", "bestellungen", "bestellstand",
              "mitglieder_spiegel", "freischaltungen", "gutscheine")
    for pfad in Path("app/models").glob("*.py"):
        quelle = pfad.read_text(encoding="utf-8")
        for name in re.findall(r"__tablename__\s*=\s*\"([a-z_]+)\"", quelle):
            assert name not in fremde, pfad.name + " modelliert " + name


def test_der_dienst_kennt_kein_ddl_und_keinen_orm_weg():
    quelle = DIENST.read_text(encoding="utf-8")
    for verboten in ("declarative_base(", "__tablename__", "metadata.create_all(",
                     "sessionmaker(", "relationship("):
        assert verboten not in quelle, verboten


def test_jeder_plugin_zugriff_der_shopdienste_ist_ein_select():
    """Ins Plugin schreibt der Manager nie - der Weg dorthin ist die Konsole."""
    gesehen = 0
    for pfad in SHOP_DIENSTE:
        quelle = pfad.read_text(encoding="utf-8")
        for anfang in re.findall(r"fdb\.frage\(\s*server,\s*\"([^\"]*)", quelle):
            assert anfang.upper().startswith("SELECT "), anfang
            gesehen += 1
    assert gesehen >= 1, "kein Aufruf gefunden - dann trifft das Muster nicht"


# ------------------------------------------------------------------ echte Anlage

@pytest.fixture
def testzugang():
    """Der erste Probenzugang, der auf SELECT 1 antwortet - url.test auf dem
    Datenbankrechner, url.test.netz von einem anderen (Punkt 18). Uebersprungen wird nur,
    wenn es keine Datei gibt oder KEINER antwortet; ein Zugang auf ein Schema ohne _test
    ist eine Absage (rot), kein Ueberspringen."""
    from sqlalchemy import text

    from app.services import spielerseite_db_service as sdb

    if not sdb.pfad_zugang().is_file():
        pytest.skip("keine manager_zugang.properties auf diesem Rechner")
    letzter = ""
    for zugang in sdb.lies_testzugaenge():
        try:
            with sdb._engine(zugang).connect() as verbindung:
                verbindung.execute(text("SELECT 1"))
        except Exception as fehler:  # noqa: BLE001 - der naechste Kandidat
            letzter = repr(zugang) + ": " + type(fehler).__name__
            continue
        yield zugang
        return
    sdb.verwirf_alles()
    pytest.skip("kein Probenzugang antwortet (" + letzter + ")")


def test_gegen_das_echte_testschema(monkeypatch, testzugang):
    """Nur gegen ein Schema auf _test, und nur mit Zeilen, die die Probe selbst anlegt."""
    from app.services import spielerseite_db_service as sdb

    zugang = testzugang
    assert zugang.schema.endswith("_test")
    monkeypatch.setattr(sdb, "_engine_holen", lambda: (sdb._engine(zugang), zugang))
    nummer = "FM-ZZZZZZZZ"
    sdb.schreibe("DELETE FROM bestellstand WHERE nummer = :n", {"n": nummer})
    try:
        sdb.schreibe("INSERT INTO bestellstand (nummer, zustand, bezahlt_am, "
                     "freigeschaltet_am, geaendert_am) VALUES (:n, 'eingegangen', NULL, "
                     "NULL, :j)", {"n": nummer, "j": sdb.fuer_datenbank()})
        assert sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt") is True
        assert sdb.wechsle_zustand(nummer, "eingegangen", "bezahlt") is False
    finally:
        sdb.schreibe("DELETE FROM bestellstand WHERE nummer = :n", {"n": nummer})
        sdb.verwirf_alles()
