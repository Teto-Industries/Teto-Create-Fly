# Teto Create Fly

Teto Create Fly brings [Create](https://github.com/Creators-of-Create/Create) to Fabric 26.3, with optional support for moving worlds, aircraft and vehicles. We started from [ZurrTum’s Create Fly](https://github.com/ZurrTum/Create-Fly) and now maintain our own builds and fixes.

**Please use the official mods whenever possible.** Teto Create Fly is a non-commercial community side project. We’re here to port mods and fix bugs, not to compete with the original teams. The [root license](LICENSE) does not override [third-party terms](licenses). The Create Team and the Simulated Team reserve all rights to their respective assets. Sable uses [PolyForm Shield 1.0.0](licenses/Sable-LICENSE).

## Build and install

Use Java 25, Fabric Loader 0.20.1 and Fabric API 0.168.0+26.3. **Test alpha builds on a disposable save.**

- **Teto Create Fly alone:** Run `bash gradlew build`. From `build/libs/`, install `teto-create-fly-26.3-6.0.9-3.jar` on clients or `teto-create-fly-26.3-6.0.9-3-server.jar` on dedicated servers.
- **With Aeronautics:** Run `scripts/dev build`. Install Teto Create Fly and Sable on both sides. Choose either the `4in1` bundle or the three standalone jars (Simulated, Aeronautics and Offroad), never both. Neither option includes Sable.

Teto Create Fly keeps the `create` mod ID. Replace your existing Create jar rather than installing both.

[Report bugs here](https://github.com/Teto-Industries/Teto-Create-Fly/issues), not upstream. See [sources and credits](GOAL.md#sources-and-credits).

[Setup & release gates](GOAL.md) · [Parity](docs/parity.md) · [Fixes & verification](docs/fixes.md) · [Staging & rollback](docs/migration.md)
