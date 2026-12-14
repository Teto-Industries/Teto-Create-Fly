fill 0 180 0 31 180 63 minecraft:stone
fill 7 183 6 8 183 10 minecraft:oak_planks
# Opposed motors must produce the same signed RPM at all four mounts.
setblock 7 183 6 create:creative_motor[facing=west]{ScrollValue:-64}
setblock 8 183 6 create:creative_motor[facing=east]{ScrollValue:64}
setblock 7 183 10 create:creative_motor[facing=west]{ScrollValue:-64}
setblock 8 183 10 create:creative_motor[facing=east]{ScrollValue:64}
setblock 6 183 6 offroad:wheel_mount[facing=west]{ScrollValue:10,CurrentStack:{id:"offroad:tire",count:1}}
setblock 9 183 6 offroad:wheel_mount[facing=east]{ScrollValue:10,CurrentStack:{id:"offroad:tire",count:1}}
setblock 6 183 10 offroad:wheel_mount[facing=west]{ScrollValue:10,CurrentStack:{id:"offroad:tire",count:1}}
setblock 9 183 10 offroad:wheel_mount[facing=east]{ScrollValue:10,CurrentStack:{id:"offroad:tire",count:1}}
schedule function teto:offroad/assemble 20t
