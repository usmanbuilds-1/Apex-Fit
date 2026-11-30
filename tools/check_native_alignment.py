#!/usr/bin/env python3
"""Check ELF PT_LOAD alignment and APK ZIP data offsets; not a runtime test."""
import argparse
import json
import struct
import zipfile
from pathlib import Path

PAGE = 16384

def load_segments(data):
    if len(data) < 16 or data[:4] != b"\x7fELF" or data[5] not in (1, 2):
        raise ValueError("Invalid ELF identification")
    endian = "<" if data[5] == 1 else ">"
    if data[4] == 2:
        eh = struct.unpack_from(endian + "HHIQQQIHHHHHH", data, 16)
        fmt = endian + "IIQQQQQQ"
        def segment(p): return p[0], p[2], p[3], p[7]
    elif data[4] == 1:
        eh = struct.unpack_from(endian + "HHIIIIIHHHHHH", data, 16)
        fmt = endian + "IIIIIIII"
        def segment(p): return p[0], p[1], p[2], p[7]
    else:
        raise ValueError("Invalid ELF class")
    phoff, phentsize, phnum = eh[4], eh[8], eh[9]
    if phnum == 0 or phentsize < struct.calcsize(fmt) or phoff + phentsize * phnum > len(data):
        raise ValueError("Invalid ELF program header table")
    loads = []
    for index in range(phnum):
        kind, offset, vaddr, align = segment(struct.unpack_from(fmt, data, phoff + index * phentsize))
        if kind == 1:
            loads.append({"offset": offset, "vaddr": vaddr, "align": align,
                          "pass": align >= PAGE and align & (align - 1) == 0 and (offset - vaddr) % PAGE == 0})
    if not loads:
        raise ValueError("ELF contains no PT_LOAD segments")
    return loads

def inspect(path):
    bundle = path.suffix == ".aab"
    rows = []
    with zipfile.ZipFile(path) as z, path.open("rb") as raw:
        if z.testzip() is not None:
            raise ValueError("Corrupt ZIP")
        for item in z.infolist():
            parts = item.filename.split("/")
            native = len(parts) >= 3 and parts[-3] == "lib" and item.filename.endswith(".so")
            if not native:
                continue
            segments = load_segments(z.read(item))
            raw.seek(item.header_offset)
            h = struct.unpack("<4s5H3I2H", raw.read(30))
            if h[0] != b"PK\x03\x04":
                raise ValueError("Invalid local ZIP header")
            offset = item.header_offset + 30 + h[-2] + h[-1]
            # AAB offsets do not predict the generated split APK offsets.
            zip_pass = None if bundle or item.compress_type != zipfile.ZIP_STORED else offset % PAGE == 0
            rows.append({"library": item.filename, "segments": segments, "zip_offset": offset,
                         "zip_alignment_pass": zip_pass,
                         "pass": all(s["pass"] for s in segments) and zip_pass is not False})
    return {"artifact": path.name, "kind": "aab" if bundle else "apk", "native_libraries": rows,
            "status": "pass" if all(r["pass"] for r in rows) else "fail",
            "scope": "static ELF and applicable APK ZIP checks; no runtime verification"}

if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("artifact", type=Path)
    p.add_argument("report", type=Path)
    args = p.parse_args()
    result = inspect(args.artifact)
    args.report.parent.mkdir(parents=True, exist_ok=True)
    args.report.write_text(json.dumps(result, indent=2) + "\n")
    print(f"{result['artifact']}: {result['status']}, {len(result['native_libraries'])} native libraries")
    raise SystemExit(result["status"] != "pass")
