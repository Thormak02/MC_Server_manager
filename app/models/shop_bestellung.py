from datetime import datetime

from sqlalchemy import Boolean, DateTime, ForeignKey, Index, Integer, String, Text, func
from sqlalchemy.orm import Mapped, mapped_column

from app.db.base import Base


class ShopBestellung(Base):
    """Beleg und Bearbeitungsstand einer Shop-Bestellung - in der Manager-SQLite.

    WARUM EINE EIGENE TABELLE UND NICHT DIE DER SEITE
    Die Tabelle ``bestellungen`` im Schema der Spielerseite schreibt die SEITE, und sie
    loescht stornierte nach ihrer Frist. Was der Manager mit einer Bestellung TUT - wann
    gemeldet, wer die Zahlung bestaetigt hat, wann die Vertragsmail ging, wann
    freigeschaltet wurde -, ist Verwaltung und gehoert hierher. Eine Spalte dafuer in der
    Seitentabelle haette zwei Schreiber.

    DIE KOPIE DES SCHNAPPSCHUSSES ist der Beleg: Preis, Inhalt, Fassung der Rechtstexte
    und die Zustimmungen, so wie der Kaeufer sie gesehen hat. Bezahlte Bestellungen
    bleiben stehen (Aufbewahrung), stornierte loescht der Takt nach einer Frist. Nach der
    Aufbewahrung leert der Takt die Angaben zur Person eines bezahlten Belegs, der Rest
    bleibt (44m-n, ``shop_takt_service._leere_alte_belege``).

    JEDER SCHRITT HAT SEINEN ZEITSTEMPEL, und daran haengt die Wiederholbarkeit: Der Takt
    tut nur, wofuer der Stempel noch fehlt. Ein Neustart mitten in einer Freischaltung
    wiederholt also den offenen Schritt und keinen erledigten.

    KEIN MODELL FUER FREMDE TABELLEN: Diese Tabelle liegt in der Manager-SQLite und wird
    per create_all angelegt. Die Tabellen der Seite und des Plugins haben bewusst kein
    Modell (siehe freimarken_db_service).
    """

    __tablename__ = "shop_bestellungen"

    nummer: Mapped[str] = mapped_column(String(16), primary_key=True)

    # --- Schnappschuss der Seite (Vertrag Abschnitt 3, Tabelle bestellungen) ---
    spieler: Mapped[str] = mapped_column(String(36), index=True)
    empfaenger: Mapped[str] = mapped_column(String(36), index=True)
    empfaenger_name: Mapped[str] = mapped_column(String(16), default="")
    artikel: Mapped[str] = mapped_column(String(32), default="")
    art: Mapped[str] = mapped_column(String(16), default="")
    name: Mapped[str] = mapped_column(String(80), default="")
    inhalt: Mapped[str] = mapped_column(String(500), default="")
    preis_cent: Mapped[int] = mapped_column(Integer, default=0)
    goldmark: Mapped[int | None] = mapped_column(Integer, nullable=True, default=None)
    tage: Mapped[int | None] = mapped_column(Integer, nullable=True, default=None)
    stufe: Mapped[str | None] = mapped_column(String(16), nullable=True, default=None)
    mail: Mapped[str] = mapped_column(String(254), default="")
    fassung: Mapped[str] = mapped_column(String(32), default="")
    zustimmung_beginn: Mapped[bool] = mapped_column(Boolean, default=False)
    zustimmung_erloeschen: Mapped[bool] = mapped_column(Boolean, default=False)
    zustimmung_alter: Mapped[bool] = mapped_column(Boolean, default=False)
    angelegt_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)

    # Die Rechte des Artikels zur Zeit der BESTELLUNG - aus bestellungen.rechte, das die
    # Seite im selben Satz wie die Bestellung aus shop_sortiment kopiert. Nicht aus dem
    # Sortiment beim Einlesen: Das kann Stunden spaeter sein. Ein Leerzeichen trennt
    # die Knoten.
    rechte: Mapped[str] = mapped_column(String(300), default="")

    # --- Bearbeitung durch den Manager ---
    server_id: Mapped[int | None] = mapped_column(
        ForeignKey("servers.id", ondelete="SET NULL"), nullable=True, default=None)
    eingelesen_am: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), server_default=func.now())
    gemeldet_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    eingang_mail_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    bezahlt_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    bezahlt_von_user_id: Mapped[int | None] = mapped_column(
        ForeignKey("users.id", ondelete="SET NULL"), nullable=True, default=None)
    vertragsmail_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    freigeschaltet_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    rechte_gesetzt_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    fertigmail_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    storniert_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    storniert_von_user_id: Mapped[int | None] = mapped_column(
        ForeignKey("users.id", ondelete="SET NULL"), nullable=True, default=None)
    # Die Mail "storniert" an den Kaeufer - der Takt sendet sie, nicht die Route, und nur
    # einmal je Bestellung. Nachgezogen in init_db._ensure_shop_schema.
    storno_mail_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # Wie oft die Mail "storniert" scheiterte. Ab der Grenze im Takt meldet er es einmal und
    # sendet nicht mehr, bis "Stornomail erneut versuchen" die Zahl zuruecksetzt - ein
    # bezahltes Storno geht nie, und eine abgewiesene Adresse kostete sonst fuer immer
    # Versuche beim Postfach. Nachgezogen wie storno_mail_am.
    storno_fehlversuche: Mapped[int] = mapped_column(Integer, default=0)
    # Wann die Mail "storniert" zuletzt scheiterte. Der naechste Versuch wartet den Abstand
    # im Takt ab - so zaehlt ein kurzer Ausfall des Postfachs nicht bis zur Grenze.
    # Nachgezogen wie storno_mail_am; NULL heisst "nichts abzuwarten".
    storno_fehlversuch_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    letzter_fehler: Mapped[str] = mapped_column(String(500), default="")

    # Wie oft eine Freischaltung gesendet wurde, ohne dass der Beleg des Plugins kam.
    # Ab der Grenze im Takt haelt er an, statt jede Minute dieselbe Zeile zu senden.
    fehlversuche: Mapped[int] = mapped_column(Integer, default=0)

    # Bei einer Mitgliedschaft: das Ende je Rechteknoten (JSON) und das spaeteste davon.
    # Gespeichert VOR dem Senden der Rechtezeilen, damit eine Wiederholung dieselbe
    # Gesamtdauer sendet und nicht eine neu gerechnete.
    rechte_bis: Mapped[str] = mapped_column(Text, default="")
    mitglied_bis: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # [09.12.2026, Teil 8 P2] Die Mails "erinnerung" (vor dem Ablauf) und "abgelaufen" -
    # je Beleg einmal; der Takt schreibt sie nur an den Beleg mit dem SPAETESTEN Ende
    # eines Empfaengers. Nachgezogen in init_db._ensure_shop_schema.
    erinnerung_mail_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    ablauf_mail_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # [P21] Gescheiterte Versuche dieser beiden Mails - Muster storno_fehlversuche: Abstand
    # zwischen den Versuchen, nach der Grenze aufgegeben. EIN Paar fuer beide Mails: Ein
    # Fehlversuch VOR dem Ende zaehlt fuer die Erinnerung, einer DANACH fuer die
    # Ablaufmail (eine aufgegebene Erinnerung sperrt die Ablaufmail also nicht).
    mitgliedsmail_fehlversuche: Mapped[int] = mapped_column(Integer, default=0)
    mitgliedsmail_fehlversuch_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # Die Ruecknahme der Leistung (Widerruf, Kuendigung, Rueckbuchung): gesetzt VOR dem
    # Senden, damit eine Wiederholung dasselbe Ende sendet. Ein zurueckgenommener Beleg
    # zaehlt fuer kein Ende mehr (soll_ende, Spiegel, Mails).
    zurueckgenommen_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    # [P23] Ein Hinweis, der KEIN Fehler ist - z. B. "Vorgezogen auf ...", wenn die
    # Ruecknahme eines frueheren Belegs diesen vorzog. Getrennt von letzter_fehler, damit er
    # weder als Fehler erscheint noch einen Haltegrund ueberschreibt. Nachgezogen in
    # init_db._ensure_shop_schema.
    hinweis: Mapped[str] = mapped_column(String(300), default="")
    # [P24] An einem ZURUECKGENOMMENEN Beleg: die Knoten, deren Ende das Vorziehen der
    # angehaengten Belege aenderte (JSON-Liste, nur wachsend). Jede Wiederholung der
    # Ruecknahme sendet sie mit - auch wenn das neue Ende des vorgezogenen Belegs am oder
    # vor dem Stempel liegt und ihn keine Zeitgrenze mehr findet (Prueferbefund P23).
    # Nachgezogen in init_db._ensure_shop_schema.
    vorgezogene_knoten: Mapped[str] = mapped_column(Text, default="")
    # [24.12.2026] Gastkauf und Geschenke - aus bestell_angaben der Seite. konto ist das Konto,
    # dem die Bestellung gehoert; leer bei jeder Bestellung von vor den Konten. spieler ist
    # leer, wenn der Kaeufer kein Minecraft-Konto verknuepft hat (Gast). geschenk_von ist leer
    # bei einem anonymen Geschenk; von_gast heisst: freier Name, nicht der eines Spielers.
    # Nachgezogen in init_db._ensure_shop_schema.
    konto: Mapped[str] = mapped_column(String(32), default="")
    geschenk: Mapped[bool] = mapped_column(Boolean, default=False)
    geschenk_fuer: Mapped[str] = mapped_column(String(40), default="")
    geschenk_von: Mapped[str] = mapped_column(String(40), default="")
    geschenk_von_gast: Mapped[bool] = mapped_column(Boolean, default=False)
    gruss: Mapped[str] = mapped_column(String(200), default="")
    # Die Nachricht im Spiel an den Empfaenger: wann sie beim Plugin stand, und wie oft sie
    # gesendet wurde, ohne dort anzukommen.
    nachricht_am: Mapped[datetime | None] = mapped_column(
        DateTime(timezone=True), nullable=True, default=None)
    nachricht_versuche: Mapped[int] = mapped_column(Integer, default=0)
    # [25.12.2026] PayPal Checkout: Der Betreiber hat die Zahlung zugelassen, obwohl die
    # Bestellung vom Sortiment abweicht (zahlung_takt_service._abweichung).
    zahlung_zugelassen: Mapped[bool] = mapped_column(Boolean, default=False)

    @property
    def ist_geschenk(self) -> bool:
        """Vor den Konten sagte es niemand: Da war ein Geschenk, was ein anderer bekam."""
        return bool(self.geschenk) or (not self.konto and self.spieler != self.empfaenger)

    __table_args__ = (
        Index("ix_shop_bestellungen_offen", "freigeschaltet_am", "storniert_am"),
    )
