execute positioned ~1.5 ~ ~4 out_sub_level @i run summon minecraft:marker ~ ~ ~ {Tags:["teto_road"]}
data modify storage teto:offroad samples[-1].nose set from entity @e[type=minecraft:marker,tag=teto_road,limit=1] Pos
kill @e[type=minecraft:marker,tag=teto_road]
execute store success storage teto:offroad samples[-1].turnW byte 1 if block ~ ~ ~3 minecraft:lever[powered=true]
execute store success storage teto:offroad samples[-1].turnE byte 1 if block ~3 ~ ~5 minecraft:lever[powered=true]
execute store success storage teto:offroad samples[-1].brakeNW byte 1 if block ~ ~1 ~ minecraft:lever[powered=true]
execute store success storage teto:offroad samples[-1].brakeNE byte 1 if block ~3 ~1 ~ minecraft:lever[powered=true]
execute store success storage teto:offroad samples[-1].brakeSW byte 1 if block ~ ~1 ~4 minecraft:lever[powered=true]
execute store success storage teto:offroad samples[-1].brakeSE byte 1 if block ~3 ~1 ~4 minecraft:lever[powered=true]
