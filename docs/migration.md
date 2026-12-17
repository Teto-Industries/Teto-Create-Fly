# Cumcraft staging and rollback

**Prefer a new world.** Alpha 7 (`da6c3215`) is not a save converter. Use an isolated Linux host, Java 25, Loader 0.20.1, Minecraft 26.3 and the actual Cumcraft manifest. Review the EULA before running test tasks that accept it.

## Disposable instances

Staging requires Python 3.9+ and defaults to `../cumcraft/mods.json`. `scripts/stage-server` also requires GNU `timeout`. It builds and boots a fresh server twice, keeping the temporary directory and logs. For manual staging, set `$SUITE` to a trusted flat directory of matching standalone Sable, Simulated, Aeronautics and Offroad jars plus unbundled dependencies. **No combined bundle.** Use the regular jar for clients: the `-server` jar omits client classes despite its `*` metadata.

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

**Wave 6 · 2026-12-18 · `49fd8545` — blocked before restore.** On `desktop`, Restic could not list snapshots without a configured password. No usable offline Cumcraft 26.3 copy was found. **0 rollback boots, 0/2 candidate boots.** Player files, regions, factory inventories and rail graphs remain unverified. Do not cut over. Resume with authorized read-only snapshot access or a private, checksummed 26.3 restore.

1. Record hashes, launcher flags, deployment generation, save path, UUID mapping and machine locations. Park trains and disassemble where practical. Close access, disable restarts, `save-all flush`, `stop` and wait for exit.
2. Snapshot the entire save, dimensions, datapacks, player/mod data, external stores, configs and binaries. Keep it private, immutable and checksummed. Boot a separate restore with the old deployment to prove rollback.
3. Restore another independent writable copy into a never-started `server/cumcraft-staging/` with `level.dat` directly inside. No hard links, shared stores or generated-world merges. Preserve authentication. With servers stopped, run `python3 scripts/check-world.py ORIGINAL COPY` (requires nbtlib); player bytes can change after joins.
4. Repeat profile tests. Compare inventories, dimensions, machines, schedules and rail graphs before and after restart. Stop on discrepancies or missing-data prompts. If production resumed, repeat from a fresh freeze. Promote only a validated independent instance; keep ingress closed through smoke checks.
5. **Rollback:** stop and quarantine the candidate. Restart the untouched original or restore the complete matching snapshot and old deployment into empty paths. Verify hashes, UUIDs, builds and logs before reopening. Never downgrade a modified save or just remove mods. Rollback loses post-cutover progress.
