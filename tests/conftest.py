import importlib

import pytest
from fastapi.testclient import TestClient


@pytest.fixture()
def client(tmp_path, monkeypatch):
    db_path = tmp_path / "test.db"
    monkeypatch.setenv("MCSM_DATABASE_URL", f"sqlite:///{db_path}")
    monkeypatch.setenv("MCSM_SECRET_KEY", "test-secret")
    monkeypatch.setenv("MCSM_INITIAL_SUPERADMIN_USERNAME", "admin")
    monkeypatch.setenv("MCSM_INITIAL_SUPERADMIN_PASSWORD", "admin123!")
    monkeypatch.setenv("MCSM_INGAME_RESTART_DELAY_SECONDS", "1")
    monkeypatch.setenv(
        "MCSM_INGAME_RESTART_WARNING_MESSAGE",
        "Server restartet in {seconds} Sekunden durch /restart.",
    )
    monkeypatch.setenv("MCSM_PROVISIONING_OFFLINE_MODE", "true")
    monkeypatch.setenv("MCSM_CSRF_PROTECTION_ENABLED", "false")
    # Die Proben des Wikis zaehlen Seiten; die Startseiten legt der Start hier nicht an
    # (geprueft wird importiere_beim_start in test_wiki_team direkt).
    monkeypatch.setenv("MCSM_WIKI_STARTSEITEN_IMPORTIEREN", "false")

    import app.core.config as config

    config.get_settings.cache_clear()

    import app.db.session as db_session
    import app.db.init_db as init_db
    import app.services.process_service as process_service
    import app.services.schedule_service as schedule_service
    import app.services.sleep_proxy_service as sleep_proxy_service
    import app.main as main_module

    importlib.reload(db_session)
    importlib.reload(init_db)
    # process_service / sleep_proxy_service halten SessionLocal/engine als
    # Modul-Referenz (Autostart-Thread, Sleep-Proxy, Idle-Monitor). Ohne Reload
    # zeigt diese Referenz auf die DB des ersten Tests -> spaetere Tests laufen
    # gegen ein veraltetes Schema ("no such column"). Reload bindet sie an die
    # frische Test-DB.
    importlib.reload(process_service)
    # schedule_service gehoert in dieselbe Liste: der Lifespan ruft sync_all_jobs(), das
    # ueber die Modulreferenz SessionLocal laeuft. Ohne Reload fragte es die ECHTE
    # Entwicklungs-DB ab statt der Test-DB - aufgefallen, als scheduled_jobs eine neue
    # Spalte bekam und jeder Test mit "no such column" abbrach.
    importlib.reload(schedule_service)
    importlib.reload(sleep_proxy_service)
    importlib.reload(main_module)

    with TestClient(main_module.app) as test_client:
        yield test_client


def pytest_configure(config):
    config.addinivalue_line(
        "markers",
        "real_wake: dieser Test prueft request_wake selbst und bekommt deshalb den "
        "echten Weckpfad statt der Sicherheits-Attrappe",
    )
    config.addinivalue_line(
        "markers",
        "echte_einrichtung: dieser Test will die Freimarken-Einrichtung wirklich "
        "anstossen (Gradle-Bau und winget) und bekommt deshalb keine Attrappe",
    )
    config.addinivalue_line(
        "markers",
        "echter_meldeweg: dieser Test prueft die Stelle, die wirklich mit Postfach "
        "oder ntfy spricht, und ersetzt sie selbst",
    )
    config.addinivalue_line(
        "markers",
        "echte_karte: dieser Test ruft den Haken und den Takt der Karte (BlueMap) selbst "
        "und ersetzt Modrinth und die Konsole",
    )


@pytest.fixture(autouse=True)
def _nie_wirklich_karte(monkeypatch, request):
    """Sicherheitsnetz: keine Probe holt BlueMap von Modrinth oder schreibt in einen
    Serverordner, nur weil sie einen Freimarken-Server startet (Haken in start_server),
    und der Planer-Takt der Karte laeuft nie von selbst.

    Wer den echten Weg pruefen will, markiert seine Probe mit ``@pytest.mark.echte_karte``.
    """
    mitschrift: dict = {"vor_dem_start": [], "planer": 0}
    if request.node.get_closest_marker("echte_karte"):
        return mitschrift
    from app.services import bluemap_service

    def nur_merken(db, server):
        mitschrift["vor_dem_start"].append(getattr(server, "id", None))

    def nur_planer_merken():
        mitschrift["planer"] += 1

    monkeypatch.setattr(bluemap_service, "vor_dem_start", nur_merken)
    monkeypatch.setattr(bluemap_service, "planer_takt", nur_planer_merken)
    return mitschrift


