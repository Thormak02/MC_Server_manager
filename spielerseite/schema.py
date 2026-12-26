"""Die eigenen Tabellen der Spielerseite - mit eigener Schrittliste, im EIGENEN Schema.

Sie stehen NICHT in ``Datenbank.SCHRITTE`` des Plugins (Plan 12b.6): Sonst legte das
Plugin sie an und versionierte sie, und der Datenbankbenutzer der Seite liesse sich nicht
mehr sauber per Schema abgrenzen. Das Muster ist aber dasselbe wie dort:

- Eine Stand-Tabelle ``schema_stand`` führt den höchsten erledigten Schritt.
- Beim Start läuft jeder Schritt ab Stand + 1, danach je Schritt eine Zeile in den Stand.
- Steht das Schema HÖHER als diese Fassung der Seite, wird nichts angefasst.
- Um Schritt und Standzeile liegt keine Transaktion (MariaDB schreibt DDL ohnehin sofort
  fest). Darum muss jeder Schritt einen zweiten Lauf überstehen: ``IF NOT EXISTS``.
- Ein alter Schritt wird nie geändert; eine Änderung ist ein neuer Schritt hinten.

Keine ORM-Modelle, kein ``create_all`` - nur diese Sätze.
"""
from __future__ import annotations

from datetime import datetime
from typing import Any, Protocol

from spielerseite.uhr import fuer_datenbank

STAND_ANLEGEN = """
CREATE TABLE IF NOT EXISTS schema_stand (
  schritt  INT         NOT NULL,
  erledigt DATETIME(3) NOT NULL,
  PRIMARY KEY (schritt)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
""".strip()

STAND_LESEN = "SELECT COALESCE(MAX(schritt), 0) AS stand FROM schema_stand"

STAND_SCHREIBEN = "INSERT INTO schema_stand (schritt, erledigt) VALUES (:schritt, :erledigt)"

