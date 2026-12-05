# Creality CFS RFID tag format (reverse-engineered)

This describes exactly what the Android, Windows and Arduino apps in this repository
write to a spool tag. Everything here was checked by running the Android app's own
crypto code next to the Python reference in [`tools/cfs_tag.py`](../tools/cfs_tag.py)
and getting byte-identical output.

## 1. The physical tag

* **Chip:** MIFARE Classic 1K with a **4-byte UID**. The apps refuse 7-byte UID tags.
* MIFARE Classic memory is 16 *sectors*, each with 4 *blocks* of 16 bytes.
  The last block of every sector is the *trailer*: it holds that sector's two
  6-byte passwords (Key A and Key B) plus access bits.
* Only two sectors are used:

| Sector | Blocks | Contents | Protected? |
|-------:|--------|----------|------------|
| 1 | 4, 5, 6 | 48-byte spool record, **AES-encrypted** | Yes – Key A/B are changed to a per-tag key |
| 1 | 7 | trailer (keys) | – |
| 2 | 8, 9, 10 | 48 bytes plain ASCII: printer model (`k2`, `k1`, `hi`), padded with spaces | No – factory key `FFFFFFFFFFFF` |

## 2. The two secret keys

Both are plain AES-128 keys, hard-coded identically in all three apps
(`Android/.../Utils.java`, `Windows/CFS-RFID/Utils.cs`, `Arduino/*/src/AES/AES.cpp`).

| Name | Bytes (ASCII) | Used for |
|------|---------------|----------|
| UID key  | `q3bu^t1nqfZ(pf$1` | turning the tag UID into the sector-1 password |
| Data key | `H@CFkRnz@KAtBJp2` | encrypting the 48-byte spool record |

### Sector-1 password (Key A and Key B)

```
uid16  = UID + UID + UID + UID          # 4-byte UID repeated to 16 bytes
key    = AES_ECB_encrypt(UID key, uid16)[0:6]
```

Example: UID `1A2B3C4D` → key `ADEADDF23735`.

### Spool record encryption

```
blocks 4..6 = AES_ECB_encrypt(Data key, 48 ASCII bytes)   # no padding, 3 × 16-byte blocks
```

ECB mode means each 16-byte block is encrypted on its own, so identical
plain-text blocks give identical cipher blocks (that's why block 6 is the same
on most tags – it is usually just zeros).

## 3. The 48-character spool record (sector 1, before encryption)

All fields are ASCII text, not binary.

```
 AB124 0276 A2 1 01001 0 C12E1F 0165 000001 00000000000000
 └date┘└vnd┘└b┘ │ └mat┘ │ └color┘└len┘└serial┘└──reserve───┘
                └"1"    └"0"
```

| Chars | Field | Example | Notes |
|------:|-------|---------|-------|
| 0–4   | date | `AB124` | month (1 hex digit), day (2), year (2). All apps just write `AB124`. |
| 5–8   | vendor ID | `0276` | `0276` = Creality. The printer seems to ignore it. |
| 9–10  | batch | `A2` | always `A2` |
| 11    | – | `1` | always `1` |
| 12–16 | material ID | `01001` | the `base.id` of a filament in `material_database.json` (here *Creality Hyper PLA*). **This is what the printer uses to pick temperatures/profile.** |
| 17    | – | `0` | always `0` |
| 18–23 | colour | `C12E1F` | RGB hex |
| 24–27 | length | `0330` | filament length in metres (decimal). See table below. |
| 28–33 | serial | `000001` | free; Spoolman mode puts the Spoolman spool ID here |
| 34–47 | reserve | `000…0` | 14 zeros (older README showed 6 + padding) |

Weight ↔ length codes used by every app:

| Spool | Length code |
|-------|-------------|
| 1 kg  | `0330` |
| 750 g | `0247` |
| 600 g | `0198` |
| 500 g | `0165` |
| 250 g | `0082` |

## 4. Writing a tag, step by step

