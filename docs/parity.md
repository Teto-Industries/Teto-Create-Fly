# Gameplay parity · Alpha 7 (`da6c3215`)

## Reference builds

- **NeoForge 1.21.1, Java 21:** [Create 6.0.9](https://api.modrinth.com/v2/version/n7NADxiG) is the nominal control. Use [Create 6.0.10](https://api.modrinth.com/v2/version/UjX6dr61) alone (21.1.228), then with [Aeronautics bundle 1.3.0](https://api.modrinth.com/v2/version/w7zlLnea) and [Sable 2.0.0](https://api.modrinth.com/v2/version/NGuyFOeE).
- **Later reference:** Create 6.0.10 + [Aeronautics 1.3.3](https://api.modrinth.com/v2/version/demX2roU) + [Sable 2.0.6](https://api.modrinth.com/v2/version/fg9dTRz9), NeoForge 21.1.247. The paired physics results below use this stack, not 1.3.0.
- **Fabric 26.3, Java 25:** [Create Fly 6.0.9-3](https://api.modrinth.com/v2/version/uVANN3XY) (`580caaa4`) → Teto Create Fly alone → add [Sable 3.0.0](https://github.com/LyXith/sable-port/tree/113035f369cf737b4c8a8c2262c609939d5dab22) → add [Aeronautics 1.3.0](https://github.com/LyXith/create-aeronautics-fly/tree/943753a38209dde0f24eaeacc89240772d9e5581). Apply the [local patches](../ports) for candidate tests.

## Behavior matrix

| Status | Fixture | Observed scope |
|---|---|---|
| Verified at parity | Meshed cogs | Shaft +256 → 0 → −64 RPM on motor removal and reversal, with and without physics. |
| Verified at parity | [Airflow](../integration-tests/reference/airflow) | −256 RPM, item age 20: first lift 8.7517465 vs 8.7517471 blocks; controls fell 1.625. Propeller stress 1,024 SU on both. |
| Verified at parity | [Flight](../integration-tests/reference/flight) | 27 scripted wing and differential thrust samples matched. |
| Verified at parity | [Offroad](../integration-tests/reference/offroad) | Four wheels at 64 RPM: 25.372 forward, zero drift in 40 ticks. Turn/brake differences below 0.000017 blocks and 0.000004°. |
| Known different | Offroad drop start | Maximum center error 1.373 blocks; raising the road one block for a grounded start reduced center and nose errors below 6e−9 blocks. |
| Partial | Machinery and flight | [Regression tests](fixes.md) cover moving tools, transfers, lift and VB-01 takeoff. Scripted translations and bytecode reviews are not paired factory runs or a piloted landing. Horizontal belt travel rounded to zero at multi-million-block coordinates. |
| Partial | Rendering | RX 7700 XT suites passed. Iris disables Flywheel instancing; Voxy falls back in the End (`inIceCaves`). No sustained FPS claim. |
| Still open | Gameplay | Physical key remapping, long rail routes, collision and recovery under load, two-player handoffs and sustained mobile production. |
| Still open | Deployment | [Full-pack profiles and copied-world rollback](migration.md), authenticated joins and production-scale soak. |

## Repeat a comparison

Use separate seed-42 saves. Record hashes, settings, inputs and timing on the reference first. Check exclusions, mixin registration and stubs before inferring behavior. For the linked datapacks use format 121 on 26.3 (both `min_format` and `max_format`).

- **Airflow:** Run `forceload add 0 0`, wait for the chunk, then run `function teto:airflow`. After 200 ticks check `data get storage teto:airflow results` for motion and `data get block 12 81 12` for stress (1,024 SU).
- **Flight:** Run `function teto:flight/start`. After 510 ticks run `data get storage teto:flight`.
- **Offroad:** Run `function teto:offroad/controls/start`. After 160 ticks run `data get storage teto:offroad`.

Compare the flight or Offroad logs from the repository root:

```sh
python3 integration-tests/reference/flight/compare.py official.log fabric.log
python3 integration-tests/reference/offroad/compare.py official.log fabric.log
```

For release tests use lit, active 500–1,000+ block builds with fluids, two observers and Sodium + Iris. Compare tick and frame percentiles, memory, bandwidth and cleanup over repeated runs, not just averages.
