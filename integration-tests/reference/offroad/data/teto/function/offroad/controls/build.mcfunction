function teto:offroad/build
fill -32 180 0 47 180 95 minecraft:stone
schedule clear teto:offroad/assemble
schedule function teto:offroad/controls/assemble 20t
# Supports keep lever positions and vehicle mass constant throughout the run.
fill 7 183 11 8 183 11 minecraft:oak_planks
fill 7 184 6 8 184 6 minecraft:oak_planks
fill 7 184 10 8 184 10 minecraft:oak_planks
setblock 6 183 9 minecraft:lever[face=wall,facing=west,powered=false]
setblock 9 183 11 minecraft:lever[face=wall,facing=east,powered=false]
setblock 6 184 6 minecraft:lever[face=wall,facing=west,powered=false]
setblock 9 184 6 minecraft:lever[face=wall,facing=east,powered=false]
setblock 6 184 10 minecraft:lever[face=wall,facing=west,powered=false]
setblock 9 184 10 minecraft:lever[face=wall,facing=east,powered=false]
