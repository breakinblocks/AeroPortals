# Portal Controllers for pack makers

Everything here is done with config files, datapacks and resource packs. For scripts see
[KUBEJS.md](KUBEJS.md), for Java see [API.md](API.md).

## Config

Each controller has its own section in the world's `serverconfig/aeroportals-server.toml`: rotation, FE, fuel, costs,
Field Coils, failure mode, times, range, artifact slots and blocked dimensions. Rotation, FE and fuel can each be
turned off, in any combination. JEI shows the current values of the ones that are on.

What a trip costs:

```
load = (0.5 + mass / 1000) * (1 + distance / distance_reference)
       * dimension_multiplier, only when changing dimension
fuel = units_per_load * load
FE   = cost_per_load * load
```

`allow_dimension_jump_without_beacon` lets the Interdimensional Portal Controller reach dimensions that have no
Portal Beacon. It is off by default because players could skip your pack's way into a dimension.

## Fuel

Fuels are recipes, with either an item or a fluid.

`data/<namespace>/recipe/<name>.json`

```json
{ "type": "aeroportals:warp_fuel", "ingredient": { "item": "minecraft:blaze_rod" }, "units": 40 }
```

```json
{ "type": "aeroportals:warp_fuel", "fluid": { "fluid": "minecraft:lava", "amount": 250 }, "units": 50 }
```

An item or fluid portion is only taken when all of its units fit.

## Dimension artifacts

A rule makes a dimension need an item in one of the controller's artifact slots. There are no rules by default.
This one needs an eye of ender for the End:

`data/<namespace>/aeroportals/dimension_artifacts/<name>.json`

```json
{ "to": "minecraft:the_end", "artifact": { "item": "minecraft:ender_eye" }, "use": "keep" }
```

| Field | Meaning |
|---|---|
| `to` | Dimension id, or a list of them |
| `from` | Optional. Only applies to trips from this dimension |
| `artifact` | An ingredient: item, tag or list |
| `use` | `keep` (default), `damage` or `consume` |
| `amount` | Durability lost per trip with `damage`. Default 1. Items without durability are not affected |

If several rules match a trip, any one of them is enough. The artifact is only damaged or used up when the ship
arrives. Rules apply to Portal Controllers, not to normal portals.

## Portal looks

A preset picks the look of a trip by destination:

`data/<namespace>/aeroportals/portal_presets/<name>.json`

```json
{ "to": "minecraft:the_nether", "style": "aeroportals:ember_maw", "sounds": "aeroportals:ember_maw" }
```

`from`, `sounds` and `priority` are optional. A preset with `from` beats one without it. The included styles are
`aether_halo`, `clockwork_iris`, `ember_maw`, `ender_veil`, `event_horizon`, `hex_lattice`, `mirror_pool`,
`rune_rings`, `sculk_pulse`, `storm_eye` and `twilight_rift`.

Styles are resource pack files in `assets/<namespace>/portal_styles/<name>.json`. Copy one of ours to change its
colours, speed or glow.

## Sounds

A sound set gives each part of a trip a sound. A preset without `sounds` uses the set named after its style.

`data/<namespace>/aeroportals/warp_sounds/<name>.json`

```json
{
  "charge_loop": { "sound": "aeroportals:warp.charge", "volume": 0.6, "pitch": [0.6, 1.4], "range": 32 },
  "tunnel": "minecraft:block.portal.travel",
  "fizzle": "none"
}
```

| Part | Heard |
|---|---|
| `charge_loop` | While charging. Pitch moves from the first value to the second |
| `ready`, `countdown` | Once when ready, then each second of the countdown |
| `open`, `portal_loop`, `close` | At the portal, at both ends |
| `tunnel` | By people aboard |
| `arrive` | At the destination |
| `fizzle` | When a jump fails |

Any sound event works, from any mod or resource pack. `"none"` turns a part off. Parts you leave out use
`aeroportals:default`.
