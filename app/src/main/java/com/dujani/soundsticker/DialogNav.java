package com.dujani.soundsticker;

import android.app.Activity;
import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Pila de retroceso para los diálogos/menús de la app.
 *
 * Antes, abrir un submenú cerraba el menú anterior y «CANCELAR» (o Atrás)
 * devolvía directamente a la interfaz principal, perdiendo el camino.
 * Ahora cada diálogo mostrado se apila sobre el anterior: CANCELAR, CERRAR,
 * la «×», tocar fuera y el botón Atrás del sistema retroceden UNA ventana,
 * reabriendo la anterior tal como estaba, paso a paso hasta el menú
 * principal. Solo cuando la pila queda vacía se llega a la interfaz
 * principal.
 *
 * Un diálogo cerrado por una acción (enviar, aplicar…) no resucita: si el
 * siguiente diálogo se abre mucho después, la pila vieja se descarta.
 */
public final class DialogNav {

    /** Ventana para considerar que un diálogo nuevo es hijo del anterior. */
    private static final long VENTANA_HIJO_MS = 1500L;

    private static final Map<Activity, Deque<Dialog>> PILAS = new WeakHashMap<>();
    private static final Map<Dialog, Long> CERRADO_EN = new WeakHashMap<>();
    private static final Map<Dialog, Runnable> AL_VOLVER = new WeakHashMap<>();

    private DialogNav() {
    }

    private static Deque<Dialog> pila(Activity activity) {
        Deque<Dialog> pila = PILAS.get(activity);
        if (pila == null) {
            pila = new ArrayDeque<>();
            PILAS.put(activity, pila);
        }
        return pila;
    }

    /**
     * Prepara un diálogo antes de mostrarlo: Atrás/tocar fuera retroceden
     * una ventana y los botones CANCELAR/CERRAR/× del contenido hacen lo
     * mismo en vez de cerrar todo hasta la interfaz principal.
     */
    public static void preparar(Activity activity, Dialog dialog, View content) {
        if (activity == null || dialog == null) return;
        dialog.setOnCancelListener(d -> atras(activity, dialog));
        if (content != null) cablearBotonesAtras(activity, dialog, content);
    }

    /** Registra el diálogo ya visible en la pila de su actividad. */
    public static void mostrado(Activity activity, Dialog dialog) {
        if (activity == null || dialog == null) return;
        Deque<Dialog> pila = pila(activity);
        pila.remove(dialog);
        long ahora = System.currentTimeMillis();
        // Descarta padres viejos cerrados por una acción hace rato: un menú
        // abierto minutos después no debe «volver» a una ventana muerta.
        while (!pila.isEmpty()) {
            Dialog padre = pila.peek();
            if (padre.isShowing()) break;
            Long cerrado = CERRADO_EN.get(padre);
            // Sin marca de cierre el detach aún no llegó: se acaba de
            // cerrar para abrir este hijo, así que es padre legítimo.
            if (cerrado == null || ahora - cerrado <= VENTANA_HIJO_MS) break;
            pila.pop();
        }
        pila.push(dialog);
        View decor = dialog.getWindow() != null
                ? dialog.getWindow().getDecorView() : null;
        if (decor != null && decor.getTag() == null) {
            decor.setTag(Boolean.TRUE);
            decor.addOnAttachStateChangeListener(
                    new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(View v) {
                        }

                        @Override
                        public void onViewDetachedFromWindow(View v) {
                            CERRADO_EN.put(dialog, System.currentTimeMillis());
                        }
                    });
        }
    }

    /**
     * Acción que se ejecuta cuando se vuelve a este diálogo desde un hijo
     * (p. ej. repintar una lista cuyos valores cambiaron en el submenú).
     */
    public static void alVolver(Dialog dialog, Runnable accion) {
        if (dialog != null && accion != null) AL_VOLVER.put(dialog, accion);
    }

    /** Retrocede una ventana: cierra este diálogo y reabre el anterior. */
    public static void atras(Activity activity, Dialog dialog) {
        if (activity == null || dialog == null) return;
        Deque<Dialog> pila = pila(activity);
        pila.remove(dialog);
        try {
            dialog.dismiss();
        } catch (RuntimeException ignored) {
        }
        Dialog padre = pila.peek();
        if (padre == null) return;
        if (activity.isFinishing() || activity.isDestroyed()) {
            pila.clear();
            return;
        }
        try {
            if (!padre.isShowing()) padre.show();
        } catch (RuntimeException ignored) {
            pila.remove(padre);
            return;
        }
        Runnable refresco = AL_VOLVER.get(padre);
        if (refresco != null) {
            try {
                refresco.run();
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Cierra toda la pila de diálogos de la actividad (salida completa). */
    public static void cerrarTodo(Activity activity) {
        if (activity == null) return;
        Deque<Dialog> pila = PILAS.remove(activity);
        if (pila == null) return;
        for (Dialog dialog : pila) {
            try {
                dialog.dismiss();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private static void cablearBotonesAtras(Activity activity, Dialog dialog,
                                            View view) {
        if (view instanceof TextView) {
            CharSequence texto = ((TextView) view).getText();
            if (texto != null) {
                String limpio = texto.toString().trim();
                if (limpio.equals("CANCELAR") || limpio.equals("CERRAR")
                        || limpio.equals("×")) {
                    view.setOnClickListener(v -> atras(activity, dialog));
                    return;
                }
            }
        }
        if (view instanceof ViewGroup) {
            ViewGroup grupo = (ViewGroup) view;
            for (int i = 0; i < grupo.getChildCount(); i++) {
                cablearBotonesAtras(activity, dialog, grupo.getChildAt(i));
            }
        }
    }
}
