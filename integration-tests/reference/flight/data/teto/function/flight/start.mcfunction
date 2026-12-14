# Run once on a fresh world. Inspect data get storage teto:flight after 510 ticks.
forceload add -32 -32 47 47
data modify storage teto:flight flights set value []
schedule function teto:flight/neutral 60t
schedule function teto:flight/horizontal 210t
schedule function teto:flight/edge 360t
