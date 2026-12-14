data modify storage teto:offroad samples[-1].nw set from block ~ ~ ~ Speed
data modify storage teto:offroad samples[-1].ne set from block ~3 ~ ~ Speed
data modify storage teto:offroad samples[-1].sw set from block ~ ~ ~4 Speed
data modify storage teto:offroad samples[-1].se set from block ~3 ~ ~4 Speed
data modify storage teto:offroad samples[-1].westMotor set from block ~1 ~ ~ Speed
data modify storage teto:offroad samples[-1].eastMotor set from block ~2 ~ ~ Speed
execute store success storage teto:offroad samples[-1].neSource byte 1 run data get block ~3 ~ ~ Source
