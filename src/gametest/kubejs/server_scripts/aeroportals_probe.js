// Probe script for the AeroPortals gametest suite. Exercises the server event surface.
AeroPortalsEvents.preTransfer(event => {
    if (event.label == 'kubejs-veto-probe') {
        event.cancel()
    }
})

ServerEvents.recipes(event => {
    event.recipes.aeroportals.warp_fuel(500, 'minecraft:blaze_rod')
    event.recipes.aeroportals.warp_fuel(50).fluid(Fluid.of('minecraft:water', 250))
})

AeroPortalsEvents.warpCost(event => {
    if (event.style == 'aeroportals:kube_probe') {
        event.fuel = 3
        event.massLimit = event.mass * 2
        event.style = 'aeroportals:ember_maw'
    }
})

AeroPortalsEvents.transfer(event => {
    console.log('AeroPortals moved sub ' + event.subId + ' from ' + event.srcDimension + ' to ' + event.dstDimension)
})
