package com.shekhar.ai.studio.exception;

import com.openai.errors.RateLimitException;

import java.util.Locale;

public final class AiProviderErrors {

    public static final String USAGE_LIMIT_MESSAGE =
            "Usage limit exceeded for the selected model. Check the provider account's credits or billing, or choose another model.";

    private AiProviderErrors() {
    }

    public static boolean isUsageLimitExceeded(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof RateLimitException) {
                return true;
            }

            String message = cause.getMessage();
            if (message != null) {
                String normalizedMessage = message.toLowerCase(Locale.ROOT);
                if (normalizedMessage.contains("429")
                        || normalizedMessage.contains("rate limit")
                        || normalizedMessage.contains("no credits remaining")
                        || normalizedMessage.contains("insufficient_quota")
                        || normalizedMessage.contains("quota exceeded")) {
                    return true;
                }
            }
        }
        return false;
    }
}
