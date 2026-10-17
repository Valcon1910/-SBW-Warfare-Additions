# SETUP — IntelliJ IDEA on macOS (Apple Silicon)

This guide takes a fresh Mac (M1/M2/M3) from nothing to running both loaders of **[SBW] Warfare Additions** in IntelliJ
IDEA with Superb Warfare loaded, and to building the two release jars.

The repository has three Gradle modules:

| Module | What | Minecraft / loader | JDK |
|---|---|---|---|
| `core` | loader-independent logic (definitions, damage math, states, config model) | none | 17 |
| `forge` | Forge mod, built with **ModDevGradle Legacy** | 1.20.1 / Forge 47.4.28 | 17 |
| `neoforge` | NeoForge mod, built with **ModDevGradle** | 1.21.1 / NeoForge 21.1.259 | 21 |

`core` has no jar of its own; its code and resources are compiled into both loader jars.

---

## 1. Prerequisites

You need:

- **IntelliJ IDEA** 2024.1 or newer (Community is enough), the **Apple Silicon** build:
  <https://www.jetbrains.com/idea/download/?section=mac> → *.dmg (Apple Silicon)*.
- **Git**: run `git --version` in Terminal; if it isn't installed, macOS offers to install the Command Line Tools.
- **JDK 17** (Forge 1.20.1) and **JDK 21** (NeoForge 1.21.1), both **ARM64 / aarch64** builds. An x64 JDK runs under
  Rosetta, is much slower and can fail to load the game's native libraries.

Pick one way to install the JDKs:

**a) From IntelliJ (simplest).** Open IntelliJ, *File → Project Structure… → Platform Settings → SDKs → `+` → Download
JDK…*. Choose Version **21**, Vendor **Eclipse Temurin**, and check that the architecture says **aarch64**, then click
*Download*. Repeat for Version **17**.

**b) Homebrew.**

```bash
brew install --cask temurin@17 temurin@21
/usr/libexec/java_home -V        # both should be listed as "arm64" / "aarch64"
```

Then add them in IntelliJ: *File → Project Structure… → SDKs → `+` → Add JDK…*, and pick
`/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home`, then do the same for `temurin-21.jdk`.

**c) Manual download.** Get the *macOS aarch64 .pkg* for 17 and 21 from <https://adoptium.net/temurin/releases/>,
install it, and add it in IntelliJ as in b).

> If a JDK is missing, the build downloads it on its own. The project uses Gradle toolchains with the *foojay resolver*,
> which fetches the right aarch64 JDK into `~/.gradle/jdks`. Installing them yourself is still recommended, so IntelliJ
> and Gradle use the same JDKs.

---

## 2. Cloning the repository

**From IntelliJ:** on the Welcome screen click **Get from VCS** (or *File → New → Project from Version Control…*), set
URL `https://github.com/Valcon1910/-SBW-Warfare-Additions.git`, choose a directory, and click **Clone**. If IntelliJ asks
you to sign in to GitHub for a private repository, use *Log In via GitHub…*.

**From Terminal:**

```bash
cd ~/IdeaProjects
git clone https://github.com/Valcon1910/-SBW-Warfare-Additions.git
cd -- -SBW-Warfare-Additions
```

(The `--` is needed because the folder name starts with a dash.)

Until the work is merged into the default branch, it lives on the branch `claude/sbw-warfare-additions-damage-r1ny4d`.
To switch to it, run `git checkout claude/sbw-warfare-additions-damage-r1ny4d`, or use the branch widget at the bottom
right of IntelliJ → *origin/claude/… → Checkout*.

---

## 3. Opening the Gradle project

1. *File → Open…* and select the cloned folder (the one that contains `settings.gradle`), then click **Trust Project**.
   IntelliJ detects Gradle and starts the import. If you cloned via *Get from VCS*, this happens on its own.
2. Set the **Gradle JVM**: *IntelliJ IDEA → Settings… (⌘,) → Build, Execution, Deployment → Build Tools → Gradle*:
   - **Gradle JVM: 21** (Temurin 21). Gradle needs 17 or newer to run, and 21 works for everything.
   - **Build and run using: Gradle** and **Run tests using: Gradle** (the defaults; keep them).
3. *File → Project Structure… → Project*: **SDK 21**, Language level *SDK default*. The per-module levels come from
   Gradle, so don't change them by hand.
4. Wait for the first sync. It downloads Minecraft, the loaders, Superb Warfare and its dependencies, and decompiles
   and remaps Minecraft for both versions. This takes **5–15 minutes** the first time and is cached afterwards. Watch it
   in the *Build* tool window; it should end with *BUILD SUCCESSFUL*.

Which JDK each module uses is set in its `build.gradle` (`java.toolchain`). Gradle picks it automatically:

