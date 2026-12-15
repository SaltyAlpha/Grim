package ac.grim.grimac.manager;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

final class DiscordWebhookQueue {
    private static final long DEFAULT_RATE_LIMIT_DELAY_MS = 1000;

    private final ConcurrentLinkedQueue<PendingRequest> requests = new ConcurrentLinkedQueue<>();
    private final AtomicBoolean sending = new AtomicBoolean();
    private final Function<HttpRequest, CompletableFuture<HttpResponse<String>>> transport;
    private final LongSupplier clock;
    private final BiConsumer<HttpResponse<String>, Throwable> reportFailure;
    // Access only while owning sending.
    private long rateLimitedUntil;

    DiscordWebhookQueue(Function<HttpRequest, CompletableFuture<HttpResponse<String>>> transport, LongSupplier clock,
                        BiConsumer<HttpResponse<String>, Throwable> reportFailure) {
        this.transport = transport;
        this.clock = clock;
        this.reportFailure = reportFailure;
    }

    CompletableFuture<Boolean> enqueue(HttpRequest request) {
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        requests.add(new PendingRequest(request, result));
        return result;
    }

    void tick() {
        if (requests.isEmpty() || !sending.compareAndSet(false, true)) return;

        // Only select the head after taking ownership: a previous send may just have retired it.
        PendingRequest head = requests.peek();
        if (head == null || clock.getAsLong() < rateLimitedUntil) {
            sending.set(false);
            return;
        }

        CompletableFuture<HttpResponse<String>> flight;
        try {
            flight = Objects.requireNonNull(transport.apply(head.request()));
        } catch (RuntimeException failure) {
            complete(head, null, failure);
            return;
        }
        flight.whenComplete((response, failure) -> complete(head, response, failure));
    }

    private void complete(PendingRequest head, HttpResponse<String> response, Throwable failure) {
        if (failure == null && response != null && response.statusCode() == 429) {
            // Publish the backoff before making another scheduler tick eligible to send.
            rateLimitedUntil = retryAt(response);
            sending.set(false);
            return;
        }

        boolean successful = failure == null && response != null
                && response.statusCode() >= 200 && response.statusCode() < 300;
        requests.remove(head);
        sending.set(false);
        head.result().complete(successful);
        if (!successful) reportFailure.accept(response, failure);
    }

    private long retryAt(HttpResponse<String> response) {
        long now = clock.getAsLong();
        String resetHeader = response.headers().firstValue("X-RateLimit-Reset").orElse(null);
        if (resetHeader != null) {
            try {
                double resetMs = Double.parseDouble(resetHeader) * 1000.0;
                if (resetMs > now && resetMs < Long.MAX_VALUE) return (long) Math.ceil(resetMs);
            } catch (NumberFormatException ignored) {
                // A missing or malformed response header must not cause immediate retries.
            }
        }
        return now + DEFAULT_RATE_LIMIT_DELAY_MS;
    }

    private record PendingRequest(HttpRequest request, CompletableFuture<Boolean> result) {}
}
