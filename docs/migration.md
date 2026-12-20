# Cumcraft staging and rollback

**Prefer a new world.** Alpha builds are not save converters. Use an isolated Linux host, Java 25, Loader 0.20.1, Minecraft 26.3 and the actual Cumcraft manifest. Review the EULA before running test tasks that accept it.

## Disposable instances

Staging requires Python 3.9+ and defaults to `../cumcraft/mods.json`. `scripts/stage-server` also requires GNU `timeout`. It builds and boots a fresh server twice, keeping the temporary directory and logs. For manual staging, set `$SUITE` to a trusted flat directory of matching standalone Sable, Simulated, Aeronautics and Offroad jars. Simulated includes Energy API 5.0.0 and Sable includes Forge Config API Port 26.3.1. **Do not add separate copies or the combined bundle.** Use the regular jar for clients: the `-server` jar omits client classes despite its `*` metadata.

```sh
stage=$(mktemp -d)
base=build/libs/teto-create-fly-26.3-6.0.9-3
python3 scripts/cumcraft.py --side server --create "$base-server.jar" \
  --suite "$SUITE" --output "$stage/server"
python3 scripts/cumcraft.py --side client --profile low --create "$base.jar" \
  --suite "$SUITE" --output "$stage/client"
```

`scripts/cumcraft.py` replaces manifest Create jars, verifies download sizes and hashes and checks top-level active Fabric IDs, not nested dependencies. Record local hashes. Use a new output per run as the game directory with default `mods/`. Supply the launcher, managed configs, resources and verified shader zip separately. Whitelist testers at `127.0.0.1:25575`; isolate mod ports, credentials, maps and databases too.

## Verified profiles

| Selection | Evidence and limits |
|---|---|
| Server, no profile | 39 active mods, fresh start and restart. Lithium 0.26.6 `chunk_access` and `chunk_ticking` active. Sable disables VMP optimized entity tracking at runtime; leave managed settings unchanged and check the warning on both boots. |
| `low` / `dh-opengl` | Full clients joined moving ships, DH with Complementary. |
| `voxy-opengl --voxy-without-shaders` | Sodium 0.9.4 + Voxy 0.2.21-beta, no Iris/Euphoria. |
| `voxy-opengl --voxy-with-iris` | Sodium 0.9.3-beta.1 + Iris 1.11.7 + Voxy 0.2.20-beta, Complementary Reimagined r5.10.1 + EuphoriaPatcher 1.11.7. No BBE, MoreCulling or Sodium Extra. |