@pytest.fixture(autouse=True)
def _nie_wirklich_einrichten(monkeypatch, request):
    """Sicherheitsnetz: keine Probe darf die echte Freimarken-Einrichtung anstossen.

    ``freimarken_einrichtung_service.starte`` oeffnet einen Faden, der ``:paper:jar``
    ueber Gradle auf der Netzfreigabe baut (Frist 900 s) und ``winget install
    MariaDB.Server`` ruft (Frist 1200 s). Angestossen wird er von jedem POST auf
    /servers/create mit ``freimarken_enabled`` - und genau das tut eine Probe, die bloss
    pruefen will, ob die Markierung bis an die Zeile kommt.

    GEFUNDEN AM 22.11.2026, nachdem die Anschlusszeile in provisioning.py dazukam: Der
    volle Probenlauf hat danach echte Gradle-Laeufe und eine winget-Installation
    gestartet. Dieselbe Begruendung wie beim Netz gegen Serverstarts darunter - nur ist
    der Schaden hier groesser, denn der Faden schreibt in dasselbe
    ``freimarken/paper/build``, das ein paralleler Bau benutzt.

    Wer den echten Weg pruefen will, markiert seine Probe mit
    ``@pytest.mark.echte_einrichtung``.
    """
    if request.node.get_closest_marker("echte_einrichtung"):
        return []

    angestossen: list[int] = []

    from app.services import freimarken_einrichtung_service

    def nur_merken(server_id: int) -> bool:
        angestossen.append(int(server_id))
        return True

    monkeypatch.setattr(freimarken_einrichtung_service, "starte", nur_merken)
    return angestossen


@pytest.fixture(autouse=True)
def _never_really_start_a_server(monkeypatch, request):
    """Sicherheitsnetz: kein Test darf einen echten Serverstart ausloesen.

    ``sleep_proxy_service.request_wake`` startet absichtlich einen Hintergrund-Thread,
    der ``process_service.start_server`` ruft (Modpack-Install, Java-Prep, Popen).
    Erreicht ein Test diesen Pfad - z.B. ueber eine Join-Pruefung auf einem Server mit
    ``sleep_enabled`` -, laeuft der Thread weiter, waehrend das Fixture die Test-DB
    schon abgeraeumt hat: "no such table: servers" aus einem fremden Thread, sporadisch
    und schwer zu finden. Schlimmer noch koennte er bei einem Fixture-Server mit
    gueltigem Startbefehl tatsaechlich einen Prozess starten.

    Wer den echten Pfad pruefen will, markiert seinen Test mit
    ``@pytest.mark.real_wake``.
    """
    if request.node.get_closest_marker("real_wake"):
        return []

    gerufen: list[int] = []

    def _fake_request_wake(server_id):
        gerufen.append(int(server_id))
        return True, "Start angestossen (Test-Attrappe)"

    from app.services import sleep_proxy_service

    monkeypatch.setattr(sleep_proxy_service, "request_wake", _fake_request_wake,
                        raising=False)
    return gerufen


