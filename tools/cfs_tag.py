#!/usr/bin/env python3
"""
cfs_tag.py - reference encoder/decoder for Creality CFS / K2 / K1 / Hi RFID spool tags.

This file is documentation you can run. It re-implements, in one place, exactly
what the Android, Windows and Arduino apps in this repository do, so that new
apps (or new tag formats) can be checked against it.

See docs/TAG_FORMAT.md for the full explanation.

Requires:  pip install cryptography

Examples:
    python3 tools/cfs_tag.py encode --uid 1A2B3C4D --material 01001 --color FF0000 --weight 1kg --printer k2
    python3 tools/cfs_tag.py decode --uid 1A2B3C4D --sector1 <96 hex chars> [--sector2 <96 hex chars>]
    python3 tools/cfs_tag.py selftest
"""

from __future__ import annotations

import argparse
import sys
from dataclasses import dataclass

from cryptography.hazmat.primitives.ciphers import Cipher, algorithms, modes

# ---------------------------------------------------------------------------
# Keys (identical in Android Utils.java, Windows Utils.cs and Arduino AES.cpp)
# ---------------------------------------------------------------------------

# AES-128 key used to derive the per-tag MIFARE sector key from the tag UID.
# ASCII: "q3bu^t1nqfZ(pf$1"
UID_KEY = bytes([113, 51, 98, 117, 94, 116, 49, 110, 113, 102, 90, 40, 112, 102, 36, 49])

# AES-128 key used to encrypt the 48-byte spool record stored in sector 1.
# ASCII: "H@CFkRnz@KAtBJp2"
DATA_KEY = bytes([72, 64, 67, 70, 107, 82, 110, 122, 64, 75, 65, 116, 66, 74, 112, 50])

DEFAULT_KEY = bytes([0xFF] * 6)  # factory MIFARE Classic key

# Spool weight -> filament length code (metres, 4 decimal digits) used by every app.
WEIGHT_TO_LENGTH = {
    "1kg": "0330",
    "750g": "0247",
    "600g": "0198",
    "500g": "0165",
    "250g": "0082",
}
LENGTH_TO_WEIGHT = {v: k for k, v in WEIGHT_TO_LENGTH.items()}

CREALITY_VENDOR_ID = "0276"


def _aes_ecb(key: bytes, data: bytes, encrypt: bool) -> bytes:
    c = Cipher(algorithms.AES(key), modes.ECB())
    op = c.encryptor() if encrypt else c.decryptor()
    return op.update(data) + op.finalize()


def derive_sector_key(uid: bytes) -> bytes:
    """Per-tag Key A/Key B for sector 1.

    The 4-byte UID is repeated four times to make 16 bytes, AES-ECB encrypted
    with UID_KEY, and the first 6 bytes of the result are the MIFARE key.
    """
    if len(uid) != 4:
        raise ValueError("Only 4-byte UID MIFARE Classic tags are supported (the apps reject 7-byte UIDs).")
    return _aes_ecb(UID_KEY, uid * 4, True)[:6]


def encrypt_sector1(plain48: bytes) -> bytes:
    assert len(plain48) == 48
    return _aes_ecb(DATA_KEY, plain48, True)


def decrypt_sector1(cipher48: bytes) -> bytes:
    assert len(cipher48) == 48
    return _aes_ecb(DATA_KEY, cipher48, False)


# ---------------------------------------------------------------------------
# The 96-character ASCII record
# ---------------------------------------------------------------------------

@dataclass
class SpoolRecord:
    date: str = "AB124"           # 5 chars  [0:5]   month(1 hex) day(2) year(2) - apps always write AB124
    vendor_id: str = CREALITY_VENDOR_ID  # 4 [5:9]
    batch: str = "A2"             # 2 chars  [9:11]
    material_id: str = "01001"    # 5 digits [12:17] (char [11] is always "1")
    color: str = "FFFFFF"         # 6 hex    [18:24] (char [17] is always "0")
    length: str = "0330"          # 4 digits [24:28] filament length in metres
    serial: str = "000001"        # 6 chars  [28:34]
    reserve: str = "00000000000000"  # 14    [34:48]
    printer: str = ""             # [48:96]  plain-text sector 2, e.g. "k2", "k1", "hi"

    def to_ascii(self) -> str:
        s = (self.date + self.vendor_id + self.batch + "1" + self.material_id + "0" + self.color.upper()
             + self.length + self.serial + self.reserve)
        if len(s) != 48:
            raise ValueError(f"sector-1 record must be 48 chars, got {len(s)}: {s!r}")
        return s + self.printer.ljust(48)[:48]

    @classmethod
    def from_ascii(cls, s: str) -> "SpoolRecord":
        s = s.ljust(96)
        return cls(
            date=s[0:5], vendor_id=s[5:9], batch=s[9:11], material_id=s[12:17],
            color=s[18:24], length=s[24:28], serial=s[28:34], reserve=s[34:48],
            printer=s[48:96].strip().strip("\x00"),
        )

    @property
    def weight(self) -> str:
        return LENGTH_TO_WEIGHT.get(self.length, f"? ({int(self.length)} m)" if self.length.isdigit() else "?")


