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
| Partial | Machinery and flight | [Regression tests](fixes.md) cover moving tools, transfers, lift and a VB-01 landing via server key events, not physical client controls or a paired reference mission. Horizontal belt travel rounded to zero at multi-million-block coordinates. |
| Partial | Rendering | RX 7700 XT suites passed. Iris disables Flywheel instancing; Voxy falls back in the End (`inIceCaves`). See Wave 5 for frame tails under shared GPU load. |
| Still open | Gameplay | Physical key remapping, long rail routes, collision and recovery under load, two-player handoffs and sustained mobile production. |
| Still open | Deployment | Matched [full-pack](migration.md) multiplayer, copied-world rollback and authenticated joins. |

VB-01 (`d11780cc`, `d9093d1a`) ran `scripts/restart vb01`: server typewriter W/A then Q, +39.86 blocks peak, landing +0.002, stop while assembled and recover in a second JVM. Checked hull, two swivels and both rotor identities, controls, 270 blocks, 8+10 emeralds, six glue boxes and removal of three bodies. This was scripted pilot input, not a seated client mission.

## Wave 5 · measured multiplayer

Desktop RX 7700 XT, headless sway, OpenGL, two 1280×720 full-pack clients (distance 12), Complementary Reimagined r5.10.1 + Euphoria 1.11.7. Dedicated **pair** server, view 12 / simulation 8, not the 39-mod server. Run `scripts/convoy DH_DIRECTORY VOXY_IRIS_DIRECTORY`. Three simultaneous 1,245-block assemblies, each with a 1,154-block shell, 20 lanterns, 17 waterlogged slabs, four −128 RPM drives and switched redstone. Scripted trajectories, not autonomous lift or flowing tanks. A seated rider stayed aboard; the observer quit at tick 1,200 and joined again at 1,595.

- 3,600 samples / 179.954 s (20.01 TPS rounded, first tick start through last tick work). Server tick callbacks p50/p95/p99/max **4.913/7.726/12.321/26.152 ms**, zero >50 ms. Compressed outbound payload over the whole interval: rider **157,674 B/s**, observer **45,388 B/s** including absence and rejoin. Heap at 600-tick intervals: 856, 480, 703, 761, 770, 729 MB; not a retained-heap or long-term leak test.
- Mean FPS; frame interval p50/p95/p99 ms: DH rider **3.57; 33.334/1000.006/1066.669**. Voxy observer **83.20; 8.334/33.334/33.335**, then **68.57; 8.334/33.334/33.335**. Shared GPU and window focus, Dynamic FPS enabled. The rider's one-second stalls make this unsuitable for an FPS acceptance claim. Do not infer the cause or compare renderers from this run.
- All three connections received 18 distinct full plot chunks, zero repeats. Both clients and server checked dismount, sampled restored hull cells and empty plot tracking. Server restart found no bodies or retained plot chunks. Not a visual census of every block. The original paired server lacked Farmer's Delight, so client tag errors were real; the launcher now includes its matching jar.

Final 3,600-tick replay (`cv6.log`, 179.953 s) included the live flush before measurement, matching Farmer's Delight and all fixes. Both test copies used `config/dynamic_fps.json` with `{"enabled":false}`; no shader change. Observer rejoined at tick 1,554. **20.01 TPS**, MSPT p50/p95/p99/max **4.953/8.116/13.851/40.561**, zero >50. Rider/observer **156,132/44,295 B/s**. Heap MB: 695, 550, 857, 533, 666, 732. Each connection again had 18 plot chunks and zero repeats; cleanup and restart passed. DH **45.22 FPS** (33.331/33.335/33.338 ms); Voxy **79.46** (8.334/33.334/33.335), then **68.16** (8.334/33.334/33.335). No tag errors or one-second p95 stalls in this run. Multiple changes and shared focus prevent attributing the difference to one fix.

The 1,200-tick short run (low + Voxy without shaders, Farmer's Delight on the server) passed rejoin and restart with zero repeat plot chunks. Server p50/p95/p99/max 5.101/8.901/15.484/34.102 ms, no ticks over 50 ms. Low averaged 12.55 FPS with a 1,000 ms p95; Voxy averaged 106.58 then 112.32 FPS. Full client staging counts were 68 low, 71 DH, 69 Voxy with Iris and 70 Voxy plain, plus the test probe.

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
