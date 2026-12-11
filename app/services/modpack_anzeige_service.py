"""Die installierte Modpack-Version zum Anzeigen - wie die Minecraft-Version.

Quelle ist allein ``server_modpack_states.pack_version``: das ist der Stand, der beim
Installieren aus dem Pack selbst gelesen wurde (Modrinth ``versionId``, CurseForge
``version``). Bewusst KEIN Rueckfall:

* ``last_known_version_label`` ist die neueste bekannte Version beim Anbieter, nicht die
  installierte - sie zu zeigen hiesse, ein Update anzuzeigen, das nie lief.
* ``current_version_id`` ist bei CurseForge eine nackte Datei-Nummer.

Fehlt die Version, wird nichts angezeigt. Eine Abfrage fuer alle Server, kein Netz.
"""

from __future__ import annotations

from collections.abc import Iterable

from sqlalchemy import select
from sqlalchemy.orm import Session

from app.models.pending_modpack_install import PendingModpackInstall
from app.models.server_modpack_state import ServerModpackState


def modpack_versionen(db: Session, server_ids: Iterable[int]) -> dict[int, dict[str, str]]:
    """``{server_id: {"version": ..., "name": ...}}`` - nur Server MIT Version."""
    ids = sorted({int(i) for i in server_ids if i is not None})
    if not ids:
        return {}
    # Vorgemerkt heisst: pack_version traegt schon die NEUE Version (queue_pending_install
    # schreibt sie beim Vormerken), installiert ist aber noch die alte. Nach Verwerfen
    # bleibt pending_version_id stehen und pack_version falsch - die wirklich installierte
    # Version ist dann unbekannt, also wird nichts gezeigt.
    vorgemerkt = set(db.scalars(
        select(PendingModpackInstall.server_id).where(PendingModpackInstall.server_id.in_(ids))
    ).all())
    raus: dict[int, dict[str, str]] = {}
    for state in db.scalars(
        select(ServerModpackState).where(ServerModpackState.server_id.in_(ids))
    ).all():
        if int(state.server_id) in vorgemerkt or str(state.pending_version_id or "").strip():
            continue
        version = str(state.pack_version or "").strip()
        if not version:
            continue
        raus[int(state.server_id)] = {
            "version": version,
            "name": str(state.pack_name or "").strip(),
        }
    return raus


def modpack_version(db: Session, server_id: int) -> dict[str, str] | None:
    """Die Anzeige fuer einen Server - oder None."""
    return modpack_versionen(db, [server_id]).get(int(server_id))
