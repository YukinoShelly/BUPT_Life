package com.mokui.buplife.personal;

import android.app.Activity;
import android.content.Context;
import android.util.Log;

import java.time.LocalDate;

/** Public entry points from the original ledger, agenda and reminder screens. */
public final class PersonalCenter {
    private static final Object RECURRING_LOCK = new Object();
    private static LocalDate refreshedOn;

    private PersonalCenter() { }

    public static void openLedger(Activity host) {
        new LedgerPanel(host).show();
    }

    public static void openSport(Activity host) {
        new SportPanel(host).show();
    }

    public static void refreshPlans(Context context) {
        LocalDate now = LocalDate.now();
        synchronized (RECURRING_LOCK) {
            if (now.equals(refreshedOn)) return;
            try (ExpensePlanStore plans = new ExpensePlanStore(context.getApplicationContext())) {
                plans.refresh(now);
                refreshedOn = now;
            } catch (RuntimeException failure) {
                Log.w("BuptLife", "Could not update recurring expense reminders", failure);
            }
        }
    }
}