@dataclass
class TagImage:
    """What actually gets written to the MIFARE Classic 1K card."""
    sector_key: bytes       # Key A and Key B for sector 1 (blocks 4-7)
    blocks: dict[int, bytes]  # block number -> 16 bytes

    def dump(self) -> str:
        out = [f"sector-1 key (A and B): {self.sector_key.hex().upper()}"]
        for b in sorted(self.blocks):
            out.append(f"block {b:2d}: {self.blocks[b].hex().upper()}")
        return "\n".join(out)


def encode(uid: bytes, rec: SpoolRecord) -> TagImage:
    data = rec.to_ascii().encode("ascii")
    s1 = encrypt_sector1(data[:48])
    s2 = data[48:96]
    blocks = {4 + i: s1[i * 16:(i + 1) * 16] for i in range(3)}
    blocks.update({8 + i: s2[i * 16:(i + 1) * 16] for i in range(3)})
    return TagImage(derive_sector_key(uid), blocks)


def decode(sector1: bytes, sector2: bytes | None = None, encrypted: bool = True) -> SpoolRecord:
    p1 = decrypt_sector1(sector1) if encrypted else sector1
    p2 = sector2 or b" " * 48
    return SpoolRecord.from_ascii((p1 + p2).decode("ascii", errors="replace"))


# ---------------------------------------------------------------------------
# CLI
# ---------------------------------------------------------------------------

def _selftest() -> None:
    uid = bytes.fromhex("1A2B3C4D")
    rec = SpoolRecord(material_id="01001", color="C12E1F", length="0165", printer="k2")
    ascii_ = rec.to_ascii()
    # Matches the example string in the project README (with the longer reserve the apps now use).
    assert ascii_.startswith("AB1240276A21010010C12E1F0165000001"), ascii_
    img = encode(uid, rec)
    s1 = b"".join(img.blocks[i] for i in (4, 5, 6))
    s2 = b"".join(img.blocks[i] for i in (8, 9, 10))
    back = decode(s1, s2)
    assert back == rec, (back, rec)
    assert len(img.sector_key) == 6
    print("selftest OK")
    print(img.dump())


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = ap.add_subparsers(dest="cmd", required=True)

    e = sub.add_parser("encode", help="build the block data for a tag")
    e.add_argument("--uid", required=True, help="4-byte tag UID in hex, e.g. 1A2B3C4D")
    e.add_argument("--material", required=True, help="5-digit material id from material_database.json, e.g. 01001")
    e.add_argument("--color", required=True, help="RGB hex, e.g. FF0000")
    e.add_argument("--weight", default="1kg", choices=list(WEIGHT_TO_LENGTH))
    e.add_argument("--printer", default="k2", help="k2 / k1 / hi (written to sector 2)")
    e.add_argument("--serial", default="000001")

    d = sub.add_parser("decode", help="decode raw block data read from a tag")
    d.add_argument("--uid", help="tag UID (only used to print the expected key)")
    d.add_argument("--sector1", required=True, help="blocks 4,5,6 as 96 hex chars")
    d.add_argument("--sector2", help="blocks 8,9,10 as 96 hex chars")
    d.add_argument("--plain", action="store_true", help="sector 1 is NOT encrypted")

    sub.add_parser("selftest")

    a = ap.parse_args(argv)
    if a.cmd == "selftest":
        _selftest()
    elif a.cmd == "encode":
        rec = SpoolRecord(material_id=a.material, color=a.color.lstrip("#"),
                          length=WEIGHT_TO_LENGTH[a.weight], serial=a.serial, printer=a.printer)
        print("ascii record:", rec.to_ascii().rstrip())
        print(encode(bytes.fromhex(a.uid), rec).dump())
    elif a.cmd == "decode":
        if a.uid:
            print("expected sector-1 key:", derive_sector_key(bytes.fromhex(a.uid)).hex().upper())
        rec = decode(bytes.fromhex(a.sector1), bytes.fromhex(a.sector2) if a.sector2 else None, not a.plain)
        for k, v in rec.__dict__.items():
            print(f"  {k:12s} {v}")
        print(f"  {'weight':12s} {rec.weight}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
