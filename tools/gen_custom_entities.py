#!/usr/bin/env python3
"""Generate geyser/src/main/resources/custom-entities.json (the extension's default config).

The list holds the EaseCation custom entity identifiers the Geyser extension registers at startup:

* riding ornaments: every "easecation:ornament_*" literal in CodeFunCore's OrnamentManager.java;
* pets: every "easecation:pet_*" literal in ECPet's ECPetPlugin.java, plus the other "easecation:*"
  identifiers used by ECPet's pet classes (skylantern, tiepimake, trophy, dragon_mount, ...);

kept only when the Bedrock resource pack (ec_hub, the zip that Geyser serves) defines a client entity
with that identifier. Registering an identifier without a client definition only adds a name to
AvailableEntityIdentifiers; the client would render nothing, so those ids are listed under
"excluded" for review instead.

Usage (stdlib only, Python 3.9+):

    python tools/gen_custom_entities.py \
        --codefuncore E:/ECDev/ec-java-server-integration-research/sources/CodeFunCore \
        --ec-hub E:/ECDev/ornament-work/geyser-packs/ResourcePacks/ec_hub.zip

--ec-hub accepts the packed zip or an unpacked pack directory. Run with --check to fail (exit 1)
when the committed file's ids differ from what the sources produce.

Ids inside commented-out code are ignored: OrnamentManager keeps four retired riding ornaments
(back_ss1_shenying_slj, head_crown_supreme_vip, head_crown_diamond_vip, prefix_test) in /* */ blocks,
which is also why ec_hub has no definitions for them.
"""
from __future__ import annotations

import argparse
import json
import re
import sys
import zipfile
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
OUTPUT = REPO / "geyser" / "src" / "main" / "resources" / "custom-entities.json"
ORNAMENT_SOURCE = "CodeFunCore/src/main/java/net/easecation/codefuncore/application/ornament/OrnamentManager.java"
PET_SOURCE = "ECPet/src/main/java/net/easecation/ecpet/ECPetPlugin.java"
PET_SOURCE_DIR = "ECPet/src/main/java"

# Same order and defaults as CodeFunCore ECEntityProperties.registerCustomProperties (minecraft:player);
# the Bedrock client indexes properties by registration order.
PLAYER_PROPERTIES = [
    {"identifier": "easecation:custom", "type": "bool", "default": False},
    {"identifier": "easecation:custom_spectator", "type": "bool", "default": False},
    {"identifier": "easecation:custom_armor_status", "type": "bool", "default": False},
    {"identifier": "easecation:defense", "type": "bool", "default": False},
]


def literals(path: Path, prefix: str) -> list[str]:
    """Identifier literals with this prefix, plus `"prefix_" + var` inside `for (String var : new String[]{...})`."""
    text = strip_comments(path.read_text(encoding="utf-8"))
    found = set(re.findall(r'"(' + re.escape(prefix) + r'[a-z0-9_]*[a-z0-9])"', text))
    for m in re.finditer(r'"(' + re.escape(prefix) + r'[a-z0-9_]*)"\s*\+\s*(\w+)', text):
        loops = list(re.finditer(r'for\s*\(\s*String\s+' + m.group(2) + r'\s*:\s*new\s+String\[\]\s*\{([^}]*)\}',
                                 text[:m.start()]))
        if not loops:
            raise SystemExit(f"{path}: cannot expand {m.group(0)}")
        found.update(m.group(1) + v for v in re.findall(r'"([a-z0-9_]+)"', loops[-1].group(1)))
    return sorted(found)


def strip_comments(text: str) -> str:
    # Java sources and Bedrock pack JSON may contain // and /* */ comments; drop them outside literals.
    out, i, in_str = [], 0, False
    while i < len(text):
        c = text[i]
        if not in_str and c == "'" and i + 2 < len(text):
            # Java char literal such as '"' or '\'' (must not open a string)
            end = text.find("'", i + 3 if text[i + 1] == "\\" else i + 2)
            if 0 < end - i <= 7:
                out.append(text[i:end + 1])
                i = end + 1
                continue
        if in_str:
            out.append(c)
            if c == "\\" and i + 1 < len(text):
                out.append(text[i + 1])
                i += 1
            elif c == '"':
                in_str = False
        elif c == '"':
            in_str = True
            out.append(c)
        elif text.startswith("//", i):
            while i < len(text) and text[i] != "\n":
                i += 1
            continue
        elif text.startswith("/*", i):
            end = text.find("*/", i + 2)
            i = len(text) if end < 0 else end + 2
            continue
        else:
            out.append(c)
        i += 1
    return "".join(out)