@pytest.fixture(autouse=True)
def _nie_wirklich_melden(monkeypatch, request):
    """Sicherheitsnetz: keine Probe schickt eine echte Mail, eine echte ntfy-Meldung
    oder laesst den Shop-Takt aus dem Planer laufen.

    Der Takt wird im lifespan beim Planer eingetragen, und den faehrt JEDE client-Probe
    (TestClient). Ab Werk ist er aus - dieses Netz haelt ihn trotzdem aus dem Planer
    heraus, damit eine Probe, die ihn einschaltet, nicht nebenbei einen zweiten Lauf
    bekommt. Wer shop_takt_service.takt() pruefen will, ruft es direkt.

    Ersetzt werden GENAU die zwei Stellen, die nach aussen sprechen
    (_smtp_senden, _ntfy_senden), und der Faden der Testknoepfe. Alles darueber
    laeuft wirklich, und was hinausginge, steht in der zurueckgegebenen Mitschrift -
    VOR dem Aufruf mitgeschrieben, damit auch ein Wurf danach sichtbar bliebe.

    Wer die echte Stelle pruefen will, markiert seine Probe mit
    @pytest.mark.echter_meldeweg und ersetzt smtplib bzw. urllib selbst.
    """
    mitschrift: dict = {"mail": [], "ntfy": [], "planer": 0, "faden": []}
    from app.services import meldung_service, shop_takt_service

    # Der Zwischenwert fuer das Menue und der letzte Bericht sind Modulzustand. Ohne das
    # Zuruecksetzen zeigte eine FREMDE Probe nach einer Shop-Probe "Bestellungen (2)".
    monkeypatch.setattr(shop_takt_service, "_ZWISCHENWERT", None)
    monkeypatch.setattr(shop_takt_service, "_LETZTER_BERICHT", None)
    monkeypatch.setattr(shop_takt_service, "_MAIL_WARTET", {})
    if request.node.get_closest_marker("echter_meldeweg"):
        return mitschrift

    def nur_mail_merken(host, port, verfahren, benutzer, kennwort, nachricht):
        mitschrift["mail"].append(nachricht)

    def nur_ntfy_merken(server, rumpf, token):
        mitschrift["ntfy"].append({"server": server, "rumpf": rumpf, "token": token})

    def nur_planer_merken():
        mitschrift["planer"] += 1

    monkeypatch.setattr(meldung_service, "_smtp_senden", nur_mail_merken)
    monkeypatch.setattr(meldung_service, "_ntfy_senden", nur_ntfy_merken)
    monkeypatch.setattr(meldung_service, "_starte_faden", mitschrift["faden"].append)
    monkeypatch.setattr(shop_takt_service, "planer_takt", nur_planer_merken)
    from app.services import bundesprojekte_takt_service

    monkeypatch.setattr(bundesprojekte_takt_service, "planer_takt", nur_planer_merken)
    # Die Spieler-Auskunft laeuft alle 3 s - ohne dieses Netz in JEDER client-Probe.
    from app.services import ki_spieler_takt_service

    monkeypatch.setattr(ki_spieler_takt_service, "planer_takt", nur_planer_merken)
    # Die Mails zum Konto der Spielerseite alle 5 s.
    from app.services import seitenmail_service

    monkeypatch.setattr(seitenmail_service, "planer_takt", nur_planer_merken)
    seitenmail_service.zuruecksetzen()
    # Die Zahlungen alle 3 s - und nie ein Aufruf bei PayPal. Die Proben von PayPal Checkout
    # setzen ihre eigene Attrappe ein (tests/paypal_attrappe.py).
    from app.services import paypal_service, zahlung_takt_service

    def nie_paypal(methode, url, kopf, rumpf):
        raise AssertionError("Aufruf bei PayPal in einer Probe: " + methode + " " + url)

    monkeypatch.setattr(zahlung_takt_service, "planer_takt", nur_planer_merken)
    monkeypatch.setattr(paypal_service, "_senden", nie_paypal)
    zahlung_takt_service.zuruecksetzen()
    return mitschrift


@pytest.fixture(autouse=True)
def _nie_die_betriebsdatenbank_der_seite(monkeypatch):
    """Sicherheitsnetz: keine Probe erreicht das Betriebsschema der Spielerseite.

    ``spielerseite_db_service`` liest seinen Zugang aus
    ``data/spielerseite/manager_zugang.properties`` - auf dem Serverrechner liegt dort
    der ECHTE Zugang. Eine Probe, die die Shop-Seite oeffnet, ohne ihre Attrappe
    einzusetzen, schriebe sonst die Werksvorgabe in das Sortiment des Betriebs.

    Ersetzt wird ``_engine_holen``: Die Attrappe (tests/shop_attrappe.py) setzt dort ihre
    eigene Engine ein, die Probe gegen das Testschema einen Zugang aus ``url.test``.
    """
    from app.services import spielerseite_db_service as sdb

    def abgesagt():
        raise sdb.SpielerseiteDbFehler(
            "In Proben gibt es keinen Betriebszugang zur Spielerseite - die Probe setzt "
            "ihre Attrappe ein (tests/shop_attrappe.py).")

    monkeypatch.setattr(sdb, "_engine_holen", abgesagt)


