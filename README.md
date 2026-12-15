<div align="center">
 <h1>GrimAC</h1>

 <div>
  <a href="https://github.com/SaltyAlpha/Grim/actions/workflows/gradle-publish.yml?query=branch%3A2.0">
   <img alt="SaltyAlpha build status" src="https://img.shields.io/github/actions/workflow/status/SaltyAlpha/Grim/gradle-publish.yml?branch=2.0&amp;style=flat&amp;logo=github"/>
  </a>&nbsp;&nbsp;
  <a href="https://modrinth.com/plugin/grimac">
   <img alt="Modrinth" src="https://img.shields.io/modrinth/v/LJNGWSvH?style=flat&label=version&logo=modrinth">
  </a>&nbsp;&nbsp;
  <a href="https://modrinth.com/plugin/grimac#download">
   <img alt="Downloads" src="https://img.shields.io/modrinth/dt/LJNGWSvH?style=flat&logo=modrinth&label=downloads&link=https%3A%2F%2Fmodrinth.com%2Fplugin%2Fgrimac%23download">
  </a>&nbsp;&nbsp;
  <a href="https://discord.grim.ac">
   <img alt="Discord" src="https://img.shields.io/discord/811396969670901800?style=flat&label=discord&logo=discord">
  </a>
 </div>
 <br>
</div>

GrimAC is an open source Minecraft anticheat designed to support the latest versions of Minecraft.
It currently supports Minecraft versions 1.8–26.2. Geyser players are fully exempt from the anticheat to prevent false positives.
This project is considered feature-complete for the 2.0 (open-source) branch. If you would like a bug fix or enhancement and cannot sponsor the work, pull requests are welcome.
A premium version is planned, which will offer additional subscription-based paid checks, such as heuristics.

## Downloads

### SaltyAlpha builds

