execute centered_in_sub_level @l run setblock ~ ~ ~3 minecraft:lever[face=wall,facing=west,powered=false]
execute centered_in_sub_level @l run setblock ~3 ~ ~5 minecraft:lever[face=wall,facing=east,powered=false]
execute centered_in_sub_level @l run setblock ~ ~1 ~ minecraft:lever[face=wall,facing=west,powered=true]
execute centered_in_sub_level @l run setblock ~3 ~1 ~ minecraft:lever[face=wall,facing=east,powered=true]
execute centered_in_sub_level @l run setblock ~ ~1 ~4 minecraft:lever[face=wall,facing=west,powered=true]
execute centered_in_sub_level @l run setblock ~3 ~1 ~4 minecraft:lever[face=wall,facing=east,powered=true]
function teto:offroad/controls/sample