def client_entity_ids(pack: Path) -> set[str]:
    def entries():
        if pack.is_dir():
            for f in (pack / "entity").rglob("*.json"):
                yield str(f.relative_to(pack)), f.read_bytes()
        else:
            with zipfile.ZipFile(pack) as z:
                for name in z.namelist():
                    if name.startswith("entity/") and name.endswith(".json"):
                        yield name, z.read(name)

    ids = set()
    for name, raw in entries():
        try:
            doc = json.loads(strip_comments(raw.decode("utf-8-sig")))
        except (ValueError, UnicodeDecodeError) as e:
            print(f"warning: cannot parse {name}: {e}", file=sys.stderr)
            continue
        ident = (doc.get("minecraft:client_entity") or {}).get("description", {}).get("identifier")
        if isinstance(ident, str):
            ids.add(ident)
    return ids


def other_pet_ids(source_dir: Path) -> list[str]:
    """Pet identifiers outside the easecation:pet_ naming, e.g. PetSkyLantern's "easecation:skylantern"."""
    found = set()
    for path in sorted(source_dir.rglob("*.java")):
        text = strip_comments(path.read_text(encoding="utf-8"))
        found.update(i for i in re.findall(r'"(easecation:[a-z0-9_]*[a-z0-9])"', text)
                     if not i.startswith("easecation:pet_"))
    return sorted(found)


def build(codefuncore: Path, ec_hub: Path) -> dict:
    ornaments = literals(codefuncore / ORNAMENT_SOURCE, "easecation:ornament_")
    pets = literals(codefuncore / PET_SOURCE, "easecation:pet_") + other_pet_ids(codefuncore / PET_SOURCE_DIR)
    defined = client_entity_ids(ec_hub)
    wanted = ornaments + pets
    return {
        "_comment": "Generated by tools/gen_custom_entities.py; edit the copy in the extension data folder. "
                    "'entities' are registered with addCustomEntity at startup; 'playerProperties' are "
                    "registered on minecraft:player. Other keys are informational.",
        "entities": [i for i in wanted if i in defined],
        "playerProperties": PLAYER_PROPERTIES,
        "excluded": {
            "reason": "referenced by the server sources but no client entity definition in ec_hub",
            "ids": [i for i in wanted if i not in defined],
        },
        "sources": {
            "ornaments": ORNAMENT_SOURCE + f" ({len(ornaments)} ids)",
            "pets": PET_SOURCE_DIR + f" ({len(pets)} ids)",
            "pack": ec_hub.name + f" ({len(defined)} client entities)",
        },
    }


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--codefuncore", type=Path, required=True, help="CodeFunCore repository root")
    p.add_argument("--ec-hub", type=Path, required=True, help="ec_hub.zip or unpacked ec_hub directory")
    p.add_argument("--output", type=Path, default=OUTPUT)
    p.add_argument("--check", action="store_true", help="only compare with the existing output")
    a = p.parse_args()

    generated = build(a.codefuncore, a.ec_hub)
    text = json.dumps(generated, ensure_ascii=False, indent=2) + "\n"
    if a.check:
        def content(d):  # "sources" only records where the data came from
            return {k: v for k, v in d.items() if k != "sources"}
        same = a.output.exists() and content(json.loads(a.output.read_text(encoding="utf-8"))) == content(generated)
        print("up to date" if same else f"{a.output} is stale")
        return 0 if same else 1
    a.output.write_text(text, encoding="utf-8", newline="\n")
    data = json.loads(text)
    print(f"wrote {a.output}: {len(data['entities'])} entities, "
          f"{len(data['excluded']['ids'])} excluded: {', '.join(data['excluded']['ids'])}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