Open [GitHub Actions for branch 2.0](https://github.com/SaltyAlpha/Grim/actions/workflows/gradle-publish.yml?query=branch%3A2.0)
and choose a successful run. Sign in to GitHub to download the ZIP under **Artifacts**, then extract the JAR for your server:

- **Spigot, Paper or Folia:** Download `grimac-bukkit` and install the extracted `grimac-bukkit-*.jar` in `plugins/`.
- **Fabric:** Download `grimac-fabric` and install the extracted `grimac-fabric-*.jar` in `mods/` with a compatible
  [Fabric API](https://modrinth.com/mod/fabric-api).

Keep only one GrimAC JAR installed. Leave the ZIP and any nested JARs out of the server folders.

### Upstream builds

[Modrinth](https://modrinth.com/plugin/grimac) and the upstream development artifacts
([Bukkit](https://nightly.link/GrimAnticheat/Grim/workflows/gradle-publish/2.0/grimac-bukkit.zip),
[Fabric](https://nightly.link/GrimAnticheat/Grim/workflows/gradle-publish/2.0/grimac-fabric.zip))
are from GrimAnticheat, not this repository.

## Requirements & Installation

- Use the Java version required by your Minecraft server. **Java 17** is Grim's lowest supported version, but newer servers may require a newer JVM.
  For example, Minecraft 1.21.11 requires **Java 21**, and Fabric for Minecraft 26.1.2–26.2 requires **Java 25**.
- For help updating Java on older servers, see [Updating to Java 17](https://github.com/GrimAnticheat/Grim/wiki/Updating-to-Java-17).
- A Spigot, Paper, Folia, or Fabric server environment. *For more details, see [Supported-environments](https://github.com/GrimAnticheat/Grim/wiki/Supported-environments).*

If Fabric Loader reports that Emotecraft is incompatible with `grimac`, that Emotecraft build declares a hard conflict
([#2633](https://github.com/SaltyAlpha/Grim/issues/2633)). The loader stops before either mod starts. Keep only one of the two mods
in that setup; changing load order will not resolve the conflict.

If you use a proxy such as Velocity or BungeeCord:
- If you use Geyser, Floodgate must be installed on the backend server (where Grim is) so Grim can access the Floodgate API.
- If you use ViaVersion, it must be installed on the backend server (where Grim is) ONLY.
  Grim does not support having ViaVersion installed on the proxy, even if it is also installed on the backend.

## Resources

- For documentation and examples visit the [Wiki](https://github.com/GrimAnticheat/Grim/wiki).
- For answers to commonly asked questions visit the [FAQ](https://github.com/GrimAnticheat/Grim/wiki/FAQ).
- For community support and project discussion join our [Discord](https://discord.grim.ac).

## Pull Requests

See [Contributing](CONTRIBUTING.md) for more information about contributing and what our guidelines
are.

## Developer Plugin API

Grim's plugin API allows you to integrate Grim into your own plugins. Visit
the [plugin API repository](https://github.com/GrimAnticheat/GrimAPI) for the source code and more
information.

## Compiling From Source

Run the Gradle wrapper with JDK 25 to match CI. A full build uses JDK 21 for Bukkit and older Fabric modules and
JDK 25 for Fabric on Minecraft 26.1.2–26.2. Gradle can download missing toolchains when the configured resolver is
available. Otherwise, install both JDKs locally and make them
[discoverable to Gradle](https://docs.gradle.org/current/userguide/toolchains.html).

1. `git clone https://github.com/SaltyAlpha/Grim.git`
2. `cd Grim`
3. `./gradlew build`
4. Use `grimac-bukkit-*.jar` from `bukkit/build/libs/`, or `grimac-fabric-*.jar` from `fabric/build/libs/`.

Set [`SOURCE_DATE_EPOCH`](https://reproducible-builds.org/specs/source-date-epoch/) to a fixed Unix timestamp in
seconds to keep the embedded build timestamp reproducible. When unset, builds record their current time.

## Grim Supremacy

What makes Grim stand out against other anticheats?

### Movement Simulation Engine

* We have a 1:1 replication of the player's possible movements
    * This covers everything from basic walking, swimming, knockback, cobwebs, to bubble columns
    * It even covers riding entities from boats to pigs to striders
* Built upon covering edge cases to confirm accuracy
* 1.13+ clients on 1.13+ servers, 1.12- clients on 1.13+ servers, 1.13+ clients on 1.12- servers,
  and 1.12- clients on 1.12- servers are all supported regardless of the large technical changes
  between these versions.
* The order of collisions depends on the client version and is correct
* Accounts for minor bounding box differences between versions, for example:
    * Single glass panes will be a + shape for 1.7-1.8 players and * for 1.9+ players
    * 1.13+ clients on 1.8 servers see the + glass pane hitbox due to ViaVersion
    * Many other blocks have this extreme attention to detail.
    * Waterlogged blocks do not exist for 1.12 or below players
    * Blocks that do not exist in the client's version use ViaVersion's replacement block
    * Block data that cannot be translated to previous versions is replaced correctly
    * All vanilla collision boxes have been implemented

### Fully asynchronous and multithreaded design

* All movement checks and the overwhelming majority of listeners run on the Netty thread
* The anticheat can scale to many hundreds of players, if not more
* Thread safety is carefully thought out
* The next core allows for this design

### Full world replication

* The anticheat keeps a replica of the world for each player
* The replica is created by listening to chunk data packets, block places, and block changes
* On all versions, chunks are compressed to 16-64 kb per chunk using palettes
* Using this cache, the anticheat can safely access the world state
* Per player, the cache allows for multithreaded design
* Sending players fake blocks with packets is safe and does not lead to falses
* The world is recreated for each player to allow lag compensation
* Client sided blocks cause no issues with packet based blocks. Block glitching does not false the
  anticheat.

### Latency compensation

* World changes are queued until they reach the player
* This means breaking blocks under a player does not false the anticheat
* Everything from flying status to movement speed will be latency compensated

### Inventory compensation

* The player's inventory is tracked to prevent ghost blocks at high latency, and other errors

### Secure by design, not obscurity

* All systems are designed to be highly secure and mathematically impossible to bypass
* For example, the prediction engine knows all possible movements and cannot be bypassed