| Module | Toolchain |
|---|---|
| `core` | Java 17 |
| `forge` | Java 17 (compiles, runs Minecraft 1.20.1) |
| `neoforge` | Java 21 (compiles, runs Minecraft 1.21.1) |

To re-sync later (after pulling changes or editing `gradle.properties`), click the elephant icon **Sync Gradle
Changes**, or *Gradle tool window → ⟳ Reload All Gradle Projects*.

---

## 4. Run configurations

Both loader modules use ModDevGradle, which **creates the IntelliJ run configurations on every Gradle sync**. There is
no `genIntellijRuns` task to run: that task belongs to ForgeGradle, and the Forge module uses ModDevGradle Legacy
instead, as agreed. After the sync, the run configuration dropdown at the top right contains:

| Run configuration | Use it for | Gradle task equivalent |
|---|---|---|
| **NeoForge Client (1.21.1)** | playing/testing on NeoForge | `./gradlew :neoforge:runClient` |
| **NeoForge Server (1.21.1)** | dedicated-server testing on NeoForge | `./gradlew :neoforge:runServer` |
| **NeoForge GameTests (1.21.1)** | automated in-engine tests | `./gradlew :neoforge:runGameTestServer` |
| **Forge Client (1.20.1)** | playing/testing on Forge | `./gradlew :forge:runClient` |
| **Forge Server (1.20.1)** | dedicated-server testing on Forge | `./gradlew :forge:runServer` |

Each run starts the game with **Superb Warfare 0.8.9-final** and its runtime dependencies (Kotlin for Forge, Curios,
GeckoLib) already loaded; you don't install anything by hand.

Run directories are separate per loader, so the two never overwrite each other's worlds or configs:

- Forge → `forge/run/`
- NeoForge → `neoforge/run/`

(Client and server of one loader share that folder; the client keeps worlds in `saves/`, the server uses `world/`.)

**Optional switches** (in `gradle.properties` or as `-P` on the command line):

- `sbw_runtime=0892` runs with **Superb Warfare 0.8.9.2** instead of 0.8.9-final; the mod supports both. After
  changing it in `gradle.properties`, reload Gradle so the IntelliJ runs pick it up. On the command line:
  `./gradlew :neoforge:runClient -Psbw_runtime=0892`.
- `-PquickPlay=<world name>` starts the client straight into an existing singleplayer world:
  `./gradlew :forge:runClient -PquickPlay="New World"`.

**Dedicated server, first start:** the server stops right away and writes `run/eula.txt`. Read the
[Minecraft EULA](https://aka.ms/MinecraftEULA), set `eula=true`, and start it again. To join it from a dev client (which
plays offline as `Dev`), set `online-mode=false` in `run/server.properties` and connect to `localhost`. Run only one
server at a time, because both use port 25565.

---

## 5. Running the game and a quick test

1. Choose **NeoForge Client (1.21.1)** or **Forge Client (1.20.1)** and click ▶ (Run). In *Mods* you should see
   *Superb Warfare* and *[SBW] Warfare Additions*.
2. Create a **Creative** world with cheats on. A *Superflat* world is easiest, because a tank sitting in water has its
   engine fire put out at once.
3. Bind the debug key: *Options → Controls → Key Binds → [SBW] Warfare Additions → Toggle part hitbox debug view*
   (unbound by default), for example to `F7`.

Checklist:

- [ ] **Spawn a tank:** `/summon superbwarfare:m_1a_2 ~ ~ ~8`, or place it from the Superb Warfare creative tab.
- [ ] **Debug view:** press your key. Coloured boxes appear on the tracks, engine (rear), turret ring and gun; they are
  green while healthy.
- [ ] **Parts list:** look at the tank and run `/warfareadditions parts`. Every part is listed at full health.
- [ ] **Shoot a track:** take the *RPG-7* (and rockets) from the Superb Warfare tab and shoot the tank's track from the
  side. Sparks fly, and `/warfareadditions parts` shows that only that track lost health. The hull also took normal SBW
  damage. A second hit destroys the track: debris appears, the track disappears from the model, and its box turns
  black.
- [ ] **Drive it:** get in (right-click) and drive with **W**. The HUD at the top right lists the parts. With one track
  gone the tank crawls and veers; after `/warfareadditions damage @e[type=superbwarfare:m_1a_2,limit=1,sort=nearest]
  track_right 999` it can't move or pivot at all.
- [ ] **Engine:** `/warfareadditions damage @e[type=superbwarfare:m_1a_2,limit=1,sort=nearest] engine 999`. The engine
  burns (fire, smoke) and the tank coasts to a stop.
- [ ] **Turret and gun:** destroy `turret_ring`; the turret no longer turns. Destroy `main_gun`; the cannon can't fire,
  and the coaxial machine gun (switch weapons) still works.
