data modify storage teto:flight flights[-1].samples append value {}
execute store result storage teto:flight flights[-1].samples[-1].tick int 1 run time query gametime
execute centered_in_sub_level @l run function teto:flight/measure
