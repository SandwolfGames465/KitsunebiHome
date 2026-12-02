package com.android.cts.kitsunebihome;

import java.io.Closeable;

/** A transport object is not operation readiness or completed setup. */
interface BackendOperationConnection extends Closeable {
    BackendOperations.Reply execute(BackendOperations.Request request);
    @Override void close();
}
