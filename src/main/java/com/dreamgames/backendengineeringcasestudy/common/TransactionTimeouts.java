package com.dreamgames.backendengineeringcasestudy.common;

public final class TransactionTimeouts {

    // results become final only after the grace period outlasts this
    public static final int WRITE_SECONDS = 10;

    private TransactionTimeouts() {}
}
