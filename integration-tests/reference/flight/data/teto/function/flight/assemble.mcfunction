data modify storage teto:flight flights append value {samples:[]}
sable assemble area 5 160 8 11 161 8
function teto:flight/sample
schedule function teto:flight/sample 10t
schedule function teto:flight/sample 34t append
schedule function teto:flight/sample 40t append
schedule function teto:flight/finish 45t