SCHRITTE: tuple[str, ...] = (
    # Schritt 1: Sitzungen. Im Cookie steht ein zufälliges Token, hier NUR sein SHA-256.
    # Wer diese Tabelle liest (der Manager liest mit, Sicherungen liegen auf der NAS),
    # kann sich damit nicht anmelden.
    """
    CREATE TABLE IF NOT EXISTS sitzungen (
      token_hash  CHAR(64)    NOT NULL,
      spieler     CHAR(36)    NOT NULL,
      angelegt_am DATETIME(3) NOT NULL,
      zuletzt_am  DATETIME(3) NOT NULL,
      PRIMARY KEY (token_hash),
      KEY ix_sitzung_spieler (spieler)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 2: eingelöste Codes. Der Primärschlüssel auf dem Hash macht einen Code
    # einmalig, ohne dass die Seite in eine Tabelle des Plugins schreibt.
    """
    CREATE TABLE IF NOT EXISTS eingeloeste_codes (
      code_hash     CHAR(64)    NOT NULL,
      spieler       CHAR(36)    NOT NULL,
      eingeloest_am DATETIME(3) NOT NULL,
      PRIMARY KEY (code_hash)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritte 3 bis 7: der Shop ohne Abo (Plan 12b.7). Eine Tabelle, ein Schreiber - wer
    # welche schreibt, steht in eigene_tabellen.json; daraus entstehen die Datenbankrechte
    # (skripte/rechte_bausteine.ps1). Geld in Cent, Zeiten in naivem UTC.
    #
    # Schritt 3: die Einstellungen des Shops in EINER Zeile (schluessel = 'shop').
    # Schreiber: der Manager. fassung '' heißt: nur der Entwurf der Rechtstexte.
    """
    CREATE TABLE IF NOT EXISTS shop_einstellungen (
      schluessel          VARCHAR(16)  NOT NULL,
      offen               TINYINT      NOT NULL,
      paypal_link         VARCHAR(200) NOT NULL,
      qr_png              MEDIUMBLOB   NULL,
      qr_geaendert_am     DATETIME(3)  NULL,
      bearbeitungszeit    VARCHAR(80)  NOT NULL,
      monatskosten_cent   INT          NOT NULL,
      max_offene          INT          NOT NULL,
      kaffee_min_cent     INT          NOT NULL,
      kaffee_max_cent     INT          NOT NULL,
      fassung             VARCHAR(32)  NOT NULL,
      postfach_bereit     TINYINT      NOT NULL,
      betreiber_name      VARCHAR(120) NOT NULL,
      betreiber_anschrift VARCHAR(300) NOT NULL,
      betreiber_mail      VARCHAR(254) NOT NULL,
      betreiber_telefon   VARCHAR(40)  NOT NULL,
      geaendert_am        DATETIME(3)  NOT NULL,
      PRIMARY KEY (schluessel)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 4: das Sortiment. Schreiber: der Manager. rechte liest nur er.
    """
    CREATE TABLE IF NOT EXISTS shop_sortiment (
      artikel      VARCHAR(32)  NOT NULL,
      art          VARCHAR(16)  NOT NULL,
      name         VARCHAR(80)  NOT NULL,
      inhalt       VARCHAR(500) NOT NULL,
      preis_cent   INT          NOT NULL,
      goldmark     INT          NOT NULL,
      tage         INT          NOT NULL,
      stufe        VARCHAR(16)  NOT NULL,
      rechte       VARCHAR(300) NOT NULL,
      verschenkbar TINYINT      NOT NULL,
      aktiv        TINYINT      NOT NULL,
      reihenfolge  INT          NOT NULL,
      geaendert_am DATETIME(3)  NOT NULL,
      PRIMARY KEY (artikel)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 5: die Bestellungen - der Schnappschuss, den der Käufer gesehen hat.
    # Schreiber: die Seite, mit EINEM Satz (shop.EIGEN_BESTELLUNG_ANLEGEN). Die Nummer
    # zieht sie selbst ("FM-" und acht Zeichen); der Manager liest nur. rechte ist die
    # Kopie von shop_sortiment.rechte im selben Satz - die Seite gibt sie nie zurück, der
    # Manager schaltet danach frei, nicht nach dem Sortiment von später.
    """
    CREATE TABLE IF NOT EXISTS bestellungen (
      nummer                VARCHAR(16)  NOT NULL,
      spieler               CHAR(36)     NOT NULL,
      empfaenger            CHAR(36)     NOT NULL,
      empfaenger_name       VARCHAR(16)  NOT NULL,
      artikel               VARCHAR(32)  NOT NULL,
      art                   VARCHAR(16)  NOT NULL,
      name                  VARCHAR(80)  NOT NULL,
      inhalt                VARCHAR(500) NOT NULL,
      preis_cent            INT          NOT NULL,
      goldmark              INT          NOT NULL,
      tage                  INT          NOT NULL,
      stufe                 VARCHAR(16)  NOT NULL,
      rechte                VARCHAR(300) NOT NULL,
      mail                  VARCHAR(254) NOT NULL,
      fassung               VARCHAR(32)  NOT NULL,
      zustimmung_beginn     TINYINT      NOT NULL,
      zustimmung_erloeschen TINYINT      NOT NULL,
      zustimmung_alter      TINYINT      NOT NULL,
      angelegt_am           DATETIME(3)  NOT NULL,
      PRIMARY KEY (nummer),
      KEY ix_bestellungen_spieler (spieler)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 6: der Stand einer Bestellung. Schreiber: der Manager. Fehlt die Zeile, ist
    # die Bestellung "neu" (noch nicht gesehen).
    """
    CREATE TABLE IF NOT EXISTS bestellstand (
      nummer            VARCHAR(16) NOT NULL,
      zustand           VARCHAR(16) NOT NULL,
      bezahlt_am        DATETIME(3) NULL,
      freigeschaltet_am DATETIME(3) NULL,
      geaendert_am      DATETIME(3) NOT NULL,
      PRIMARY KEY (nummer)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 7: wer gerade Förderer oder Stifter ist - für die Abzeichen. Schreiber: der
    # Manager.
    """
    CREATE TABLE IF NOT EXISTS mitglieder_spiegel (
      spieler CHAR(36)    NOT NULL,
      stufe   VARCHAR(16) NOT NULL,
      bis     DATETIME(3) NOT NULL,
      PRIMARY KEY (spieler)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 8: Widerrufe und Kündigungen (vertrag.py). Schreiber: die Seite; der Manager
    # liest sie und bestätigt den Eingang. Je Bestellung und Art höchstens eine.
    """
    CREATE TABLE IF NOT EXISTS vertragserklaerungen (
      nummer         VARCHAR(16)  NOT NULL,
      art            VARCHAR(16)  NOT NULL,
      weise          VARCHAR(20)  NOT NULL,
      grund          VARCHAR(300) NOT NULL,
      zum            VARCHAR(10)  NOT NULL,
      name           VARCHAR(80)  NOT NULL,
      mail           VARCHAR(254) NOT NULL,
      eingegangen_am DATETIME(3)  NOT NULL,
      PRIMARY KEY (nummer, art)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 9: das Impressum - 'seite' (eigener Text) vor 'haupt' (Kopie der Hauptseite).
    # Schreiber: der Manager.
    """
    CREATE TABLE IF NOT EXISTS impressum (
      schluessel   VARCHAR(16)   NOT NULL,
      inhalt       VARCHAR(4000) NOT NULL,
      geaendert_am DATETIME(3)   NOT NULL,
      PRIMARY KEY (schluessel)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 10: Entbannungsantraege (entbannung.py). Schreiber: die Seite; der Manager
    # liest sie. strafe ist die Nummer des Banns in strafen (Spielschema) beim Eingang -
    # mit ihr hebt der Manager den Bann ueber /strafe aufheben auf. Keine Adresse.
    """
    CREATE TABLE IF NOT EXISTS entbannungsantraege (
      nummer         VARCHAR(16)   NOT NULL,
      spieler        CHAR(36)      NOT NULL,
      name           VARCHAR(16)   NOT NULL,
      strafe         BIGINT        NOT NULL,
      text           VARCHAR(2000) NOT NULL,
      eingegangen_am DATETIME(3)   NOT NULL,
      PRIMARY KEY (nummer),
      KEY ix_entbannung_spieler (spieler),
      KEY ix_entbannung_strafe (strafe)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 11: die Antwort auf einen Entbannungsantrag. Schreiber: der Manager. Fehlt
    # die Zeile, ist der Antrag offen.
    """
    CREATE TABLE IF NOT EXISTS entbannungsstand (
      nummer       VARCHAR(16)   NOT NULL,
      zustand      VARCHAR(16)   NOT NULL,
      antwort      VARCHAR(1000) NOT NULL,
      bearbeiter   VARCHAR(80)   NOT NULL,
      geaendert_am DATETIME(3)   NOT NULL,
      PRIMARY KEY (nummer)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritte 12 bis 14: die Auskunft (KI-Fragen, auskunft.py; Entwurf
    # docs/entwurf_ki_assistent.md 10.1, eingefroren). Die Seite hat keinen Schlüssel und
    # keinen HTTP-Client: Sie stellt Fragen ein, der Manager beantwortet sie.
    #
    # Schritt 12: die Fragen. Schreiber: die Seite, der Manager liest. Nummer wie
    # entbannung.neue_nummer. Nach 30 Tagen löscht der Takt die Zeile (aufraeumen.py).
    """
    CREATE TABLE IF NOT EXISTS ki_fragen (
      nummer      VARCHAR(16)  NOT NULL,
      spieler     CHAR(36)     NOT NULL,
      text        VARCHAR(500) NOT NULL,
      gestellt_am DATETIME(3)  NOT NULL,
      PRIMARY KEY (nummer),
      KEY ix_ki_fragen_spieler (spieler, gestellt_am),
      KEY ix_ki_fragen_zeit (gestellt_am)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 13: die Antworten. Schreiber: der Manager. Fehlt die Zeile, ist die Frage
    # offen. antwort ist leer außer bei 'beantwortet'; seiten sind bis zu 3 Wiki-Namen,
    # durch Komma getrennt, oder leer.
    """
    CREATE TABLE IF NOT EXISTS ki_antworten (
      nummer         VARCHAR(16)   NOT NULL,
      zustand        VARCHAR(16)   NOT NULL,
      antwort        VARCHAR(1500) NOT NULL,
      seiten         VARCHAR(200)  NOT NULL,
      beantwortet_am DATETIME(3)   NOT NULL,
      PRIMARY KEY (nummer)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 14: die Schalter und Grenzen (an, tagesgrenze, tagesgrenze_mitglied, pause).
    # Schreiber: der Manager. Fehlende Zeile = aus bzw. Vorgabe.
    """
    CREATE TABLE IF NOT EXISTS ki_einstellungen (
      schluessel   VARCHAR(40)  NOT NULL,
      wert         VARCHAR(200) NOT NULL,
      geaendert_am DATETIME(3)  NOT NULL,
      PRIMARY KEY (schluessel)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritte 15 bis 21: das Konto mit Mailadresse und Kennwort (konten.py, vorgaenge.py).
    #
    # Schritt 15: die Konten. Eine Zeile entsteht erst, wenn der Code aus der Mail eingegeben
    # ist - es gibt kein unbestätigtes Konto. spieler ist NULL, bis das Minecraft-Konto
    # verknüpft ist. Der Manager liest mit (Sicherung, Auskunft nach Art. 15); das Kennwort
    # steht darum in einer eigenen Tabelle, die er nicht lesen darf.
    """
    CREATE TABLE IF NOT EXISTS webkonten (
      konto          VARCHAR(32)  NOT NULL,
      mail           VARCHAR(254) NOT NULL UNIQUE,
      spieler        CHAR(36)     NULL UNIQUE,
      angelegt_am    DATETIME(3)  NOT NULL,
      verknuepft_am  DATETIME(3)  NULL,
      PRIMARY KEY (konto)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 16: das Kennwort als Argon2id-Hash (kennwort.py). Fehlt die Zeile, hat das
    # Konto (noch) keines - nach einer Wiederherstellung hilft "Passwort vergessen".
    """
    CREATE TABLE IF NOT EXISTS konto_kennwoerter (
      konto       VARCHAR(32)  NOT NULL,
      kennwort    VARCHAR(255) NOT NULL,
      geaendert_am DATETIME(3) NOT NULL,
      PRIMARY KEY (konto)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 17: die Sitzungen eines Kontos (sitzung.py). Sie lösen die Tabelle sitzungen
    # ab, die am Spieler hing.
    """
    CREATE TABLE IF NOT EXISTS konto_sitzungen (
      token_hash  CHAR(64)    NOT NULL,
      konto       VARCHAR(32) NOT NULL,
      geraet      VARCHAR(32) NOT NULL,
      angelegt_am DATETIME(3) NOT NULL,
      zuletzt_am  DATETIME(3) NOT NULL,
      PRIMARY KEY (token_hash),
      KEY ix_konto_sitzungen_konto (konto)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 18: die bestätigten Geräte. Ein Browser trägt EIN Token; nutzen ihn zwei
    # Konten, steht er zweimal hier - darum ist nicht der Hash der Schlüssel.
    """
    CREATE TABLE IF NOT EXISTS konto_geraete (
      geraet      VARCHAR(32) NOT NULL,
      token_hash  CHAR(64)    NOT NULL,
      konto       VARCHAR(32) NOT NULL,
      bezeichnung VARCHAR(60) NOT NULL,
      angelegt_am DATETIME(3) NOT NULL,
      zuletzt_am  DATETIME(3) NOT NULL,
      PRIMARY KEY (geraet),
      KEY ix_konto_geraete_token (token_hash),
      KEY ix_konto_geraete_konto (konto)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 19: die Vorgänge, die auf einen Code aus der Mail warten (vorgaenge.py). Der
    # Schlüssel ist der Hash des Tokens im Cookie: Ein Code gilt nur in dem Browser, der ihn
    # angefordert hat. zaehlt_fuer ist die Adresse ohne "+zusatz" (alles landet im selben
    # Postfach); auftrag ist leer, wenn keine Mail hinausgeht.
    """
    CREATE TABLE IF NOT EXISTS konto_vorgaenge (
      vorgang     CHAR(64)     NOT NULL,
      zweck       VARCHAR(16)  NOT NULL,
      mail        VARCHAR(254) NOT NULL,
      zaehlt_fuer VARCHAR(254) NOT NULL,
      konto       VARCHAR(32)  NOT NULL,
      kennwort    VARCHAR(255) NOT NULL,
      code_hash   CHAR(64)     NOT NULL,
      versuche    INT          NOT NULL,
      offen       TINYINT      NOT NULL,
      weiter      VARCHAR(300) NOT NULL,
      auftrag     VARCHAR(32)  NOT NULL,
      angelegt_am DATETIME(3)  NOT NULL,
      gueltig_bis DATETIME(3)  NOT NULL,
      PRIMARY KEY (vorgang),
      KEY ix_konto_vorgaenge_mail (zaehlt_fuer, angelegt_am),
      KEY ix_konto_vorgaenge_zeit (angelegt_am)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 20: die Mails, die der Manager schicken soll. Hier steht nur die Art, die
    # Adresse und der Code - den Text baut der Manager, so kann die Seite keinen freien Text
    # verschicken. Nach gueltig_bis sendet er nicht mehr, und die Seite löscht die Zeile.
    """
    CREATE TABLE IF NOT EXISTS mail_auftraege (
      auftrag     VARCHAR(32)  NOT NULL,
      art         VARCHAR(24)  NOT NULL,
      mail        VARCHAR(254) NOT NULL,
      code        VARCHAR(8)   NOT NULL,
      angelegt_am DATETIME(3)  NOT NULL,
      gueltig_bis DATETIME(3)  NOT NULL,
      PRIMARY KEY (auftrag),
      KEY ix_mail_auftraege_zeit (angelegt_am)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 21: was aus einem Auftrag wurde (gesendet, gescheitert). Schreiber: der
    # Manager. Fehlt die Zeile, ist die Mail noch nicht hinaus.
    """
    CREATE TABLE IF NOT EXISTS mail_stand (
      auftrag      VARCHAR(32) NOT NULL,
      zustand      VARCHAR(16) NOT NULL,
      versuche     INT         NOT NULL,
      wieder_am    DATETIME(3) NULL,
      geaendert_am DATETIME(3) NOT NULL,
      PRIMARY KEY (auftrag)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 22: was zu einer Bestellung ausser dem Artikel gehört - wem sie gehört und bei einem
    # Geschenk die Worte dazu. Eigene Tabelle, denn bestellungen lässt sich nicht erweitern (das
    # Konto der Seite hat kein ALTER). Die Zeile entsteht VOR der Bestellung, und diese nur mit
    # ihr: Der Manager liest jede Bestellung genau einmal und fände sie sonst ohne Angaben.
    # konto ist der Eigentümer (bestellungen.spieler ist leer, wenn ein Gast kauft); von ist
    # leer bei einem anonymen Geschenk; fuer steht nur auf einem Gutschein.
    """
    CREATE TABLE IF NOT EXISTS bestell_angaben (
      nummer      VARCHAR(16)  NOT NULL,
      konto       VARCHAR(32)  NOT NULL,
      geschenk    TINYINT      NOT NULL,
      fuer        VARCHAR(40)  NOT NULL,
      von         VARCHAR(40)  NOT NULL,
      von_gast    TINYINT      NOT NULL,
      gruss       VARCHAR(200) NOT NULL,
      angelegt_am DATETIME(3)  NOT NULL,
      PRIMARY KEY (nummer),
      KEY ix_bestell_angaben_konto (konto)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritte 23 bis 25: Bezahlen über PayPal Checkout (zahlung.py). Die Seite spricht nicht mit
    # PayPal: Sie schreibt den Wunsch, der Manager legt die Zahlung an und antwortet.
    #
    # Schritt 23: der Zahlwunsch. Schreiber: die Seite. vorgang ist das Zufallszeichen in der
    # Adresse der Warteseite (nie die Bestellnummer), rueckweg diese Adresse für PayPal;
    # rueckkehr_am steht, sobald der Käufer von dort zurück ist.
    """
    CREATE TABLE IF NOT EXISTS zahlwuensche (
      nummer       VARCHAR(16)  NOT NULL,
      vorgang      VARCHAR(32)  NOT NULL UNIQUE,
      rueckweg     VARCHAR(200) NOT NULL,
      angefragt_am DATETIME(3)  NOT NULL,
      rueckkehr_am DATETIME(3)  NULL,
      PRIMARY KEY (nummer),
      KEY ix_zahlwuensche_zeit (angefragt_am)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 24: die Antwort. Schreiber: der Manager. wunsch_am ist das angefragt_am, auf das
    # sie antwortet - weicht es ab, steht die Antwort auf den neuen Klick noch aus. link führt
    # auf PayPals Bezahlseite und ist sonst leer.
    """
    CREATE TABLE IF NOT EXISTS zahlungen (
      nummer       VARCHAR(16)  NOT NULL,
      zustand      VARCHAR(16)  NOT NULL,
      link         VARCHAR(200) NOT NULL,
      wunsch_am    DATETIME(3)  NOT NULL,
      geaendert_am DATETIME(3)  NOT NULL,
      PRIMARY KEY (nummer)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
    # Schritt 25: der Schalter in EINER Zeile (schluessel = 'shop'). Schreiber: der Manager.
    # Eigene Tabelle, denn shop_einstellungen lässt sich nicht erweitern (kein ALTER).
    """
    CREATE TABLE IF NOT EXISTS zahlweg (
      schluessel   VARCHAR(16) NOT NULL,
      an           TINYINT     NOT NULL,
      geaendert_am DATETIME(3) NOT NULL,
      PRIMARY KEY (schluessel)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
    """.strip(),
)


class SchemaZuNeu(Exception):
    """Das eigene Schema steht höher, als diese Fassung der Seite kennt."""


class Ausfuehrer(Protocol):
    """Was ``migriere`` von einer Verbindung braucht - in den Proben eine Attrappe."""

    def abfrage(self, sql: str, werte: dict[str, Any], grenze: int) -> list[dict[str, Any]]:
        ...

    def ausfuehren(self, sql: str, werte: dict[str, Any]) -> int:
        ...


def hoechste_fassung() -> int:
    return len(SCHRITTE)


def migriere(ziel: Ausfuehrer, jetzt: datetime) -> int:
    """Bringt das eigene Schema auf den Stand dieser Fassung. Gibt die Zahl der Schritte."""
    ziel.ausfuehren(STAND_ANLEGEN, {})
    zeilen = ziel.abfrage(STAND_LESEN, {}, 1)
    stand = int(zeilen[0]["stand"]) if zeilen else 0
    if stand > hoechste_fassung():
        raise SchemaZuNeu(
            "Das eigene Schema steht auf Schritt " + str(stand) + ", diese Fassung der "
            "Spielerseite kennt nur " + str(hoechste_fassung()) + ".")
    erledigt = fuer_datenbank(jetzt)
    gelaufen = 0
    for nummer in range(stand + 1, hoechste_fassung() + 1):
        ziel.ausfuehren(SCHRITTE[nummer - 1], {})
        ziel.ausfuehren(STAND_SCHREIBEN, {"schritt": nummer, "erledigt": erledigt})
        gelaufen += 1
    return gelaufen
