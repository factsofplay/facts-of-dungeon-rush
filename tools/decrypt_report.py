#!/usr/bin/env python3
"""Open a bug report the app saved (factsofplay_bugreport_*.zip) with the maintainer's private key.

    python3 tools/decrypt_report.py REPORT.zip --key ~/.config/factsofplay/bugreport/private.pem [--out DIR]

Writes DIR/inner.zip (the decrypted report as it was zipped on the phone) and DIR/report/ (its files: report.json,
message.txt, photos/, failshots/, journal/, and from report.json's bugReport.format 2 on gate/: the frame gate's
recording, one xz chunk a minute; replay it with the app's engine.GateReplay). DIR defaults to the report's name
without .zip.

Needs the `cryptography` package (Debian/Ubuntu: apt install python3-cryptography; otherwise pip install cryptography).

report.enc format, version 1 (the app's ReportCipher.java, docs/bug-report-format.md):
    "FDRE" | version u8 = 1 | key id 8 bytes (SHA-256 of the public key DER, first 8) | n u16 big-endian |
    RSA-OAEP(SHA-256, MGF1 SHA-256) wrapped AES-256 key, n bytes | GCM nonce 12 bytes | AES-256-GCM ciphertext + 16-byte tag
    The header (everything before the ciphertext) is the GCM additional data.

Anyone holding the public key can make such a file, so its contents are untrusted input: the extraction refuses
paths that leave the output folder and stops past a size limit.
"""
import argparse
import getpass
import hashlib
import io
import os
import struct
import sys
import zipfile

try:
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import padding
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM
except ImportError:
    sys.exit("needs the cryptography package: apt install python3-cryptography, or pip install cryptography")

MAGIC = b"FDRE"
VERSION = 1
KEY_ID_BYTES = 8
NONCE_BYTES = 12
MAX_EXTRACTED = 2 * 1024 * 1024 * 1024  # 2 GB: far over any real report, under a zip bomb


def load_key(path):
    with open(path, "rb") as f:
        data = f.read()
    try:
        return serialization.load_pem_private_key(data, password=None)
    except TypeError:  # the key file is passphrase-protected
        return serialization.load_pem_private_key(data, password=getpass.getpass("key passphrase: ").encode())


def key_id(private_key):
    der = private_key.public_key().public_bytes(serialization.Encoding.DER,
                                                serialization.PublicFormat.SubjectPublicKeyInfo)
    return hashlib.sha256(der).digest()[:KEY_ID_BYTES]


def decrypt(blob, private_key):
    if len(blob) < 15 or blob[:4] != MAGIC:
        raise ValueError("not an encrypted report (no FDRE header)")
    if blob[4] != VERSION:
        raise ValueError("unknown format version %d" % blob[4])
    kid = blob[5:5 + KEY_ID_BYTES]
    if kid != key_id(private_key):
        raise ValueError("encrypted for another key (key id %s, this key %s)" % (kid.hex(), key_id(private_key).hex()))
    (n,) = struct.unpack(">H", blob[13:15])
    head = 15 + n + NONCE_BYTES
    if len(blob) < head + 16:
        raise ValueError("file too short")
    wrapped, nonce = blob[15:15 + n], blob[15 + n:head]
    aes_key = private_key.decrypt(wrapped, padding.OAEP(mgf=padding.MGF1(hashes.SHA256()), algorithm=hashes.SHA256(),
                                                       label=None))
    return AESGCM(aes_key).decrypt(nonce, blob[head:], blob[:head])


def safe_extract(inner_bytes, dest):
    root = os.path.realpath(dest)
    total = 0
    with zipfile.ZipFile(io.BytesIO(inner_bytes)) as z:
        for info in z.infolist():
            target = os.path.realpath(os.path.join(root, info.filename))
            if not target.startswith(root + os.sep):
                raise ValueError("unsafe path in report: %r" % info.filename)
            if info.is_dir():
                os.makedirs(target, exist_ok=True)
                continue
            os.makedirs(os.path.dirname(target), exist_ok=True)
            with z.open(info) as src, open(target, "wb") as out:
                while True:
                    chunk = src.read(1 << 16)
                    if not chunk:
                        break
                    total += len(chunk)
                    if total > MAX_EXTRACTED:
                        raise ValueError("report expands past %d bytes, stopped" % MAX_EXTRACTED)
                    out.write(chunk)


def main(argv=None):
    ap = argparse.ArgumentParser(description="Decrypt a Facts of Dungeon Rush bug report.")
    ap.add_argument("report", help="the .zip the app saved (holds README.txt and report.enc)")
    ap.add_argument("--key", required=True, help="the maintainer's private key (PEM)")
    ap.add_argument("--out", help="output folder (default: the report's name without .zip)")
    a = ap.parse_args(argv)

    with zipfile.ZipFile(a.report) as outer:
        if "report.enc" not in outer.namelist():
            sys.exit("no report.enc in %s" % a.report)
        blob = outer.read("report.enc")
    try:
        inner = decrypt(blob, load_key(a.key))
    except Exception as e:  # a wrong key, a changed byte (GCM tag), another format
        sys.exit("cannot decrypt: %s" % (str(e) or type(e).__name__))

    out = a.out or os.path.splitext(a.report)[0]
    os.makedirs(out, exist_ok=True)
    with open(os.path.join(out, "inner.zip"), "wb") as f:
        f.write(inner)
    try:
        safe_extract(inner, os.path.join(out, "report"))
    except (ValueError, zipfile.BadZipFile) as e:
        sys.exit("refused to unpack: %s (inner.zip is kept)" % e)
    print("decrypted to %s (inner.zip, report/)" % out)


if __name__ == "__main__":
    main()
