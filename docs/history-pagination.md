# History list pagination

The history command uses `HistoryServiceImpl.listSessionsPaged` for the bundled
storage implementation. The cursor-only `listSessions` implementation numbers
every page as if it were the newest page. On later pages this also made the
clickable session row open a different session, because the detail command uses
the global chronological session ordinal.

The indexed API already exists in the bundled GrimAPI dependency; this change
does not require a new API release. It walks session records for skipped pages
without loading their violation counts or startup metadata. Only the displayed
page is converted into summaries. Alternate HistoryService implementations
retain cursor-based paging according to the public interface contract; an
exhausted cursor returns an empty page instead of restarting from page one.

Regression tests exercise the actual bundled HistoryServiceImpl with an
in-memory query stub: first, middle, partial last and empty/out-of-range pages,
global ordinals matching session IDs, and violation-count query volume.

The `session latest` alias (also `last` and `l`) requests one row from the
player/start-time index and pins the session ID before loading details. It counts
sessions only once for the displayed number, rather than counting twice and using
the difference to decide which record to show. The command and its detail-page
suggestion each wait within one bounded time budget. Numbered sessions retain the
existing ordinal lookup. Empty history returns without a count or detail query.

These changes reduce datastore work implicated in reports #2766 and #2808; they
do not change database connection pools or resolve arbitrary backend timeouts.
Concurrent history changes are not read under a transactional snapshot: selecting
the newest record uses its stable ID, but the display number can reflect changes
made after that selection. See [shared-history troubleshooting](shared-history-troubleshooting.md)
for the tested two-server configuration and what to collect when a timeout persists.

## Legacy maintenance commands

The current V2 datastore supports browsing history, but does not expose the
legacy adapters needed by the manual `/grim history copy` and
`/grim history migrate` commands. They report unavailability rather than
suggesting you change the SQLite route. This does not change automatic startup
migration or any existing history data.
