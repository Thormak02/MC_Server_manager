from enum import StrEnum


class UserRole(StrEnum):
    SUPER_ADMIN = "super_admin"
    ADMIN = "admin"
    MODERATOR = "moderator"
    VIEW_ONLY = "view_only"


ROLE_LABELS = {
    UserRole.SUPER_ADMIN.value: "Super Admin",
    UserRole.ADMIN.value: "Admin",
    UserRole.MODERATOR.value: "Moderator",
    UserRole.VIEW_ONLY.value: "Nur ansehen",
}

DEFAULT_SERVER_STATUS = "stopped"

# Der Zustand eines Servers in Worten - ueberall in der Oberflaeche derselbe Satz.
SERVER_STATUS_TEXT = {
    "running": "läuft",
    "stopped": "gestoppt",
    "offline": "gestoppt",
    "starting": "startet",
    "stopping": "stoppt",
    "restarting": "startet neu",
    "crashed": "abgestürzt",
    "error": "Fehler",
    "backup_running": "Backup läuft",
    "provisioning": "wird eingerichtet",
    "sleeping": "schläft",
}

SERVER_STATUSES = [
    "stopped",
    "offline",
    "starting",
    "running",
    "stopping",
    "restarting",
    "crashed",
    "error",
    "backup_running",
    "provisioning",
]
