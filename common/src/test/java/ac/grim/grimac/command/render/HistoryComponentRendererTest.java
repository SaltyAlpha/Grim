package ac.grim.grimac.command.render;

import ac.grim.grimac.api.storage.history.CheckBucket;
import ac.grim.grimac.api.storage.history.CheckCount;
import ac.grim.grimac.api.storage.history.SessionDetail;
import ac.grim.grimac.api.storage.history.ViolationEntry;
import ac.grim.grimac.api.storage.model.VerboseFormat;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HistoryComponentRendererTest {
    private static SessionDetail session() {
        List<ViolationEntry> entries = List.of(
                entry(7, 100), entry(3, 250), entry(7, 499), entry(3, 1_000));
        List<CheckBucket> buckets = List.of(
                new CheckBucket(0, List.of(count(7, 2), count(3, 1))),
                new CheckBucket(1_000, List.of(count(3, 1))));
        return new SessionDetail(UUID.randomUUID(), UUID.randomUUID(), 1, 0, 1_500,
                "2.3.74", "test", 47, "vanilla", 1_000, 2, buckets, entries);
    }

    private static ViolationEntry entry(int id, long offset) {
        return new ViolationEntry(id, "key-" + id, "Shared label", "Description " + id,
                offset, 1.0, "", VerboseFormat.TEXT);
    }

    private static CheckCount count(int id, int n) {
        return new CheckCount(id, "key-" + id, "Shared label", "Description " + id, n);
    }

    @Test
    void allMatchingFilterPreservesDistinctChecksWithTheSameLabel() {
        SessionDetail original = session();
        assertEquals(original, HistoryComponentRenderer.applyFilter(original, entry -> true));
    }

    @Test
    void filteringKeepsTheRightIdentityAndCountsAtTheBucketBoundary() {
        SessionDetail filtered = HistoryComponentRenderer.applyFilter(session(), entry -> entry.offsetFromSessionStartMs() >= 499);
        assertEquals(2, filtered.uniqueCheckCount());
        assertEquals(List.of(new CheckBucket(0, List.of(count(7, 1))),
                new CheckBucket(1_000, List.of(count(3, 1)))), filtered.buckets());
        assertEquals(List.of(entry(7, 499), entry(3, 1_000)), filtered.violations());
    }

    @Test
    void filtersCanRemoveAllOrOnlyOneCheck() {
        SessionDetail one = HistoryComponentRenderer.applyFilter(session(), entry -> entry.checkId() == 7);
        assertEquals(1, one.uniqueCheckCount());
        assertEquals(List.of(new CheckBucket(0, List.of(count(7, 2)))), one.buckets());

        SessionDetail empty = HistoryComponentRenderer.applyFilter(session(), entry -> false);
        assertTrue(empty.buckets().isEmpty());
        assertTrue(empty.violations().isEmpty());
        assertEquals(0, empty.uniqueCheckCount());
    }
}
