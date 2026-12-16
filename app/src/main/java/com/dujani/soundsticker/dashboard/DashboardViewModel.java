/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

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
        try {
            executor.execute(() -> {
                DashboardState state;
                try {
                    state = DashboardRepository.collect(app);
                } catch (Throwable t) {
                    // 132: un fallo no deja `loading` pegado para siempre.
                    state = DashboardState.error(
                            "No se pudo leer la información: "
                                    + (t.getMessage() == null
                                            ? t.getClass().getSimpleName()
                                            : t.getMessage()));
                }
                final DashboardState resultado = state;
                main.post(() -> {
                    loading.set(false);
                    Listener target = listener;
                    if (target != null) target.onState(resultado);
                });
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            // Executor cerrado (pantalla cerrada): liberar y no fallar.
            loading.set(false);
        }
    }

    public void close() {
        listener = null;
        executor.shutdownNow();
    }
}
