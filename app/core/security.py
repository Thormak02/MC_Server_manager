from passlib.context import CryptContext


pwd_context = CryptContext(schemes=["argon2"], deprecated="auto")


def hash_password(password: str) -> str:
    return pwd_context.hash(password)


# Laenger nimmt passlib nicht an und wirft - dann waere es ein Serverfehler ohne Anmeldung.
PASSWORT_HOECHSTENS = 1024


def verify_password(plain_password: str, password_hash: str) -> bool:
    if len(plain_password) > PASSWORT_HOECHSTENS or "\x00" in plain_password:
        return False
    return pwd_context.verify(plain_password, password_hash)