Use one Voxy flag after `--profile voxy-opengl`. Wave 5 loaded all four client selections in fresh directories on the RX 7700 XT. Actual active top-level counts, including the five local jars and excluding the probe: low 68, DH 71, Voxy with Iris 69, Voxy without shaders 70. [Convoy results](parity.md#wave-5--measured-multiplayer) cover the full clients on an isolated test server, not authenticated play on the 39-mod server. Iris is a pack workaround; Voxy falls back in the End (`inIceCaves`). Never bypass Loader checks. Test two authenticated clients per profile, rejoin, moving machinery, trains, chunk unload and restart before migration.

## Offline rehearsal and cutover

### Wave 6B · 2026-12-18 · snapshot `8d8056e2` (03:55:40)

**Old restore and candidate restart passed the offline save checks. Not cutover approval.** No players joined. The snapshot contained no trains or filled Create tanks. Authentication, live clients, external stores and train recovery still need separate tests. See [log audit](fixes.md#wave-6b--offline-restore).

On the test host (Java 25.0.5.1, Loader 0.20.1, MC 26.3, `-Xmx7G`), each run used a loopback-only network namespace, including the exporter. The old restore ran first: 35 manifest jars, Create Fly Cumcraft `3.2`, no suite, snapshot FerriteCore setting. Separate copies ran `ed8be0e8`: 39 staged jars plus Cumcraft’s BlueMap mesh renderer. Point `maps/world.conf` at `cumcraft-staging`, keep the web server off and preseed the 26.3 client resource jar offline. The candidate disabled the DH updater and set `useSmallThreadingDetector = false`.

| Final replay | Spark TPS (5 s) | Mean / p95 / p99 ms (100 ticks) | WARN / ERROR / FATAL |
|---|---:|---|---|
| Old restore | 20.0 | 3.0 / 4.2 / 17.2 | 38 / 280 / 0 |
| Migration | 20.0 | 3.7 / 6.0 / 8.6 | 37 / 0 / 0 |
| Restart | 20.0 | 0.6 / 0.9 / 1.3 | 38 / 0 / 0 |

Old and migration boots reached spawn, force-loaded all 17 Create chunks and read a Create block ID in each before an eight-second tick sample. Removed tickets before flush. Restart used no added tickets. BlueMap reported the Overworld updated and its one render thread idle. All flushed, stopped and exited 0. These short samples are not a performance comparison.

- `scripts/check-world.py` passed on the old restore and final candidate. All **111** player files matched byte for byte (`players/data`: 63 `.dat`, including 47 zero-byte files, plus 16 `.dat_old`; 16 advancements and 16 stats). Both `level.dat` files parsed at DataVersion **5023**. World generation settings matched. Overworld, Nether and End retained **2,955,274** occupied slots across **7,900** region headers, plus **4,575** empty source placeholders.
- Scanned **2,778,223** terrain chunks across **6,936** region files. Rechecked changed payloads after restart. All **520** block entities in the 17 Create chunks retained positions and types, including **270 Create** across **35 types**. Overworld chunk `(x,z)` → Create/total: `(-52,-28)` 1/22, `(-16,-102)` 1/11, `(-12,-77)` 1/1, `(-8,-81)` 1/4, `(-7,-81)` 40/77, `(-6,-81)` 116/121, `(-5,-81)` 21/27, `(-4,-80)` 1/1, `(2,-63)` 10/13, `(4,-60)` 1/7, `(4,-4)` 7/8, `(6,-2)` 2/10, `(7,-7)` 25/26, `(7,-2)` 31/165, `(8,-8)` 1/9, `(8,-7)` 9/10, `(8,-6)` 2/8.
- Unchanged cargo by position: 71 vault blocks (1,121 stacks, 59,746 items), 68 belts (12 stacks, 617 items) and 201 `Items` lists (2,737 stacks, 153,724 items). Nine tank blocks still empty. `data/create/{tracks,logistics}.dat` matched as NBT: one rail graph, three nodes, one signal block, zero trains.

An earlier extended restart force-loaded the factories again and completed the full BlueMap render. The slot check flagged one vacated entity slot. All three salmon UUIDs moved to adjacent chunks. No terrain slots disappeared. The final replay used a fresh snapshot world and the completed map cache, not the extended save. The temporary rehearsal tree was deleted.

### Cutover checklist

1. Record hashes, launcher flags, deployment generation, save path, UUID mapping and machine locations. Park trains and disassemble where practical. Close access, disable restarts, `save-all flush`, `stop` and wait for exit.
2. Snapshot the entire save, dimensions, datapacks, player/mod data, external stores, configs and binaries. Keep it private, immutable and checksummed. Boot a separate restore with the old deployment to prove rollback.
3. Restore another independent writable copy into a never-started `server/cumcraft-staging/` with `level.dat` directly inside. No hard links, shared stores or generated-world merges. Preserve authentication. With servers stopped, run `python3 scripts/check-world.py ORIGINAL COPY` (requires nbtlib); player bytes can change after joins.
4. Repeat profile tests. Compare inventories, dimensions, machines, schedules and rail graphs before and after restart. Stop on discrepancies or missing-data prompts. If production resumed, repeat from a fresh freeze. Promote only a validated independent instance; keep ingress closed through smoke checks.
5. **Rollback:** stop and quarantine the candidate. Restart the untouched original or restore the complete matching snapshot and old deployment into empty paths. Verify hashes, UUIDs, builds and logs before reopening. Never downgrade a modified save or just remove mods. Rollback loses post-cutover progress.
