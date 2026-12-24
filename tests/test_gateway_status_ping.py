"""Der Serverlisten-Ping muss vom gemeinten Server beantwortet werden.

Gemeldet wurde: in der Minecraft-Serverliste zeigen ALLE Eintraege dieselbe MOTD
("Universal-Lobby - alle Versionen und Modpacks"), alle 0/100, alle gruen - auch ein
Server, der nachweislich aus war.

Ursache war eine Verwechslung von Status-Ping und Join. Das Gateway schob beide in den
Velocity-Proxy, sobald der Zielserver ein Velocity-Backend ist. Velocity beantwortet einen
Ping wegen ``ping-passthrough = "DISABLED"`` aber SELBST - mit seiner eigenen MOTD und
``show-max-players``. Ein Ping braucht weder Forwarding noch Anmeldung; er darf den Server
direkt treffen, und dann steht in der Liste, was in dessen server.properties steht.

Zweiter Teil: ein Alias unter der eigenen Domain, zu dem es keinen Server gibt, fiel auf
die Default-Route und zeigte damit die MOTD der Lobby - ein Tippfehler sah aus wie ein
laufender Server.
"""

import socket
import threading
import time

import pytest

from app.services import mc_protocol as mp


def _handshake(hostname: str, next_state: int, port: int, protocol: int = 767) -> bytes:
    payload = (
        mp.encode_varint(0x00)
        + mp.encode_varint(protocol)
        + mp.encode_string(hostname)
        + int(port).to_bytes(2, "big")
        + mp.encode_varint(next_state)
    )
    return mp.encode_varint(len(payload)) + payload


class _Horcher:
    """Ein Socket, der eine Antwort schickt und merkt, was ankam."""

    def __init__(self, antwort: bytes):
        self.antwort = antwort
        self.empfangen: list[bytes] = []
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.sock.bind(("127.0.0.1", 0))
        self.sock.listen(1)
        self.port = self.sock.getsockname()[1]
        threading.Thread(target=self._bedienen, daemon=True).start()

    def _bedienen(self):
        try:
            conn, _ = self.sock.accept()
            self.empfangen.append(conn.recv(4096))
            conn.sendall(self.antwort)
            conn.close()
        except OSError:
            pass

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


@pytest.fixture
def gateway(monkeypatch):
    """Gateway mit zwei Zielen: dem Server selbst und dem Velocity-Proxy."""
    import app.services.gateway_service as gw
    import app.services.sleep_proxy_service as sp
    from app.services import process_service as ps

    monkeypatch.setattr(gw, "_glog", lambda *a, **k: None)
    monkeypatch.setattr(sp, "_log", lambda *a, **k: None)
    monkeypatch.setattr(ps, "is_running", lambda sid: True)

    server = _Horcher(b"ANTWORT-VOM-SERVER")
    velocity = _Horcher(b"ANTWORT-VON-VELOCITY")
    monkeypatch.setattr("app.services.proxy_service.is_running", lambda: True)

    routen = gw.GatewayRoutes(
        by_hostname={"26.3-paper": 9, "lobby": 7},
        default_server_id=7,
        internal_ports={9: server.port, 7: server.port},
        aliases=("26.3-paper", "lobby"),
        domain="mc.friedrich-dietrich.de",
        velocity_enabled=True,
        velocity_internal_port=velocity.port,
        velocity_backend_ids=frozenset({7, 9}),
    )
    monkeypatch.setattr(gw, "_current_routes", lambda: routen)

    port = sp.find_free_port()
    assert gw.start_gateway(port)
    try:
        yield {"port": port, "server": server, "velocity": velocity, "routen": routen}
    finally:
        gw.stop_gateway()
        server.close()
        velocity.close()


def _frage(port: int, hostname: str, next_state: int) -> bytes:
    conn = socket.create_connection(("127.0.0.1", port), timeout=5)
    try:
        conn.sendall(_handshake(hostname, next_state, port))
        time.sleep(0.5)
        try:
            return conn.recv(4096)
        except OSError:
            return b""
    finally:
        conn.close()


# ------------------------------------------------------- Der gemeldete Fehler

