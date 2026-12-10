"""Convert the pinned Navro 2225 palette and collision tables; no network dependencies."""
import gzip
import hashlib
import io
import json
from pathlib import Path
import struct

ROOT = Path(__file__).resolve().parent
SOURCES = {
    "palette/runtime_block_states_2225.dat": "3fc8ae722351281867f2ca2bf4a642adc45735968fbf92ebf728167d555cd87d",
    "bedrock-collisions-2225.bin.gz": "198216def3cfdb98e2cc5fbd72e450309453d9264b37b7c98c8c7d87798d2ad6",
    "geyser-collisions.bin": "abdfed7f11c1c2daa2aec2981fc93bb2e21e7c11bc9b578594a90c8349452b57",
    "fluid-blocks-2225.bin.gz": "88558e1c53bb71cf2491987f526768d570801c77737e3c25c2b0ee402c2cbe49",
}


class Reader:
    def __init__(self, data): self.f = io.BytesIO(data)
    def read(self, n):
        b = self.f.read(n)
        if len(b) != n: raise ValueError("Truncated collision input")
        return b
    def number(self, fmt): return struct.unpack(">" + fmt, self.read(struct.calcsize(">" + fmt)))[0]
    def string(self): return self.read(self.number("H")).decode("utf-8")
    def tag(self, kind):
        if kind in range(1, 7): return self.number({1:"b",2:"h",3:"i",4:"q",5:"f",6:"d"}[kind])
        if kind == 7: return self.read(self.number("i"))
        if kind == 8: return self.string()
        if kind == 9:
            item, count = self.number("B"), self.number("i")
            return [self.tag(item) for _ in range(count)]
        if kind == 10:
            result = {}
            while (item := self.number("B")):
                name = self.string(); result[name] = self.tag(item)
            return result
        if kind in (11, 12): return [self.number("i" if kind == 11 else "q") for _ in range(self.number("i"))]
        raise ValueError("Unsupported NBT tag " + str(kind))


def convert(source, destination):
    def data(name):
        b = (source / name).read_bytes()
        if hashlib.sha256(b).hexdigest() != SOURCES[name]: raise ValueError("Navro table checksum mismatch: " + name)
        return b
    r = Reader(gzip.decompress(data("palette/runtime_block_states_2225.dat")))
    kind = r.number("B"); r.string(); palette = r.tag(kind)
    if isinstance(palette, dict): palette = palette["states"]
    r = Reader(data("geyser-collisions.bin"))
    if r.number("I") != 0x424f4152 or r.number("i") != 2: raise ValueError("Invalid base collision table")
    shapes = [r.read(24 * r.number("H")) for _ in range(r.number("H"))]
    base = {}
    for _ in range(r.number("i")):
        key, shape = r.number("i"), r.number("H"); base[key] = shapes[shape]
    dynamic = {}
    for _ in range(r.number("i")):
        key, shape = r.number("i"), r.number("H"); dynamic[key] = shapes[shape]
    r = Reader(gzip.decompress(data("fluid-blocks-2225.bin.gz")))
    if r.number("I") != 0x4e464232: raise ValueError("Invalid native property table")
    native = {}
    def identity(state): return (state["name"], tuple(sorted(state.get("states", {}).items())))
    def boxes(): return r.read(24*r.number("H"))
    for _ in range(r.number("i")):
        tag = Reader(r.read(r.number("i"))); kind = tag.number("B"); tag.string(); state = tag.tag(kind)
        block, damage, flags, face = r.number("i"), r.number("i"), r.number("i"), r.number("b")
        generic, wall = boxes(), boxes(); bedrock_kind, bedrock_shape = r.number("B"), boxes()
        native.setdefault(identity(state), (block, damage, flags, face, generic, wall))
    r = Reader(gzip.decompress(data("bedrock-collisions-2225.bin.gz")))
    if r.number("I") != 0x4e424331: raise ValueError("Invalid native collision table")
    overrides = {}
    for _ in range(r.number("i")):
        rid, kind, count = r.number("i"), r.number("B"), r.number("H")
        overrides[rid] = (kind, r.read(24 * count))
    out = io.BytesIO(); out.write(struct.pack(">IIi", 0x45424332, 2225, len(palette)))
    counts = {}
    for index, state in enumerate(palette):
        rid = state.get("runtimeId", index)
        kind, boxes = overrides.get(rid, (0, b""))
        if kind == 0:
            boxes = base.get((state.get("id", -1) << 6) | (state.get("data", 0) & 63))
            if boxes is None and identity(state) in native: boxes = native[identity(state)][4]
            kind = 1 if boxes is not None else 0; boxes = boxes or b""
        # Dynamic moving blocks require actor state that is not in the static table.
        if kind == 5: kind = 0; boxes = b""
        def string(s):
            b = str(s).encode("utf-8"); out.write(struct.pack(">H", len(b))); out.write(b)
        string(state["name"])
        properties = state.get("states", {})
        out.write(struct.pack(">H", len(properties)))
        for k, v in sorted(properties.items()): string(k); string(v)
        out.write(struct.pack(">BH", kind, len(boxes)//24)); out.write(boxes)
        block, damage, flags, face, generic, wall = native.get(identity(state), (-1, 0, 0, -1, b"", b""))
        out.write(struct.pack(">iiibH", block, damage, flags, face, len(wall)//24)); out.write(wall)
        counts[kind] = counts.get(kind, 0) + 1
    out.write(struct.pack(">i", len(dynamic)))
    for key, boxes in sorted(dynamic.items()): out.write(struct.pack(">iH", key, len(boxes)//24)); out.write(boxes)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_bytes(gzip.compress(out.getvalue(), mtime=0))
    print("Native BE shape table:", json.dumps(counts, sort_keys=True))


if __name__ == "__main__":
    import argparse
    p = argparse.ArgumentParser(); p.add_argument("--navro-source", required=True, type=Path)
    args = p.parse_args()
    convert(args.navro_source / "src/main/resources/navro", ROOT / "resources/runtime/embedded/bedrock/shapes-2225.bin.gz")