@pytest.fixture(autouse=True)
def _nie_wirklich_betrieb(monkeypatch):
    """Sicherheitsnetz [40a]: keine Probe zieht einen echten Abzug oder schickt eine
    Servermeldung, nur weil sie eine Sicherung anlegt, ein Jar ablegt oder einen Server
    starten/stoppen laesst.

    * ``datenbanksicherung_service._zugang_spielerseite`` -> None: Auf dem Serverrechner
      liegt in data/spielerseite der ECHTE Zugang; jede Vollsicherung eines
      Freimarken-Servers zoege sonst einen Abzug des Betriebsschemas.
    * ``betrieb_service.sichere_vor_jarwechsel`` -> nur merken: sonst ein echter Abzug
      der Plugin-Datenbank vor jedem ``lege_jar_ab`` einer Probe.
    * ``betrieb_service._starte_meldefaden`` -> nur merken: ein echter Faden ueberlebte
      die Probe.
    * ``betrieb_service.maybe_loesche_alte_logs`` -> nichts: Der Leerlauftakt liefe
      sonst gegen data/logs des Rechners, auf dem die Proben laufen.
    * ``betrieb_service.drehe_log`` -> nichts: Ein Proxystart in einer Probe drehte
      sonst die echte velocity.log in data/logs [Pruefer 40].

    Wer den echten Weg pruefen will, setzt in seiner Probe das Original wieder ein
    (``betrieb_service.ORIGINAL``).
    """
    from app.services import betrieb_service, datenbanksicherung_service

    mitschrift: dict = {"jar": [], "meldung": []}
    monkeypatch.setattr(datenbanksicherung_service, "_zugang_spielerseite", lambda: None)

    def jar_merken(neues_jar, *, server=None, altes_jar=None):
        mitschrift["jar"].append((neues_jar, getattr(server, "id", None), altes_jar))
        return ""

    def meldung_merken(titel, text, ereignis=None):
        mitschrift["meldung"].append((titel, text))

    monkeypatch.setattr(betrieb_service, "sichere_vor_jarwechsel", jar_merken)
    monkeypatch.setattr(betrieb_service, "_starte_meldefaden", meldung_merken)
    monkeypatch.setattr(betrieb_service, "maybe_loesche_alte_logs", lambda: None)
    monkeypatch.setattr(betrieb_service, "drehe_log", lambda pfad: None)
    return mitschrift


@pytest.fixture(autouse=True)
def _keine_op_wache_im_hintergrund(monkeypatch):
    """Sicherheitsnetz: der Lifespan startet die Op-Wache des Managers nicht als Faden.

    ``global_access_service.starte_waechter`` startet einen Faden, der einmal je Minute
    JEDEN Server der gerade geltenden Datenbank fragt und einem fehlenden festen Operator
    ein ``op <name>`` schickt - ueber ``process_service``, also ueber das, was die gerade
    laufende Probe dort eingesetzt hat. Der Faden endet nie: Von der ersten client-Probe
    gestartet, lief er bis zum Ende des ganzen Laufs und schrieb in eine FREMDE Probe,
    wann immer seine Minute in sie fiel (02.12.2026: test_shop_takt fand ein fremdes
    ``op ...`` vor der Freischaltung, in einem von zwei ganzen Laeufen; die Datei allein
    war gruen). Die Wache selbst pruefen die Proben in test_global_access.py ohne Faden
    (pruefe_server, erzwinge_op).

    Ersetzt wird nur der Start, nicht der Aufruf im Lifespan: Zurueck kommt, wie oft er
    die Wache starten wollte - test_global_access.py haelt, dass er es weiter tut.
    """
    from app.services import global_access_service

    gestartet: list[str] = []
    monkeypatch.setattr(global_access_service, "starte_waechter",
                        lambda: gestartet.append("starte_waechter"))
    return gestartet


@pytest.fixture(autouse=True)
def _keine_echte_bauseite(monkeypatch, tmp_path):
    """[E41] Kein Probenstart spielt die echte Altfurt-Lieferung (data/altfurt/) ein:
    Sonst liefe altfurt_einspielen.py gegen jeden Probeserver mit Freimarken-Jar. Die
    Proben der Bauseite geben ihren Ordner selbst an."""
    from app.services import live_start_service

    monkeypatch.setattr(live_start_service, "bauseite_ordner",
                        lambda: tmp_path / "41e-keine-bauseite")
    monkeypatch.setattr(live_start_service, "protokoll_datei",
                        lambda: tmp_path / "41e-live-start.log")
    # [S48] Das Codegeheimnis nie im ECHTEN data/ anlegen, und kein Probenstart legt es
    # in einen Serverordner (die Proben in test_code_geheimnis.py rufen den Schritt selbst).
    from app.services import code_geheimnis_service

    monkeypatch.setattr(code_geheimnis_service, "ablage_datei",
                        lambda: tmp_path / "s48-daten" / "freimarken" / "code.geheimnis")
    monkeypatch.setattr(code_geheimnis_service, "seiten_zugang",
                        lambda: tmp_path / "s48-daten" / "spielerseite" / "zugang.properties")
    monkeypatch.setattr(live_start_service, "code_geheimnis_vor_dem_start",
                        lambda server: [])
    # [Merge 41] Die Ausgabe des Skripts ging sonst ins ECHTE data/logs.
    monkeypatch.setattr(live_start_service, "_bauseite_protokoll",
                        lambda ausgabe: (tmp_path / "41e-bauseite.log").write_text(
                            ausgabe, encoding="utf-8"))