- [ ] **Helicopter:** `/summon superbwarfare:ah_6 ~ ~ ~8`, fly up, then (from chat, as the pilot)
  `/warfareadditions damage @e[type=superbwarfare:ah_6,limit=1,sort=nearest] tail_rotor 999`. It starts spinning.
  Destroy `main_rotor` and it comes down.
- [ ] **Repair:** `/give @s sbw_warfare_additions:field_repair_kit`, then hold right-click on the tank for 3 s; or use
  SBW's Repair Tool; or run `/warfareadditions repair`. Fire and effects stop and the track comes back.
- [ ] **Persistence:** damage a part, save and quit, and reload the world. The damage is still there.
- [ ] **Dump:** `/warfareadditions dump` while looking at any vehicle writes a starter definition to
  `run/sbw_warfare_additions/dumps/`.

---

## 6. Building the release jars

From Terminal in the project folder:

```bash
./gradlew build
```

or in IntelliJ: *Gradle tool window → sbw-warfare-additions → Tasks → build → build*. To build only one loader, run
`./gradlew :forge:build` or `./gradlew :neoforge:build` (*forge / neoforge → Tasks → build → build*).

The jars end up at:

| Loader | Jar |
|---|---|
| Forge 1.20.1 | `forge/build/libs/sbw_warfare_additions-forge-1.20.1-1.0.0.jar` |
| NeoForge 1.21.1 | `neoforge/build/libs/sbw_warfare_additions-neoforge-1.21.1-1.0.0.jar` |

The version comes from `mod_version` in `gradle.properties`. The Forge jar is already reobfuscated to SRG names by
the build (`reobfJar`), so it is the one to ship. To install, put the jar into the `mods` folder next to Superb
Warfare and Kotlin for Forge, on the server and on every client.

`./gradlew :core:test` runs the unit tests and `./gradlew :neoforge:runGameTestServer` runs the 9 in-engine GameTests
(tanks driving with destroyed tracks/engine, turret jam, gun disable, helicopter rotors). The GameTests are dev-only
and not part of the jar.

---

## 7. Debugging and hot-swapping

- **Debug run:** pick any run configuration and click the 🐞 (Debug) button instead of ▶.
- **Breakpoints in mixins:** a mixin class's code is copied into the SBW class at load time, so a breakpoint *inside
  the mixin file* usually doesn't hit. The mixins are thin and only call handler classes, so put breakpoints there:
  - `part/PartDamageHandler` (hits)
  - `part/MovementHandler` (driving, rotors)
  - `part/WeaponHandler` (guns, turret)
  - `part/RepairHandler`
  - `client/ClientEffects` (particles)

  You can also open the SBW class (⌘O, e.g. `VehicleEntity`; IntelliJ decompiles it) and set breakpoints there. To
  see the transformed classes, add the VM option `-Dmixin.debug.export=true` to the run configuration
  (*Edit Configurations… → Modify options → Add VM options*); they are written to `run/.mixin.out/`.
- **Hot-swap:** while debugging, change a method body and use *Run → Debugging Actions → Reload Changed Classes* (or
  *Build → Recompile* ⇧⌘F9). Plain method-body changes hot-swap. New methods or fields, and anything in a mixin or a
  config spec, need a restart.
- **Part JSON without restarting:** the fastest loop is a world datapack. Copy a file from
  `core/src/main/resources/data/sbw_warfare_additions/vehicle_parts/superbwarfare/` (or a `/warfareadditions dump`)
  into `run/saves/<world>/datapacks/wa_dev/data/sbw_warfare_additions/vehicle_parts/superbwarfare/` and add a
  `run/saves/<world>/datapacks/wa_dev/pack.mcmeta`:

  ```json
  { "pack": { "pack_format": 48, "description": "wa dev" } }
  ```

  (`pack_format` 48 for 1.21.1, 15 for 1.20.1.) Edit the JSON, run **`/reload`** in-game, and with the debug view on the
  boxes move at once. Live vehicles are rebound, and existing damage is kept per part id. Problems with a file are
  logged as `[[SBW] Warfare Additions] ...` warnings in `run/logs/latest.log`. To change the shipped defaults, edit the
  file under `core/src/main/resources/...` and restart the run.
- **Logs:** `run/logs/latest.log` and `run/logs/debug.log` in the loader's run folder; crash reports go to
  `run/crash-reports/`.

---

## 8. Common problems and fixes

