execute store success storage teto:flight flights[-1].samples[-1].left byte 1 if block ~2 ~1 ~ aeronautics:andesite_propeller[reversed=true]
execute store success storage teto:flight flights[-1].samples[-1].right byte 1 if block ~4 ~1 ~ aeronautics:andesite_propeller[reversed=true]
data modify storage teto:flight flights[-1].samples[-1].leftRPM set from block ~2 ~1 ~ Speed
data modify storage teto:flight flights[-1].samples[-1].leftSpin set from block ~2 ~1 ~ RotationSpeed
# Transform the center and right wingtip to measure travel and attitude.
execute positioned ~3 ~ ~ out_sub_level @i run summon minecraft:marker ~ ~ ~ {Tags:["flight_center"]}
execute positioned ~6 ~ ~ out_sub_level @i run summon minecraft:marker ~ ~ ~ {Tags:["flight_tip"]}
data modify storage teto:flight flights[-1].samples[-1].center set from entity @e[type=minecraft:marker,tag=flight_center,limit=1] Pos
data modify storage teto:flight flights[-1].samples[-1].tip set from entity @e[type=minecraft:marker,tag=flight_tip,limit=1] Pos
kill @e[type=minecraft:marker,tag=flight_center]
kill @e[type=minecraft:marker,tag=flight_tip]
data modify storage teto:flight flights[-1].samples[-1].rightRPM set from block ~4 ~1 ~ Speed
data modify storage teto:flight flights[-1].samples[-1].rightSpin set from block ~4 ~1 ~ RotationSpeed
execute store success storage teto:flight flights[-1].samples[-1].horizontal byte 1 if block ~6 ~ ~ simulated:white_symmetric_sail[axis=y]
