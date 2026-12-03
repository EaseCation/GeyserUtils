# GeyserUtils
- camera shake
- NPC form
- animation
- camera features(require modify geyser's startgamepacket by yourself XP)
- (and thank daoge cmd so much ❤️ XD)

_Install_
- GeyserUtils-Spigot -> your spigot server plugins folder
- GeyserUtils-Velocity -> your velocity proxy (if exists)
- GeyserUtils-Geyser -> your geyser extensions folder

## Observer entity IDs

Paper callers can use `EntityIdQueries.resolve(viewer, javaIds)` to asynchronously obtain the actual
Bedrock IDs tracked by that Geyser connection. The future returns a map excluding missing entities;
signed IDs, including negative local-player IDs, are valid. Do not block the server thread on the future.

Queries use `geyserutils:main` and require the proxy's `geyserutils:entity_ids_v1` registration marker.
They time out after two seconds and are cancelled on disconnect, world change or plugin shutdown.
Both the Spigot plugin and Geyser extension must be updated together. These results resolve identity
only; they are not acknowledgments that a UI or animation has played.

## EaseCation custom entities (riding ornaments, pets) and player properties

### Deployment

Always deploy the three parts from the same build:

- `geyserutils-geyser.jar` → `extensions/` of the Geyser that serves the Bedrock players (on our network the
  Geyser running on Velocity);
- `geyserutils-velocity.jar` → Velocity `plugins/` (if a proxy is used);
- `geyserutils-spigot.jar` → `plugins/` of every Paper backend that calls the API.

Identifiers and player properties are registered while Geyser starts, so changing the config needs a Geyser
restart (a Geyser reload does not register new player properties). The Bedrock client must have the resource
pack that defines the entities and player properties (`ec_hub`).

### `custom-entities.json`

Written to the extension data folder (`extensions/geyserutils/custom-entities.json`) on first start from the
copy bundled in the jar. Comments (`//`, `/* */`) and trailing commas are allowed; unknown keys are ignored.

```jsonc
{
  // custom entity identifiers announced to Bedrock (addCustomEntity) and usable with setCustomEntity
  "entities": ["easecation:ornament_wings_angel", "easecation:pet_crab"],
  // properties registered on minecraft:player, in this order (the client indexes them by order)
  "playerProperties": [
    {"identifier": "easecation:custom", "type": "bool", "default": false},
    {"identifier": "x:level", "type": "int", "min": 0, "max": 3, "default": 0},
    {"identifier": "x:speed", "type": "float", "min": 0, "max": 1}
  ]
}
```

Invalid or duplicate entries are skipped with a warning; at most 32 player properties (Geyser's limit per
entity type, vanilla ones included). If the file cannot be parsed the bundled default is used and the file is
left untouched. The log shows `Loaded custom-entities.json: N custom entities ...` and
`Registered N of M player properties`.

The bundled default lists the 20 active riding ornaments of CodeFunCore `OrnamentManager`, the 96 custom
`easecation:pet_*` pets of `ECPetPlugin` and the 5 other custom pet identifiers used by ECPet's pet classes
(skylantern, tiepimake, trophy, dragon_mount, stonegolem), all defined in `ec_hub` (mogui and ghosarea_goat
have no client definition and are listed under `excluded`), plus the four main-server player booleans `easecation:custom`,
`easecation:custom_spectator`, `easecation:custom_armor_status`, `easecation:defense`. Regenerate it with

```
python tools/gen_custom_entities.py --codefuncore <CodeFunCore checkout> --ec-hub <ec_hub.zip or directory>
```

(`--check` only compares). Ids in commented-out code are ignored; ids without a client entity in the pack are
listed under `excluded` instead of `entities`.

### Spigot API

```java
// next spawn of entityId (within 30 s) uses the custom definition, for this viewer only
PlayerUtils.setCustomEntity(Player viewer, int entityId, String identifier, @Nullable Vector seatOffset)
PlayerUtils.setCustomEntity(Player player, int id, String def)              // unchanged, no seat offset
// change the seat position of a spawned entity
PlayerUtils.sendSeatOffset(Player viewer, int entityId, Vector seatOffset)
// same methods on EntityUtils; property updates (unchanged signatures)
EntityUtils.sendBoolProperty(Player viewer, int entityId, String identifier, Boolean value)
PlayerUtils.sendBoolProperty(Player viewer, Entity entity, String identifier, Boolean value)
```

`seatOffset` is the Bedrock rider seat position (`RIDER_SEAT_POSITION`, the main server's `DATA_SEAT_OFFSET`),
in Bedrock coordinates relative to the vehicle, e.g. `rideOffset × scale` for an ornament on a player. It
replaces the offset Geyser computes, also after later mount, pose or skin updates. Null keeps Geyser's
offset. For entities that were not spawned as custom definitions `sendSeatOffset` only affects the current
mount.

Property updates (`sendBoolProperty`, `sendIntProperty`, `sendFloatProperty` and the bundle variants) apply
to any entity whose type registered the property, including other players and the viewer's own player (pass
the viewer's own entity id). Unregistered names and values outside the property's type or range are ignored.
Values are reset when Bedrock respawns the entity, so send them again after the entity is shown to the viewer.
`registerProperty` only works for properties known at Geyser start; later calls are logged and ignored.

### Wire compatibility

Packets are JSON (Jackson, with class names). The new `seatOffset` field is written only when it is set, so
packets that do not use it are byte-identical to `1.0-ec.2`. Extensions of this fork ignore unknown fields,
so a new plugin with an old extension does not fail: the seat offset is simply not applied, player
properties stay unregistered and their updates are ignored. A new extension accepts everything an old plugin
sends.
