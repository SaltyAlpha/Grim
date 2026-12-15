package ac.grim.grimac.manager;

import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLSession;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordWebhookQueueTest {
    private static final HttpRequest FIRST = request("first");
    private static final HttpRequest SECOND = request("second");

    private final AtomicLong now = new AtomicLong(100_000);
    private final List<HttpRequest> dispatched = new ArrayList<>();
    private final List<CompletableFuture<HttpResponse<String>>> pending = new ArrayList<>();
    private final List<Throwable> errors = new ArrayList<>();
    private final DiscordWebhookQueue queue = new DiscordWebhookQueue(this::dispatch, now::get,
            (response, failure) -> errors.add(failure));

    @Test
    void asynchronousFailureSettlesAndRemovesHeadSoTheNextItemCanSend() {
        var first = queue.enqueue(FIRST);
        var second = queue.enqueue(SECOND);

        queue.tick();
        queue.tick();  // A second scheduler wake cannot dispatch the same in-flight head.
        assertEquals(List.of(FIRST), dispatched);

        IOException failure = new IOException("synthetic transport failure");
        pending.get(0).completeExceptionally(failure);
        assertEquals(Boolean.FALSE, first.getNow(null));
        assertEquals(List.of(failure), errors);
        assertFalse(second.isDone());

        queue.tick();
        assertEquals(List.of(FIRST, SECOND), dispatched);
        pending.get(1).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, second.getNow(null));
        queue.tick();
        assertEquals(List.of(FIRST, SECOND), dispatched);
    }

    @Test
    void aTickCannotDispatchAHeadThatCompletedDuringItsPreflight() {
        AtomicReference<Runnable> duringClockRead = new AtomicReference<>();
        DiscordWebhookQueue racedQueue = new DiscordWebhookQueue(this::dispatch, () -> {
            Runnable completion = duringClockRead.getAndSet(null);
            if (completion != null) completion.run();
            return now.get();
        }, (response, failure) -> errors.add(failure));

        var first = racedQueue.enqueue(FIRST);
        var second = racedQueue.enqueue(SECOND);
        racedQueue.tick();
        duringClockRead.set(() -> pending.get(0).complete(response(204, Map.of())));
        racedQueue.tick();
        assertEquals(List.of(FIRST), dispatched);

        pending.get(0).complete(response(204, Map.of()));
        racedQueue.tick();
        assertEquals(List.of(FIRST, SECOND), dispatched);
        pending.get(1).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, first.getNow(null));
        assertEquals(Boolean.TRUE, second.getNow(null));
    }

    @Test
    void synchronousTransportFailureAlsoReleasesTheDispatcher() {
        IllegalStateException failure = new IllegalStateException("synthetic start failure");
        DiscordWebhookQueue failingQueue = new DiscordWebhookQueue(request -> {
            if (request == FIRST) throw failure;
            return dispatch(request);
        }, now::get, (response, error) -> errors.add(error));

        var first = failingQueue.enqueue(FIRST);
        var second = failingQueue.enqueue(SECOND);
        failingQueue.tick();
        assertEquals(Boolean.FALSE, first.getNow(null));
        assertSame(failure, errors.get(0));

        failingQueue.tick();
        assertEquals(List.of(SECOND), dispatched);
        pending.get(0).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, second.getNow(null));
    }

    @Test
    void rateLimitRetainsTheHeadAndHonorsAFractionalResetBeforeProgressing() {
        var first = queue.enqueue(FIRST);
        var second = queue.enqueue(SECOND);
        queue.tick();
        pending.get(0).complete(response(429, Map.of("X-RateLimit-Reset", List.of("102.250"))));

        queue.tick();
        now.set(102_249);
        queue.tick();
        assertEquals(List.of(FIRST), dispatched);
        assertFalse(first.isDone());
        assertFalse(second.isDone());

        now.set(102_250);
        queue.tick();
        assertEquals(List.of(FIRST, FIRST), dispatched);
        pending.get(1).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, first.getNow(null));
        queue.tick();
        assertEquals(List.of(FIRST, FIRST, SECOND), dispatched);
        pending.get(2).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, second.getNow(null));
        assertTrue(errors.isEmpty());
    }

    @Test
    void rateLimitWithoutAUsableResetWaitsAtLeastOneSecondBeforeRetrying() {
        var first = queue.enqueue(FIRST);
        queue.tick();
        pending.get(0).complete(response(429, Map.of()));
        now.addAndGet(999);
        queue.tick();
        assertEquals(List.of(FIRST), dispatched);

        now.incrementAndGet();
        queue.tick();
        pending.get(1).complete(response(429, Map.of("X-RateLimit-Reset", List.of("invalid"))));
        queue.tick();
        assertEquals(List.of(FIRST, FIRST), dispatched);
        assertFalse(first.isDone());

        now.addAndGet(1000);
        queue.tick();
        assertEquals(List.of(FIRST, FIRST, FIRST), dispatched);
        pending.get(2).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, first.getNow(null));
    }

    @Test
    void acknowledgesThe2xxRangeIncludingNoContent() {
        for (int status : new int[]{200, 204, 299}) {
            var result = queue.enqueue(FIRST);
            queue.tick();
            pending.get(pending.size() - 1).complete(response(status, Map.of()));
            assertEquals(Boolean.TRUE, result.getNow(null), "status " + status);
        }
        assertTrue(errors.isEmpty());
    }

    @Test
    void redirectsFailWithoutFollowingTheirLocationOrHoldingUpTheQueue() {
        var found = queue.enqueue(FIRST);
        var temporaryRedirect = queue.enqueue(SECOND);
        var next = queue.enqueue(FIRST);
        var redirect = Map.of("Location", List.of("https://redirect.invalid/"));

        queue.tick();
        pending.get(0).complete(response(302, redirect));
        assertEquals(Boolean.FALSE, found.getNow(null));
        queue.tick();
        pending.get(1).complete(response(307, redirect));
        assertEquals(Boolean.FALSE, temporaryRedirect.getNow(null));

        queue.tick();
        pending.get(2).complete(response(204, Map.of()));
        assertEquals(Boolean.TRUE, next.getNow(null));
        queue.tick();
        assertEquals(List.of(FIRST, SECOND, FIRST), dispatched);
        assertEquals(2, errors.size());
    }

    @Test
    void redirectDiagnosticsIncludeOnlyTheStatus() {
        var redirected = response(307, Map.of("Location", List.of("https://redirect.invalid/")));
        assertEquals("Encountered status code 307 while sending a Discord webhook alert.",
                DiscordManager.describeWebhookHttpFailure(redirected));
    }

    @Test
    void preservesHttpFailureAndTreatsAMissingResponseAsFailureNotSuccess() {
        var first = queue.enqueue(FIRST);
        var second = queue.enqueue(SECOND);
        queue.tick();
        pending.get(0).complete(response(400, Map.of()));
        assertEquals(Boolean.FALSE, first.getNow(null));

        queue.tick();
        pending.get(1).complete(null);
        assertEquals(Boolean.FALSE, second.getNow(null));
        assertEquals(2, errors.size());
    }

    private CompletableFuture<HttpResponse<String>> dispatch(HttpRequest request) {
        dispatched.add(request);
        CompletableFuture<HttpResponse<String>> flight = new CompletableFuture<>();
        pending.add(flight);
        return flight;
    }

    private static HttpRequest request(String id) {
        return HttpRequest.newBuilder(URI.create("https://webhook.invalid/" + id)).build();
    }

    private static HttpResponse<String> response(int status, Map<String, List<String>> headers) {
        return new SyntheticResponse(status, HttpHeaders.of(headers, (name, value) -> true));
    }

    private record SyntheticResponse(int statusCode, HttpHeaders headers) implements HttpResponse<String> {
        @Override public HttpRequest request() { return FIRST; }
        @Override public Optional<HttpResponse<String>> previousResponse() { return Optional.empty(); }
        @Override public String body() { return ""; }
        @Override public Optional<SSLSession> sslSession() { return Optional.empty(); }
        @Override public URI uri() { return FIRST.uri(); }
        @Override public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
    }
}
