data modify storage teto:airflow results append value {}
data modify storage teto:airflow results[-1].age set from entity @e[tag=teto_lift,limit=1] Age
data modify storage teto:airflow results[-1].control set from entity @e[tag=teto_control,limit=1] Pos[1]
data modify storage teto:airflow results[-1].lift set from entity @e[tag=teto_lift,limit=1] Pos[1]
data modify storage teto:airflow results[-1].velocity set from entity @e[tag=teto_lift,limit=1] Motion[1]
kill @e[tag=teto_lift]
kill @e[tag=teto_control]
execute unless data storage teto:airflow results[4] run schedule function teto:drop 5t
