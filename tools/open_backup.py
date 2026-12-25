#!/usr/bin/env python3
"""Opens a backup without the app, on any computer.

    pip install argon2-cffi cryptography
    python3 open_backup.py my-backup.vault

This asks for the password of the backup and puts everything into the folder "my-backup": items.json has what you typed
in, and next to it are the scans. Nothing in that folder is encrypted any more.

docs/backup-format.md explains the format step by step.
"""

import getpass
import io
import json
import re
import struct
import sys
import unicodedata
import zipfile
from pathlib import Path

from argon2.exceptions import HashingError
from argon2.low_level import Type, hash_secret_raw
from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.hashes import SHA256
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

HEADER = struct.Struct(">8s4I16s")
SEGMENT = 1024 * 1024
ENDINGS = {"image/jpeg": "jpg", "application/pdf": "pdf"}


def decrypt(backup: bytes, password: str) -> bytes:
    """The ZIP file inside a backup."""
    if not backup.startswith(b"VAULTBAK"):
        raise ValueError("This file is not a backup.")
    # The stream has a header of 40 bytes and at least one tag of 16.
    if len(backup) < HEADER.size + 56:
        raise ValueError("The backup is damaged.")
    _, version, memory, passes, lanes, salt = HEADER.unpack_from(backup)
    if version != 1:
        raise ValueError(f"This backup has format {version}, and this script only knows format 1.")
    secret = unicodedata.normalize("NFC", password).encode()
    try:
        key = hash_secret_raw(secret, salt, passes, memory, lanes, 32, Type.ID)
    except HashingError:
        raise ValueError("The backup is damaged.") from None

    # From here on it is Tink's Streaming AEAD, AES256_GCM_HKDF_1MB, with the header as associated data.
    header, stream = backup[: HEADER.size], backup[HEADER.size :]
    stream_salt, nonce = stream[1:33], stream[33:40]
    cipher = AESGCM(HKDF(SHA256(), 32, stream_salt, header).derive(key))
    plain, start, number = [], 40, 0
    while True:
        end = (number + 1) * SEGMENT
        is_last = end >= len(stream)
        try:
            plain.append(cipher.decrypt(nonce + struct.pack(">IB", number, is_last), stream[start:end], None))
        except InvalidTag:
            raise ValueError("The backup is damaged." if number else "This password does not open the backup.") from None
        if is_last:
            return b"".join(plain)
        start, number = end, number + 1


def file_name(text: str) -> str:
    """Titles are free text, so they must not decide where a file goes."""
    return re.sub(r'[\x00-\x1f\\/:*?"<>|]+', " ", text).strip(" .")[:80] or "Untitled"


def extract(archive: bytes, folder: Path) -> int:
    """Writes the items and scans into a new folder, and says how many items there are."""
    with zipfile.ZipFile(io.BytesIO(archive)) as files:
        index = json.loads(files.read("items.json"))
        folder.mkdir()
        (folder / "items.json").write_text(json.dumps(index, indent=2, ensure_ascii=False), encoding="utf-8")
        for item in index["items"]:
            for scan in item.get("scans", []):
                ending = ENDINGS.get(scan["mime"], file_name(scan["mime"].split("/")[-1]))
                name = file_name(f"{item['title']} - {scan['name']}")
                path = folder / f"{name}.{ending}"
                if path.exists():
                    path = folder / f"{name} {file_name(scan['id'])}.{ending}"
                path.write_bytes(files.read("scans/" + scan["id"]))
        return len(index["items"])


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    path = Path(sys.argv[1])
    folder = path.with_suffix("")
    if folder.exists():
        sys.exit(f"There is something called {folder} already. Move it away first.")
    try:
        count = extract(decrypt(path.read_bytes(), getpass.getpass("Password of the backup: ")), folder)
    except (OSError, ValueError) as problem:
        sys.exit(str(problem))
    print(f"{folder} has {count} item{'' if count == 1 else 's'}. Nothing in it is encrypted any more.")


if __name__ == "__main__":
    main()
