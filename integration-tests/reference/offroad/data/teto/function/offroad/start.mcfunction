# Run once in a disposable overworld with no other sub-levels.
# After 120 ticks inspect: data get storage teto:offroad
forceload add 0 0 31 63
schedule function teto:offroad/build 60t
