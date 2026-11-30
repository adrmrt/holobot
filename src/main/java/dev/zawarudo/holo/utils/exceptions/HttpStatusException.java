package dev.zawarudo.holo.utils.exceptions;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;

/**
 * Generic HTTP exception.
 */
public final class HttpStatusException extends Exception {
    private final String url;
    private final int statusCode;
    private final String bodySnippet;
    private final Duration retryAfter;

    public HttpStatusException(@NotNull String url, int statusCode, @Nullable String bodySnippet) {
        this(url, statusCode, bodySnippet, null);
    }

    public HttpStatusException(@NotNull String url, int statusCode, @Nullable String bodySnippet, @Nullable Duration retryAfter) {
        super("HTTP " + statusCode + " for " + url + (bodySnippet == null || bodySnippet.isBlank() ? "" : " - " + bodySnippet));
        this.url = url;
        this.statusCode = statusCode;
        this.bodySnippet = bodySnippet;
        this.retryAfter = retryAfter;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public String getUrl() {
        return url;
    }

    public String getBodySnippet() {
        return bodySnippet;
    }

    /**
     * Returns how long the server asked to wait before the next request, or {@code null} without a {@code Retry-After} in seconds.
     */
    public @Nullable Duration getRetryAfter() {
        return retryAfter;
    }
}