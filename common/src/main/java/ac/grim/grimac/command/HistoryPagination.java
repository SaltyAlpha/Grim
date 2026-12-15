package ac.grim.grimac.command;

import ac.grim.grimac.api.storage.DataStore;
import ac.grim.grimac.api.storage.category.Categories;
import ac.grim.grimac.api.storage.history.HistoryService;
import ac.grim.grimac.api.storage.history.SessionDetail;
import ac.grim.grimac.api.storage.history.SessionSummary;
import ac.grim.grimac.api.storage.query.Cursor;
import ac.grim.grimac.api.storage.query.Page;
import ac.grim.grimac.api.storage.query.Queries;
import ac.grim.grimac.internal.storage.history.HistoryServiceImpl;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;

/** Blocking history paging for the command's asynchronous worker. */
public final class HistoryPagination {
    private HistoryPagination() {
    }

    /** Resolve a numbered session or the newest indexed row, under the caller's single time budget. */
    @SuppressWarnings("removal") // Matches the query route used by the bundled HistoryServiceImpl.
    public static CompletionStage<@Nullable SessionDetail> sessionDetail(
            HistoryService history, @Nullable DataStore store, UUID player, String selector) {
        String normalized = selector.trim().toLowerCase(Locale.ROOT);
        if (normalized.equals("latest") || normalized.equals("last") || normalized.equals("l")) {
            if (store == null) return CompletableFuture.completedStage(null);
            return store.query(Categories.SESSION, Queries.listSessionsByPlayer(player, 1, null))
                    .thenCompose(page -> {
                        if (page.items().isEmpty()) return CompletableFuture.completedStage(null);
                        // Fix the identity before any other read. A new login may change
                        // the count, but cannot switch this command to a different row.
                        UUID latest = page.items().get(0).sessionId();
                        return history.getSessionDetail(player, latest)
                                .thenCompose(detail -> detail == null ? CompletableFuture.completedStage(null)
                                        : history.countSessions(player).thenApply(count -> withOrdinal(detail, count)));
                    });
        }
        try {
            int ordinal = Integer.parseInt(normalized);
            if (ordinal > 0 && history instanceof HistoryServiceImpl impl) {
                return impl.getSessionDetailByOrdinal(player, ordinal);
            }
        } catch (NumberFormatException ignored) {
            // Not a positive integer or a supported alias.
        }
        return CompletableFuture.completedStage(null);
    }

    private static SessionDetail withOrdinal(SessionDetail detail, long count) {
        int ordinal = (int) Math.max(1L, Math.min(Integer.MAX_VALUE, count));
        return new SessionDetail(detail.sessionId(), detail.playerUuid(), ordinal,
                detail.startedEpochMs(), detail.lastActivityEpochMs(), detail.grimVersion(),
                detail.serverName(), detail.clientVersion(), detail.clientBrand(), detail.bucketSizeMs(),
                detail.uniqueCheckCount(), detail.buckets(), detail.violations());
    }

    public static Page<SessionSummary> listPage(HistoryService history, UUID player, int pageSize, int page) throws Exception {
        // The bundled cursor-only implementation does not account for skipped
        // sessions when assigning global ordinals. Its indexed path does, and
        // avoids building summaries (including violation counts) for skipped pages.
        if (history instanceof HistoryServiceImpl impl) {
            return impl.listSessionsPaged(player, page, pageSize).toCompletableFuture().get(10, TimeUnit.SECONDS);
        }

        Cursor cursor = null;
        for (int i = 1; i < page; i++) {
            Page<SessionSummary> previous = history.listSessions(player, cursor, pageSize)
                    .toCompletableFuture().get(5, TimeUnit.SECONDS);
            cursor = previous.nextCursor();
            if (cursor == null) return new Page<>(List.of(), null);
        }
        return history.listSessions(player, cursor, pageSize).toCompletableFuture().get(10, TimeUnit.SECONDS);
    }
}
