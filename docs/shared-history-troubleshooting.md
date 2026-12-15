# Troubleshooting history timeouts across servers

`Failed to load history: TimeoutException` means that the command stopped
waiting for a result. It does not identify a JDBC connection failure, a database
lock, a slow query, or a duplicate server identity. The `session latest` lookup
does less work now, but that cannot make an unavailable or busy backend respond.

## Check the setup and the symptom

1. Record the exact Grim commit (from `/grim version`) and server build on both
   nodes, whether this is an upstream build or a fork, and the database engine
   and JDBC driver versions. Note which node issued the command and when.
2. Confirm `database.enabled` is on and that the `session` and `violation`
   routes point to the intended shared backend and schema on both nodes. The
   `player-identity` route also matters when looking up an offline player by
   name. SQLite is local storage, not a way to share history across servers.
3. Check startup logs on each node for `storage startup claimed` or for a
   backend initialization or duplicate-owner warning. If the servers were
   cloned, verify locally that their `storage-instance.uuid` values differ.
   `server-name` is only a display label. Do not disable ownership enforcement
   to work around a duplicate; see the [Grim ownership guide][ownership].
4. In a test setup, run the list and latest-detail commands one at a time for
   the same known test account, from each node. Repeat once using the test
   account UUID instead of its name if name lookup is in doubt. Make sure both
   nodes represent that account with the same UUID. Record which command
   succeeds, fails, or is slow, including whether the target is online.

## Separate connection problems from slow reads

- **History is disabled or failed to load:** Start with the datastore startup
  log. A disabled or missing route, unavailable driver/backend, or confirmed
  ownership conflict is different from a command that worked after startup but
  later timed out.
- **The log mentions a JDBC pool or connection acquisition timeout:** Record
  the error class and any reported pool counts, such as busy, idle, or waiting
  connections. Pool limits apply per server and configured backend, not once
  for the whole network.
- **Only the command reports a timeout:** Ask the database operator whether
  their existing monitoring recorded connection waits, a blocked read, or a
  long-running query at that time. Identify whether the list or the latest
  detail was affected, and whether it happens for other test accounts too.

Keep the command timeout, JDBC timeouts, connection-pool sizes, and ownership
leases unchanged while identifying the bottleneck. A larger pool can add more
load to the same database, and a longer wait can hide the symptom without solving
it. Repeated reloads are not a diagnostic: they rebuild datastore services and
can drop writes during the transition.

Share short, redacted log excerpts, error classes and timings. Leave out
passwords, tokens, JDBC connection strings, public player information and
addresses, and raw storage UUIDs. Do not share a full plugin dump or database
export just to report a timeout.

## What has been verified

Two local Paper 1.21.11 servers with distinct storage identities and a shared
MariaDB 11.8.9 database successfully read each other's synthetic sessions with
`/grim history <test-player> session latest`. That verifies a small working
configuration, not server capacity or the cause of the general timeout reports
[#2766][2766] and [#2808][2808].

See the [Grim database overview][database] for supported backend modes, drivers
and failure handling, and [history performance notes][performance] for backend
tradeoffs.

## Missing violation indexes on MySQL 8

Fork builds that bundle `grim-internal` 1.6.0.12 can store violations in
`grim_violations` even when the adapter fails to create its secondary
indexes. [MySQL 8 rejects the index syntax][mysql-index] used by that
adapter. A healthy startup does not confirm the indexes exist. Missing
indexes can slow violation history reads; they do not mean history rows
were deleted.

Use existing index metadata or an isolated staging copy to check whether
`session_id`, `player_uuid`, `check_id`, and `occurred_at` appear as
leading index columns. An equivalent index can have a different name.
See [fork issue #2947][mysql-fork-issue] for status. This check does not
require changing schema or permissions.

## History retention

The `database.retention` entries in `database.yml` describe per-category
rules. An `enabled: true` category does not mean a cleanup job is running.
The [fork build `2.3.74-bf71ba0`][retention-build] bundles `grim-internal`
1.6.0.12 and creates a retention sweeper, but does not schedule or call it.
This was verified in the Bukkit JAR and both nested Fabric variants
(intermediary and official) by inspecting packaged classes, not by running
cleanup against a database.

Do not assume these settings will expire old history or explain missing
rows. A database server, managed provider, another plugin, or a separate
maintenance job can still clean up records independently of Grim.

[database]: https://github.com/GrimAnticheat/Grim/wiki/Database
[retention-build]: https://github.com/SaltyAlpha/Grim/actions/runs/49593079673
[ownership]: https://github.com/GrimAnticheat/Grim/wiki/Database#persistent-storage-ownership
[performance]: https://github.com/GrimAnticheat/Grim/wiki/Database-History#performance-notes
[2766]: https://github.com/SaltyAlpha/Grim/issues/2766
[2808]: https://github.com/SaltyAlpha/Grim/issues/2808
[mysql-index]: https://dev.mysql.com/doc/refman/8.0/en/create-index.html
[mysql-fork-issue]: https://github.com/SaltyAlpha/Grim/issues/2947
