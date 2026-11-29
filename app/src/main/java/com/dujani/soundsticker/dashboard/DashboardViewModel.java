package com.dujani.soundsticker.dashboard;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ViewModel ligero (sin dependencia de lifecycle-compose) que coordina las
 * consultas en segundo plano y entrega estados inmutables a la UI.
 */
public final class DashboardViewModel {

    public interface Listener {
        void onState(DashboardState state);
    }

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean loading = new AtomicBoolean(false);
    private volatile Listener listener;

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isLoading() {
        return loading.get();
    }

    public void refresh(Context context) {
        if (context == null) return;
        if (!loading.compareAndSet(false, true)) return;
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            final DashboardState state = DashboardRepository.collect(app);
            main.post(() -> {
                loading.set(false);
                Listener target = listener;
                if (target != null) target.onState(state);
            });
        });
    }

    public void close() {
        listener = null;
        executor.shutdownNow();
    }
}
