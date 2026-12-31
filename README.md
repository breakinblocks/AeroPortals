# AeroPortals

Sail your [Create: Aeronautics](https://www.curseforge.com/minecraft/mc-mods/create-aeronautics) airship through a portal and the whole ship goes with you. Players, passengers, decorations, and item frames travel together. AeroPortals is the bridge between Create's airships ([Sable](https://www.curseforge.com/minecraft/mc-mods/sable) physics) and Minecraft's portal system.

> Status: public beta. The core flow is covered by automated GameTests, including transfer rollback and recovery checks, but expect rough edges. See [Known limitations](#known-limitations).

## Warning

[Sable](https://www.curseforge.com/minecraft/mc-mods/sable) is a deeply intrusive physics mod and stability is never guaranteed. **Always back up your worlds before flying through portals.** If something goes wrong, please report it on our [issue tracker](https://github.com/breakinblocks/AeroPortals/issues) with logs and a reproduction case. We will do our best to accommodate new feature requests alongside bug fix updates.

## What it does

- **Nether portals** Fly your airship into a nether portal and you and the ship arrive on the other side. Wide ship? Build a wide portal. AeroPortals matches the source portal's dimensions at the destination and generates one if needed. The linking portal is always placed inside the playable layer of the Nether, never on top of the bedrock roof, even if your source portal was at a high Y in the Overworld.

- **End portals** Sail onto a vanilla End portal or Irregular Implements' artificial End portal and the ship lands at the vanilla End spawn point. The 5x5 obsidian spawn pad is rebuilt if missing. Travelling back from the End drops you near world spawn.

- **Portal Controllers** Build a Portal Controller into your ship and jump the whole ship to any Portal Beacon you can use, in the same dimension or another one. No portal frame needed. See [Portal Controllers](#portal-controllers).

- **Onboard portal jump drives** (off by default; enable `onboard_portal_jumps` in the server config). Build a nether portal into your ship and light it mid-flight: after a short countdown the whole ship jumps to the other dimension, portal and all. A matching portal is linked or built beside your arrival unless `onboard_generate_destination_portal` is disabled; then the jump uses scaled coordinates and a clear landing spot. Failed jumps tell nearby riders and retry while the portal stays lit. Break or extinguish the portal to abort, and re-light it after a successful jump to charge again.

- **Non-destructive landings** If your destination is blocked by terrain or builds, AeroPortals lifts your ship straight up until it finds clear air and puts it down there, so arriving beside a portal built into a hillside or on the ground does not cost you the trip. Ships travelling together are lifted by the same amount and keep their formation. In the Nether and other dimensions with a roof, the ship is never lifted above the bedrock ceiling. If there is no clear space above either, AeroPortals tells you in chat which block is in the way and cancels the teleport: your ship stays where it is, and the destination side is never modified. Server admins who would rather have big ships carve their own landing zone can enable `clear_destination_blocks` in the server config: blocking blocks at the destination are then destroyed (without drops) instead of cancelling the trip. Portal blocks, portal frames, and unbreakable blocks are always left intact.

- **Aether portals** (when [The Aether](https://www.curseforge.com/minecraft/mc-mods/aether) is installed). Same idea as nether portals but with glowstone frames and the Aether dimension.

- **Ars Nouveau warp portals** (when [Ars Nouveau](https://www.curseforge.com/minecraft/mc-mods/ars-nouveau) is installed). Use a Warp Scroll to configure the portal's destination, then fly your ship into it. The ship lands on top of the configured warp position.

- **Draconic Evolution portals** (when [Draconic Evolution](https://www.curseforge.com/minecraft/mc-mods/draconic-evolution) is installed). Build a Dislocator Receptacle portal with a configured Dislocator and fly your ship through. The ship lands on the receptacle's stored target.

- **Deeper and Darker portals** (when [Deeper and Darker](https://www.curseforge.com/minecraft/mc-mods/deeperdarker) is installed). Same idea as nether portals but with reinforced deepslate frames, leading to The Otherside.

- **Deep Waters portals** (when [Elliemore's Deep Waters](https://www.curseforge.com/minecraft/mc-mods/elliemores-deep-waters) is installed). Fly or sail through a lit cobbled deepslate portal to the underwater dimension. AeroPortals links a matching exit or builds one if portal generation is enabled. The same portals carry ships back to the Overworld.

- **Twilight Forest portals** (when [The Twilight Forest](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest) is installed). Lower your ship onto a lit portal pool until the hull touches it. The ship comes out over the linked pool on the other side, the same one a player walking through would reach, and a ship that dives in comes back out climbing instead of falling. One-way return pools carry nobody, and if the Twilight Forest config locks the portal behind an advancement, a ship with anyone aboard who has not earned it stays put.

- **Pina colada teleport** (when [Tropicraft](https://www.curseforge.com/minecraft/mc-mods/tropicraft) is installed). Drink a pina colada while sailing your airship and you and the ship travel to the Tropics. Drink another in the Tropics to come home.

- **TelePastries cakes** (when [TelePastries](https://www.curseforge.com/minecraft/mc-mods/telepastries) is installed). Right-click any TelePastries cake (Overworld, Nether, End, Twilight, Lost City, or the three configurable custom cakes) while on your airship and the ship travels to that cake's dimension with you.

- **Create: Ender Gateway portals** (when [Create: Ender Gateway](https://modrinth.com/mod/create-ender-gateway) is installed). Fly your ship into a linked gateway and it comes out at the partner gateway on the other side, in either direction between the Overworld and the End.

- **Create: Teleporters portals** (when [Create: Teleporters](https://www.curseforge.com/minecraft/mc-mods/create-teleporters) is installed). Fly your ship into a custom portal frame and it travels to the portal's configured destination, whether that is a set of TP Link coordinates or another linked portal, in any dimension.

- **Roped ships travel as a set** (when [Create: Simulated](https://www.curseforge.com/minecraft/mc-mods/create-aeronautics) is installed). Fly one of a pair of roped ships into a portal and its partner comes through with it, still on the rope, however far apart they are. The rope keeps its length and stays attached to the same connectors on both ships.

- **Control links stay connected.** Drive By Wire and Drive-By-Sable cable connections and Gadgets & Gizmos contraption links move with their ships. Cross-dimension travel is rejected if a link has an endpoint outside the travelling group, keeping that connection intact.

- **Dimension stacking** (when [Stackable Planar Dimensions](https://www.curseforge.com/minecraft/mc-mods/stackable-planar-dimensions) or [Forgiving World](https://www.curseforge.com/minecraft/mc-mods/forgiving-world) is installed). Fly your airship down through the floor or up past the ceiling of a stacked dimension and the whole ship crosses into the adjoining dimension with everyone aboard, using the stack layout, heights, and coordinate scaling from that mod's config.

- **AE2 spatial storage** (when [Applied Energistics 2](https://www.curseforge.com/minecraft/mc-mods/applied-energistics-2) is installed). Park your airship inside a Spatial IO Port capture area and it travels into the spatial storage cell with the rest of the region, then comes back out wherever the cell is deployed. The whole ship must fit inside the pylon area or it is left behind; docked or roped-together ships travel as a group and must all fit. While stored, the ship is held in stasis (no gravity inside the storage dimension) and resumes normal flight when deployed.

## Portal Controllers

A Portal Controller is a warp drive you build into your airship. It opens a portal that sweeps over the ship and brings you out at a Portal Beacon.

### Building one

1. Place a Portal Controller on your ship with 8 Portal Casings around it, making a flat 3x3. Leave the 3x3 layer above it empty.
2. Place a Portal Beacon where you want to arrive. Give it a name, and set it to public or private. Only you can travel to your private beacons.
3. Feed the controller rotation and fuel through any of the casings.
4. Right-click the controller, pick a beacon, and press Charge. When it is ready, press Jump. A redstone pulse also launches a ship that is ready.

JEI shows the recipes, fuels and structure, and there are Ponder scenes when Create is installed.

| Block | What it does |
|---|---|
| Dimensional Portal Controller | Travels within the dimension it is in |
| Interdimensional Portal Controller | Travels to other dimensions, and within one as well |
| Portal Casing | The 8 blocks around a controller. Rotation, fuel, fluids and FE go in through them |
| Portal Beacon | Marks a place a controller can travel to |
| Field Coil | Lets the controller move a heavier ship. Put them anywhere on the ship that has the controller |

### What a trip costs

Controllers need Create rotation (at least 32 RPM) and fuel by default. Without Create, they only need fuel. Heavier ships, longer trips and changing dimension all cost more. The controller screen shows what the trip needs before you leave.

| Fuel | Units |
|---|---|
| Chorus Fruit | 20 |
| Ender Pearl | 100 |
| Eye of Ender | 150 |
| Dragon's Breath | 250 |
| Nether Star | 5000 |
| Antimatter Pellet (Mekanism) | 10000 |

A controller can move 2000 mass by itself, and each Field Coil adds 1000. Docked and roped ships count towards the weight.

Cancelling a jump, or finding the arrival spot blocked, costs nothing. Losing rotation, a casing or a needed Field Coil during the countdown stops the jump and uses a quarter of its fuel.

Prefer less movement on screen? The client config has options for reduced motion, camera shake, flashes, particles, the tunnel sound and the view through portals.

### ComputerCraft

With [CC: Tweaked](https://www.curseforge.com/minecraft/mc-mods/cc-tweaked) installed, computers can pick a public beacon, charge and jump, and can tell when a ship is arriving at a beacon. See `docs/COMPUTERCRAFT.md`.

### For pack makers

Rotation, fuel and FE can each be turned on or off, for each controller. Datapacks can add fuels, make a dimension need an item in the controller, and choose the look and sounds of each trip. See `docs/PORTAL_CONTROLLERS.md`, and `docs/KUBEJS.md` for scripts.

## Who comes with you

When the ship teleports, these passengers come along:
- **Players** standing on the ship
- **Decorations and storage**: paintings, item frames (and what's inside them), armor stands, all minecart variants, block/item/text displays
- **Functional bits**: Create seats and contraptions, Create: Aeronautics propellers and sails, Botania mana/corporea bursts, snow golems, leash knots

These do NOT come along:
- Mobs (cows, zombies, villagers, ...)
- Dropped items
- Projectiles, falling blocks

This matches what already happens when you fly your ship around normally: those entities fall off. The portal teleport behaves the same way.

### Want cows on your airship?

Drop in a one-file datapack at `data/sable/tags/entity_type/retain_in_sub_level.json`:

```json
{
  "replace": false,
  "values": [
    "minecraft:cow",
    "minecraft:villager",
    "minecraft:wolf"
  ]
}
```

Multiple datapacks merge cleanly, so several mods can add to this tag without stepping on each other.

## Commands

### `/aeroportals teleport <dimension> [x y z]` (op only)

OP-level command (permission level 2). Teleports you and the airship you're riding to the named dimension. Autocompletes the dimensions available to your server:

- `overworld`, `nether`, `end` always
- `aether` when Aether is installed
- `tropicraft` when Tropicraft is installed
- `otherside` when Deeper and Darker is installed
- `twilight_forest` when Twilight Forest is installed
- You can also type any custom dimension as `namespace:path` directly

Without coordinates, the ship lands at a sensible spot in the destination: the obsidian platform for the End, somewhere safe above the surface for everything else.

Add three coordinates after the dimension to pick the landing spot yourself, for example `/aeroportals teleport kubejs:deep_space -1000 ~ -1000`. Coordinates are absolute positions in the destination dimension; the command does not apply nether-style coordinate scaling to them. Each coordinate also accepts `~` or `~offset`, relative to the spot the command would have picked on its own, so `~ ~ ~` is the same as leaving them off. The Y coordinate is where the bottom of your airship (or your feet, without a ship) ends up. Note that `execute positioned` does not affect this command; use the explicit coordinates instead.

### `/aeroportals methods` (op only)

Lists every way of travelling AeroPortals knows about, with the id you would put in the config to switch it off and whether it is currently on. See [Turning travel methods off](#turning-travel-methods-off).

### `/aeroportals ships [dimension]` (op only)

Lists the airships in a dimension, with coordinates and an id for each one. Ships show as `flying` when they are loaded and running, `parked` when the game has set them aside because nobody is nearby, and `stored` when they are only in the save file. Parked and stored ships come back on their own when a player gets close to them. Without a dimension it lists the one you are standing in.

### `/aeroportals recover <id>` (op only)

Brings the airship with that id to where you are standing. Use it when a ship has ended up somewhere nobody can get to. Take the id from `/aeroportals ships`, run the command in the dimension the ship is in, and stand somewhere with room for it to sit.

## For server admins

### Requirements

AeroPortals adds blocks and items, so the server and every player need it installed, in the same version.

| Mod | Range | Required? |
|---|---|---|
| Minecraft | 1.21.1 | yes |
| NeoForge | 21.1.230+ | yes |
| [Sable](https://www.curseforge.com/minecraft/mc-mods/sable) | 2.0.3 to <3.0 | yes |
| [Create](https://www.curseforge.com/minecraft/mc-mods/create) | 6.0+ | optional (needed to actually build airships) |
| [The Aether](https://www.curseforge.com/minecraft/mc-mods/aether) | 1.5+ | optional |
| [Ars Nouveau](https://www.curseforge.com/minecraft/mc-mods/ars-nouveau) | 5.11+ | optional |
| [Tropicraft](https://www.curseforge.com/minecraft/mc-mods/tropicraft) | 9.8+ | optional |
| [Draconic Evolution](https://www.curseforge.com/minecraft/mc-mods/draconic-evolution) | 3.1+ | optional |
| [Deeper and Darker](https://www.curseforge.com/minecraft/mc-mods/deeperdarker) | 1.3+ | optional |
| [Elliemore's Deep Waters](https://www.curseforge.com/minecraft/mc-mods/elliemores-deep-waters) | 26.01 | optional |
| [The Twilight Forest](https://www.curseforge.com/minecraft/mc-mods/the-twilight-forest) | 4.8+ | optional |
| [Applied Energistics 2](https://www.curseforge.com/minecraft/mc-mods/applied-energistics-2) | 19.2+ | optional |
| [Stackable Planar Dimensions](https://www.curseforge.com/minecraft/mc-mods/stackable-planar-dimensions) | 1.9+ | optional |
| [Forgiving World](https://www.curseforge.com/minecraft/mc-mods/forgiving-world) | 4.7+ | optional |
| [CC: Tweaked](https://www.curseforge.com/minecraft/mc-mods/cc-tweaked) | 1.115+ | optional |
| [Create: Teleporters](https://www.curseforge.com/minecraft/mc-mods/create-teleporters) | 2.0.2+ | optional |
| [Create: Ender Gateway](https://modrinth.com/mod/create-ender-gateway) | 1.1+ | optional |

If an optional mod isn't installed, that integration is simply inactive: no errors, no warnings, no overhead.

### Config

`config/aeroportals-server.toml` is generated on first server launch.

| Key | Default | What it does |
|---|---|---|
| `detection.scan_interval_ticks` | `5` | How often the mod checks if your airship is touching a portal (in server ticks; 20 = 1 second). |
| `detection.verbose_logging` | `false` | Write detailed teleport diagnostics to the debug log. Turn on when reporting issues. |
| `detection.max_sublevel_aabb_volume` | `200000.0` | Skip teleporting any ship larger than this volume. Sanity guard so a wildly-misconfigured ship doesn't trigger a teleport. |
| `teleport.portal_cooldown_ticks` | `200` | After teleporting, the ship is locked out of portals for this long (in ticks). Prevents a ship from immediately re-teleporting back through the destination portal. |
| `teleport.dest_portal_search_radius` | `128` | How far AeroPortals looks for an existing matching portal at the destination before deciding to build a new one. |
| `teleport.generate_matching_portal` | `true` | If `false`, the teleport aborts when no destination portal is found instead of building one. |
| `teleport.onboard_portal_jumps` | `false` | Enable charged jumps from nether portals built on a ship. |
| `teleport.onboard_generate_destination_portal` | `true` | Link or build a destination portal for onboard jumps. Disable for portal-free arrivals, regardless of `generate_matching_portal`. |
| `teleport.onboard_jump_delay_ticks` | `100` | Charge time before an onboard jump. |
| `teleport.clear_destination_blocks` | `false` | Destroy breakable landing obstructions after the ship group successfully loads. |
| `teleport.clear_velocity_on_arrival` | `false` | If `true`, ships arrive from a teleport standing still. By default they keep their momentum. |
| `teleport.match_player_portal_size` | `true` | When a player walks through a portal and a new one is built on the other side, make it the same size as the one they entered. |
| `safety.catch_falling_ships` | `true` | Catch an airship that falls out of the bottom of a dimension and set it down safely. Without this the physics engine destroys the ship and everything on board once it is far enough below the world, with no drops. |
| `safety.catch_ships_below_floor` | `64` | How far below the bottom of a dimension a ship has to fall before it is caught. |
| `travel_methods.disabled` | `[]` | Ways of travelling AeroPortals should leave alone. See [Turning travel methods off](#turning-travel-methods-off). |
| `warp_drive.dimensional.*` | | Settings for the Dimensional Portal Controller. |
| `warp_drive.interdimensional.*` | | Settings for the Interdimensional Portal Controller. |
| `warp_drive.destination_view.*` | | Whether portals show the real place on the other side, and how much server time and bandwidth that may use. |

The controller settings that change the most for players:

| Key, under each controller | Default | What it does |
|---|---|---|
| `enabled` | `true` | Turn this controller off completely. |
| `rotation.enabled` | `true` | Need Create rotation to charge. Ignored when Create is not installed. |
| `fuel.enabled` | `true` | Need fuel for each trip. |
| `fe.enabled` | `false` | Need FE for each trip. |
| `computer_control` | `true` | Let ComputerCraft computers use this controller. When off, they can only read it. |
| `coils.enabled` | `true` | Limit how heavy a ship can be without Field Coils. |
| `failure_mode` | `FIZZLE` | What happens when a jump fails during the countdown: `NONE` costs nothing, `FIZZLE` uses a quarter of the fuel, `EXPLODE` also sets off an explosion at the controller. |
| `max_distance` | `0` | Longest trip in blocks. `0` means no limit. |
| `blocked_dimensions` | `[]` | Dimensions this controller cannot travel to. |

### Turning travel methods off

Every way of travelling has an id, and listing an id in `travel_methods.disabled` stops AeroPortals acting on it. The portal, drink, or cake keeps working for players on foot; it just stops carrying airships. Disabling vanilla portals but keeping the Aether looks like this:

```toml
[travel_methods]
	disabled = ["nether", "end"]
```

| Id | What it covers |
|---|---|
| `nether` | Nether portals, and onboard portal jump drives |
| `end` | End portals |
| `aether` | Aether portals |
| `ars_nouveau` | Ars Nouveau warp portals |
| `draconic` | Draconic Evolution portals |
| `deeper_darker` | Deeper and Darker portals |
| `deep_waters` | Elliemore's Deep Waters portals |
| `create_teleporters` | Create: Teleporters portals |
| `twilight_forest` | Twilight Forest portal pools |
| `ender_gateway` | Create: Ender Gateway portals |
| `pina_colada` | Drinking a pina colada |
| `telepastries` | TelePastries cakes |
| `ae2_spatial` | AE2 spatial storage capture and deploy |
| `dimension_stack` | Flying through the floor or ceiling of a stacked dimension |
| `warp_drive` | Portal Controllers |
| `kubejs` | Every portal added by a KubeJS script |

Portals added by other mods or by a single KubeJS script can be listed by their own id too. Run `/aeroportals methods` in game to see every id on your server and whether it is on.

### Crash safety

AeroPortals journals every ship in the travelling group and its captured attachments before removing any
source ship. Recovery entries remain until destination saves and source removal are verified. An
interrupted transfer is recovered on startup, normally by restoring the whole group at its source.
Unreadable entries or missing compatibility mods leave the recovery data intact for a later retry.

## Known limitations

- **Docks need re-docking after a change of dimension.** Docked ships travel together and stay in formation, and the connectors, springs, winches and swivel plates keep track of what they were attached to. After a trip within the same dimension the docks lock again by themselves. After a trip to another dimension you have to re-dock by hand. Ropes stay attached either way.
- **Roped ships have to be loaded.** If the ship on the other end of a rope isn't loaded, an ordinary portal can leave it behind. A Portal Controller refuses to jump instead, and tells you why.
- **Portals from mods we haven't covered aren't recognized on their own.** Mystcraft and friends do nothing by default. Besides Portal Controllers, the supported travel methods today are vanilla nether and end portals, Aether, Ars Nouveau, Draconic Evolution, Deeper and Darker, Deep Waters, Twilight Forest, Create: Teleporters, Create: Ender Gateway, TelePastries cakes, Tropicraft pina coladas, AE2 spatial storage, and dimension stacking (Stackable Planar Dimensions / Forgiving World). Anything else needs teaching: a pack can add a portal with a KubeJS script and a mod can add one through the API, both without waiting on us. See `docs/KUBEJS.md` and `docs/API.md`, or open an issue and we will look at adding it.
- **Speed slightly drops per teleport.** Each portal trip costs about 10% of your velocity (Sable's reload setting). Tune `sub_level_velocity_retained_on_load` in Sable's config if you want full preservation.

## Want support for another portal or dimension?

Open an issue on the [GitHub issue tracker](https://github.com/breakinblocks/AeroPortals/issues). We're open to adding support for additional portal mods and custom dimensions: just let us know which mod you'd like to see and we'll take a look.

## For mod developers

The full API, with Maven coordinates, is in `docs/API.md`.

AeroPortals fires `SubLevelTransferEvent` on the NeoForge event bus after each teleport, with the new SubLevel, source/destination dimensions, and translation vector. Useful if your mod tracks cross-SubLevel positions (e.g. docking pairs, partner references) that need updating after a move.

## License

PolyForm Shield License 1.0.0 AND PolyForm Perimeter License 1.0.0. Use must comply with both; see [LICENSE.md](LICENSE.md).
