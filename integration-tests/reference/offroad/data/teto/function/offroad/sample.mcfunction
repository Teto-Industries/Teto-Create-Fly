data modify storage teto:offroad samples append value {}
execute store result storage teto:offroad samples[-1].tick int 1 run time query gametime
execute centered_in_sub_level @l run function teto:offroad/measure
