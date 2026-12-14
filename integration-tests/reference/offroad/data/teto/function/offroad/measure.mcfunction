function teto:offroad/speeds
# Transform the chassis midpoint to world coordinates, not the plot address.
execute positioned ~1.5 ~ ~2 out_sub_level @i run summon minecraft:marker ~ ~ ~ {Tags:["teto_road"]}
data modify storage teto:offroad samples[-1].center set from entity @e[type=minecraft:marker,tag=teto_road,limit=1] Pos
kill @e[type=minecraft:marker,tag=teto_road]
