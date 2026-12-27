package com.aboff.core.event;

/**
 * Published inside the transaction that ends one or all sign-ins of a user: they signed out, or the
 * account was banned or deleted or got another role. Other sign-ins of theirs may still be valid.
 *
 * @param userId the user
 */
public record UserSignedOut(Long userId) {
}