| Problem | Fix |
|---|---|
| `Unsupported class file major version 65`, `invalid source release: 21`, or `Gradle requires JVM 17 or later` | Wrong JDK. Set *Settings → Build Tools → Gradle → Gradle JVM* to **21**, then reload Gradle. Don't override the module toolchains |
| `No matching toolchains found for requested specification` | Install JDK 17 and 21 (section 1), or let foojay download them (needs internet), then reload Gradle |
| Gradle sync fails resolving `maven.modrinth:superb-warfare:…` | SBW, Kotlin for Forge, Curios and GeckoLib come from **Modrinth Maven** (`https://api.modrinth.com/maven`). Check your internet, VPN or proxy, then run `./gradlew --refresh-dependencies` once. Nothing has to be copied into a `libs/` folder |
| `Could not GET … 429 Too Many Requests` from Maven Central | Temporary rate limit. The build already tries a Maven Central mirror first; wait a minute and sync again |
| Game says `Mod superbwarfare requires kotlinforforge` or another missing SBW dependency | Reload Gradle so the run configurations get the current runtime classpath. If you edited `gradle.properties`, check that the Modrinth version ids are unchanged |
| Run configurations missing from the dropdown | Reload Gradle; they are written during sync. Check that the sync finished without errors and that *Build and run using* is set to **Gradle** |
| `Mixin apply failed` / `InvalidInjectionException` naming `sbw_warfare_additions.mixins.json` | The SBW version doesn't match what the mixins expect. Use SBW 0.8.9-final or 0.8.9.2. Methods that exist in only one SBW version are filtered out automatically, so this only happens on an unsupported SBW version |
| `refmap` warnings | This mod has no refmap and doesn't need one: every mixin uses `remap = false` and only targets SBW methods. `Remapping refMap …` lines for other mods are normal |
| Dedicated server log: `Attempted to load class net/minecraft/client/multiplayer/ClientLevel for invalid dist DEDICATED_SERVER` / `mixins.superbwarfare.json:ClientLevelMixin` | Comes from Superb Warfare's own mixin config, not this mod. Harmless |
| Many `WARNING:` lines at launch: `sun.misc.Unsafe`, `A restricted method in java.lang.System has been called`, `--enable-native-access`, `Final field … mutated reflectively`, `[LWJGL] Unsupported JNI version detected` | The game is running on a JDK newer than 21 (the log line `JVM identified as …` shows which). Minecraft 1.21.1 and its libraries are built for Java 21; newer JDKs warn about them and may break them in future releases. Set *File → Project Structure… → Project → SDK* to **21** and check *Edit Configurations… → (run) → JRE* is 21, then reload Gradle. The Gradle tasks (`./gradlew :neoforge:runClient`) already use Java 21 through the toolchain. Don't add `--enable-final-field-mutation` or similar flags to the VM options: Java 21 doesn't know them and won't start |
| `Configuration file … sbw_warfare_additions-client.toml is not correct. Correcting` (or `-server.toml`) | NeoForge adds new options to a config file written by an older version of the mod, and fills in values that are missing or out of range. It keeps your other values and only appears on the first launch after an update |
| Server exits right away | Accept the EULA in `run/eula.txt` (section 4) |
| Client crashes or black window right after start on M1 | You are running an **x64 JDK**. Check *Edit Configurations… → (run) → JRE*, the Gradle JVM and `/usr/libexec/java_home -V`; all must be **aarch64**. Remove x64 JDKs from Project Structure if in doubt |
| `GLFW error 65543` / `Failed to locate library: liblwjgl.dylib` | Same cause (x64 JDK) or a corrupted download: switch to an aarch64 JDK and delete `~/.gradle/caches/` entries for `lwjgl` (or run `./gradlew --refresh-dependencies`) |
| Gradle daemon out of memory during the first decompile | `org.gradle.jvmargs=-Xmx3G` is set in `gradle.properties`. On an 8 GB Mac close other apps, or raise it to `-Xmx4G` |
| Game is slow or stutters in dev | Add `-Xmx4G` in the run configuration's VM options, and close the Gradle daemon of the other loader (`./gradlew --stop`) |
| Tank fire goes out immediately | The vehicle is in water. Water always extinguishes fires (see `fire.rain_extinguishes` for rain) |

---

## 9. Getting updates and rebuilding

1. Pull the latest changes:
   - In IntelliJ: *Git → Update Project…* (⌘T), choose *Merge*, OK.
   - In Terminal: `git pull`.
2. If `build.gradle`, `settings.gradle` or `gradle.properties` changed, IntelliJ shows the elephant **Sync Gradle
   Changes** icon; click it, or use *Gradle → Reload All Gradle Projects*. The run configurations are regenerated.
3. Rebuild with `./gradlew clean build`. The new jars are in the same `build/libs` folders as in section 6.
4. If a release changed config defaults, delete `run/config/sbw_warfare_additions-client.toml` and
   `run/saves/<world>/serverconfig/sbw_warfare_additions-server.toml` (or `run/world/serverconfig/…` for the dedicated
   server) to get the new defaults. Otherwise your existing values are kept.
5. If anything acts strangely after an update: `./gradlew --stop`, then *File → Invalidate Caches… → Invalidate and
   Restart*, then reload Gradle.
