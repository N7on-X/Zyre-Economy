package io.github.n7onx.astereconomy;

import java.util.UUID;

/** One player's money and points. All access goes through {@link Accounts}, which does the locking. */
final class Account {
    final UUID id;
    String name;
    double balance;
    long points;
    boolean payments = true;

    Account(UUID id) {
        this.id = id;
    }
}
