package com.mokui.buplife.ledger.data;

import android.content.Context;
import java.time.LocalDate;

/** Compile-time surface of the original ledger store. */
public final class LedgerDb implements AutoCloseable {
    public LedgerDb(Context context) { }
    public native long totalBetween(LocalDate start, LocalDate endExclusive, EntryType type);
    public native void close();
}