def test_ping_auf_einen_alias_beantwortet_der_server_selbst(gateway):
    """Sonst steht in der Liste die MOTD der Lobby statt der des Servers."""
    antwort = _frage(gateway["port"], "26.3-paper.mc.friedrich-dietrich.de",
                     mp.NEXT_STATE_STATUS)

    assert antwort == b"ANTWORT-VOM-SERVER"
    assert gateway["velocity"].empfangen == [], "Der Ping lief durch Velocity"


def test_join_auf_dasselbe_ziel_laeuft_weiterhin_ueber_velocity(gateway):
    """Ein JOIN muss ueber den Proxy - sonst trifft er das Backend ohne Forwarding
    und wird gekickt. Nur der Ping darf direkt gehen."""
    antwort = _frage(gateway["port"], "26.3-paper.mc.friedrich-dietrich.de",
                     mp.NEXT_STATE_LOGIN)

    assert antwort == b"ANTWORT-VON-VELOCITY"


def test_unbekannter_alias_zeigt_nicht_die_lobby(gateway):
    """Ein Tippfehler im Hostnamen sah bisher aus wie ein laufender Server."""
    antwort = _frage(gateway["port"], "1.21.11-spigot.mc.friedrich-dietrich.de",
                     mp.NEXT_STATE_STATUS)

    assert gateway["velocity"].empfangen == []
    assert gateway["server"].empfangen == []
    assert b"Netzwerk" in antwort, antwort[:120]


def test_blanke_domain_zeigt_weiterhin_die_netzwerk_motd(gateway):
    """Am Apex GEHOERT die Netzwerk-MOTD hin - das soll sich nicht aendern."""
    antwort = _frage(gateway["port"], "mc.friedrich-dietrich.de", mp.NEXT_STATE_STATUS)

    assert antwort == b"ANTWORT-VON-VELOCITY"


# ------------------------------------------------------- Routenentscheidung

@pytest.mark.parametrize("hostname,unbekannt", [
    ("26.3-paper.mc.friedrich-dietrich.de", False),   # bekannter Alias
    ("lobby.mc.friedrich-dietrich.de", False),
    ("mc.friedrich-dietrich.de", False),              # Apex
    ("gibtsnicht.mc.friedrich-dietrich.de", True),    # Tippfehler
    ("1.21.11-spigot.mc.friedrich-dietrich.de", True),  # Server ohne Gateway-Freigabe
    ("modlobby.mc.friedrich-dietrich.de", False),     # gehoert dem Hub
    ("vanlobby.mc.friedrich-dietrich.de", False),
    ("modlobby-9.mc.friedrich-dietrich.de", False),   # Per-Pack-Tag des Dispatchers
    ("fremde-domain.de", False),                      # nicht unsere Domain
    ("", False),
])
def test_unbekannter_alias_wird_erkannt(hostname, unbekannt):
    from app.services.gateway_service import GatewayRoutes, decide_route

    routen = GatewayRoutes(by_hostname={"26.3-paper": 9, "lobby": 7},
                           default_server_id=7, domain="mc.friedrich-dietrich.de")

    assert decide_route(hostname, 767, routen).alias_unbekannt is unbekannt


def test_ohne_domain_bleibt_alles_wie_vorher():
    """Ohne konfigurierte Domain gibt es kein 'unter unserer Domain' - also nie unbekannt."""
    from app.services.gateway_service import GatewayRoutes, decide_route

    routen = GatewayRoutes(by_hostname={"atm10": 2}, default_server_id=2, domain="")

    assert decide_route("irgendwas.fremd.de", 767, routen).alias_unbekannt is False
    assert decide_route("atm10.fremd.de", 767, routen).server_id == 2


