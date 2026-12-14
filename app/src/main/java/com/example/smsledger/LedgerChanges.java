package com.example.smsledger;

import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

final class LedgerChanges {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Runnable> listeners = new ArrayList<>();

    static void addListener(Runnable listener) {
        listeners.add(listener);
    }

    static void removeListener(Runnable listener) {
        listeners.remove(listener);
    }

    static void notifyChanged() {
        MAIN.post(() -> {
            for (Runnable listener : new ArrayList<>(listeners)) listener.run();
        });
    }

    private LedgerChanges() {}
}
