# AeroPortals and ComputerCraft

With [CC: Tweaked](https://www.curseforge.com/minecraft/mc-mods/cc-tweaked) installed, a computer can fly your ship
between Portal Beacons. Portal Controllers and Portal Beacons are peripherals: put a computer or a wired modem against
one.

## Autopilot example

Save this as `startup.lua` on a computer touching any casing of the controller. It charges for a beacon called `Home`
and jumps when ready.

```lua
local controller = peripheral.find("portal_controller")

if controller.getState() == "idle" then
  local ok, why = controller.selectBeacon("Home")
  if ok then ok, why = controller.charge() end
  if not ok then error(why, 0) end
end

while true do
  local state = controller.getState()
  if state == "ready" then
    local ok, why = controller.jump()
    if not ok then print(why) end
  elseif state == "idle" or state == "cooldown" then
    break
  end
  sleep(1)
end
```

A computer aboard restarts when the ship arrives, so use `startup.lua` and check `getState()` first. After a trip the
state is `cooldown`.

## Portal Controller

Type `portal_controller`. Any block of a finished controller works.

| Method | Returns |
|---|---|
| `getState()` | `idle`, `charging`, `ready`, `countdown` or `cooldown` |
| `getStatus()` | A table: `state`, `message`, `progress` (0 to 1), `secondsLeft`, `interdimensional`, `canControl`, and `fuel`, `fuelCapacity`, `energy`, `energyCapacity`, `speed`, `speedNeeded` when the controller uses them |
| `getBeacons()` | A list of public beacons, each with `id`, `name`, `dimension`, `x`, `y`, `z` |
| `getTarget()` | The picked beacon, or `nil` and a reason |
| `getTrip()` | What the trip needs, or `nil` and a reason. See below |
| `selectBeacon(name or id)` | `true`, or `false` and a reason |
| `charge()` | `true`, or `false` and a reason |
| `jump()` | `true`, or `false` and a reason |
| `cancel()` | `true`, or `false` and a reason. During the countdown it goes back to `ready`, otherwise it stops the controller |

`getTrip()` gives `dimension`, `distance`, `ships`, `mass`, `massLimit`, `coils`, `fuelNeeded`, `energyNeeded`,
`stressPerRpm`, `artifacts` (item ids, any one of them is enough), `canStart` and `missing` (what is still needed).
While the controller is running it also has `arrival`: `loading`, `clear` or `blocked`.

Names ignore upper and lower case. If two beacons share a name, use the id.

## Portal Beacon

Type `portal_beacon`.

| Method | Returns |
|---|---|
| `getName()` | The name, or `nil` and a reason if the beacon is private |
| `getId()` | The id to use with `selectBeacon` |
| `isPublic()` | `true` or `false` |

## Events

| Event | Values after the event name |
|---|---|
| `aeroportals_state` | side, state, message. The controller changed state |
| `aeroportals_incoming` | side, ship id, ship name, seconds. A ship has started its countdown to this beacon |
| `aeroportals_arrived` | side, ship id, ship name. The ship is here |
| `aeroportals_cancelled` | side, ship id, ship name. The ship is not coming after all |

The message and ship name can be `nil`. The beacon events only reach a computer whose chunk is loaded. ComputerCraft
drops events that happen while a program waits for a method, so check `getState()` as well as listening for
`aeroportals_state`.

## Private beacons

Computers can only see, pick and charge for public beacons, whoever placed the computer. If a player charges the
controller for their private beacon, a computer can launch or cancel that trip, but it isn't told where the ship is
going.

## For server admins

`computer_control` in each controller's section of `config/aeroportals-server.toml` is on by default. Turn it off and
computers can still read the controller, but not use it.