def test_toter_zielport_antwortet_gar_nicht_statt_mit_muell(gateway, monkeypatch):
    """Im Status-Zustand ist Paket 0x00 die Status-ANTWORT.

    Ein Login-Disconnect dorthin liest der Client als Status-JSON ohne version/players -
    der Eintrag in der Serverliste ist danach kaputt statt ehrlich offline. Deshalb darf
    bei einem toten Port nichts gesendet werden.
    """
    import app.services.gateway_service as gw

    routen = gateway["routen"]
    tot = routen.internal_ports | {9: 1}   # Port 1: hier horcht niemand
    monkeypatch.setattr(gw, "_current_routes", lambda: gw.GatewayRoutes(
        by_hostname=routen.by_hostname, default_server_id=routen.default_server_id,
        internal_ports=tot, aliases=routen.aliases, domain=routen.domain,
        velocity_enabled=True, velocity_internal_port=routen.velocity_internal_port,
        velocity_backend_ids=routen.velocity_backend_ids))

    antwort = _frage(gateway["port"], "26.3-paper.mc.friedrich-dietrich.de",
                     mp.NEXT_STATE_STATUS)

    assert antwort == b"", f"Es kam etwas zurueck: {antwort[:60]!r}"


# ------------------------------------------- Die echte Adresse fuer Velocity [R66]

@pytest.mark.parametrize("hostname, protokoll", [
    ("26.3-paper.mc.friedrich-dietrich.de", 767),   # ausdruecklicher Alias
    ("mc.friedrich-dietrich.de", 776),              # blanke Domain, neuer Client
    ("vanlobby.mc.friedrich-dietrich.de", 767),     # interner Lobby-Alias
])
def test_velocity_bekommt_die_adresse_vor_dem_handshake(gateway, hostname, protokoll):
    """Fehlt die Zeile auf EINEM Weg, weist Velocity dort jeden Spieler ab."""
    conn = socket.create_connection(("127.0.0.1", gateway["port"]), timeout=5)
    try:
        eigener = conn.getsockname()[1]
        paket = _handshake(hostname, mp.NEXT_STATE_LOGIN, gateway["port"], protokoll)
        conn.sendall(paket)
        time.sleep(0.5)
    finally:
        conn.close()

    kopf = f"PROXY TCP4 127.0.0.1 127.0.0.1 {eigener} {gateway['port']}\r\n".encode()
    assert gateway["velocity"].empfangen == [kopf + paket]


def test_der_server_selbst_bekommt_keine_kopfzeile(gateway):
    """Ein Minecraft-Server laese sie als kaputtes Paket."""
    hostname = "26.3-paper.mc.friedrich-dietrich.de"
    _frage(gateway["port"], hostname, mp.NEXT_STATE_STATUS)

    assert gateway["server"].empfangen == [
        _handshake(hostname, mp.NEXT_STATE_STATUS, gateway["port"])]


class _Client:
    def __init__(self, von, nach):
        self.von, self.nach = von, nach

    def getpeername(self):
        if self.von is None:
            raise OSError("getrennt")
        return self.von

    def getsockname(self):
        return self.nach


@pytest.mark.parametrize("von, nach, zeile", [
    (("203.0.113.7", 50000), ("192.0.2.1", 25565),
     b"PROXY TCP4 203.0.113.7 192.0.2.1 50000 25565\r\n"),
    (("2001:db8::7", 50000, 0, 0), ("2001:db8::1", 25565, 0, 0),
     b"PROXY TCP6 2001:db8::7 2001:db8::1 50000 25565\r\n"),
    (("::ffff:203.0.113.7", 50000, 0, 0), ("::ffff:192.0.2.1", 25565, 0, 0),
     b"PROXY TCP4 203.0.113.7 192.0.2.1 50000 25565\r\n"),
    (None, ("192.0.2.1", 25565), b"PROXY TCP4 127.0.0.1 127.0.0.1 1 1\r\n"),
])
def test_adress_vorspann(von, nach, zeile):
    from app.services.sleep_proxy_service import adress_vorspann

    assert adress_vorspann(_Client(von, nach)) == zeile


def test_velocity_erwartet_die_kopfzeile_und_schreibt_die_adressen_mit():
    """Beide Haelften gehoeren zusammen: das Gateway schickt, Velocity liest."""
    from app.services import proxy_service

    toml = proxy_service.render_velocity_toml({"bind_port": 25605}, [], None)
    kopf, erweitert = toml.split("[advanced]", 1)

    assert "haproxy-protocol = true" in erweitert.split("[query]", 1)[0]
    assert "enable-player-address-logging = true" in kopf.split("[", 1)[0]
