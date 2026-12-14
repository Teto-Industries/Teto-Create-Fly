# Clockwise neighbour on both south-axle mounts: north for west, south for east.
execute centered_in_sub_level @l run setblock ~ ~ ~3 minecraft:lever[face=wall,facing=west,powered=true]
execute centered_in_sub_level @l run setblock ~3 ~ ~5 minecraft:lever[face=wall,facing=east,powered=true]
function teto:offroad/controls/sample