1. Read the UID. Compute the sector-1 key (section 2).
2. Try to log in to sector 1 with the computed key. If that works the tag was
   already programmed (“encrypted”). If not, log in with `FFFFFFFFFFFF` (blank tag).
3. Encrypt the 48-char record and write it to blocks 4, 5, 6.
4. If the tag was blank, read block 7, put the computed key in bytes 0–5 (Key A)
   and 10–15 (Key B), keep bytes 6–9 (access bits), and write block 7 back.
5. Log in to sector 2 with `FFFFFFFFFFFF` and write the printer model (space-padded
   to 48 bytes) to blocks 8, 9, 10. *(The Arduino firmware skips this step.)*

**Formatting/erasing** does the reverse: zero blocks 4–6 and 8–10 and put
`FFFFFFFFFFFF` back into block 7.

## 5. Printer-side files

The printer keeps its filament list at `/mnt/UDISK/creality/userdata/box/`:
`material_database.json` (the list the material IDs point into),
`material_box_info.json`, `material_modify_info.json`, `tn_data.json`.
Samples are in [`docs/`](.) and per-printer databases in [`db/`](../db)
(`k2.json` 66 materials, `k1.json` 46, `hi.json` 21).
The apps can add custom filaments to this file over SSH/SCP and reboot the printer.

## 6. Trying it yourself

```bash
pip install cryptography
python3 tools/cfs_tag.py selftest
python3 tools/cfs_tag.py encode --uid 1A2B3C4D --material 01001 --color FF0000 --weight 1kg --printer k2
```

## 7. OpenSpool (supported by the Android app in this fork)

Spec: <https://github.com/spuder/OpenSpool/blob/main/docs/rfid.md>.
Implementation: [`Android/SpoolID/.../OpenSpool.java`](../Android/SpoolID/app/src/main/java/dngsoftware/spoolid/OpenSpool.java).

* **Chip:** NTAG215 (504 bytes) or NTAG216 (888 bytes). NTAG213 is too small per the spec.
* **Data:** one NDEF record, MIME type `application/json`, no encryption, no keys.
* **JSON** – every value is a string, `color_hex` has no `#`:

```json
{"protocol":"openspool","version":"1.0","type":"PLA","color_hex":"FFAABB",
 "brand":"Generic","min_temp":"220","max_temp":"240"}
```

How the app fills it in from the printer's filament list (`material_database.json` → `base`):

| OpenSpool field | Taken from |
|-----------------|-----------|
| `type`      | `base.meterialType` (sic) e.g. `PLA`, `PETG` |
| `brand`     | `base.brand` |
| `min_temp` / `max_temp` | `base.minTemp` / `base.maxTemp` |
| `color_hex` | the colour picked on screen |

When reading an OpenSpool tag, the app picks the filament in the current printer's list with
the same brand **and** type; failing that a `Generic` filament of that type; failing that any
filament of that type.

## 8. Notes for adding other tag formats

| Format | Tag chip | Can we write it? | Notes |
|--------|----------|------------------|-------|
| Creality CFS (this doc) | MIFARE Classic 1K | Yes | |
| OpenSpool | NTAG215/216 | Yes – **done** (Android) | See section 7. |
| Prusa OpenPrintTag | ISO 15693 (NFC-V, e.g. ICODE SLIX2) | Yes, with an NFC-V capable reader | Open standard, CBOR data in NDEF. ACR122U cannot read NFC-V. |
| Bambu Lab | MIFARE Classic 1K | **No** (only copy whole tags) | Data is RSA-signed by Bambu; new valid tags can't be created. |

Hardware limits worth knowing before choosing a platform:

* **MIFARE Classic needs an NXP NFC chip.** Many Android phones have one, some don't.
  iPhones cannot write MIFARE Classic at all.
* **Web NFC (Chrome on Android) cannot authenticate MIFARE Classic**, so a pure
  web page can't write CFS tags; it *can* write NTAG formats such as OpenSpool.
