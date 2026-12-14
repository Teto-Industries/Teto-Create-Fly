data modify storage teto:offroad samples set value []
sable assemble area 6 183 6 9 184 11
function teto:offroad/controls/sample
schedule function teto:offroad/controls/sample 10t
schedule function teto:offroad/controls/sample 20t append
schedule function teto:offroad/controls/turn 25t
schedule function teto:offroad/controls/sample 30t append
schedule function teto:offroad/controls/sample 35t append
schedule function teto:offroad/controls/brake 40t
schedule function teto:offroad/controls/sample 45t append
schedule function teto:offroad/controls/sample 50t append
schedule function teto:offroad/controls/sample 55t append
schedule function teto:offroad/controls/sample 60t append
schedule function teto:offroad/controls/release 65t
schedule function teto:offroad/controls/sample 70t append
schedule function teto:offroad/controls/sample 80t append
