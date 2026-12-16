/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Capacidades reales y estrategia de exportación. No declara que WhatsApp
 * acepte stickers sonoros nativos: no existe una API pública para eso.
 */
public final class WhatsAppCapabilities {

    public static final class Target {
        public final String packageName;
        public final String label;
        public final String versionName;
        public final long versionCode;
        public final boolean enabled;
        public final boolean webpImport;

        Target(String packageName, String label, String versionName, long versionCode,
               boolean enabled, boolean webpImport) {
            this.packageName = packageName;
            this.label = label;
            this.versionName = versionName;
            this.versionCode = versionCode;
            this.enabled = enabled;
            this.webpImport = webpImport;
        }
    }

    public final List<Target> targets = new ArrayList<>();
    public final boolean anyWebpImport;
    public final boolean anyInstalled;
    public final String summary;

    private WhatsAppCapabilities(List<Target> targets, boolean anyWebpImport,
                                 boolean anyInstalled, String summary) {
        this.targets.addAll(targets);
        this.anyWebpImport = anyWebpImport;
        this.anyInstalled = anyInstalled;
        this.summary = summary;
    }

    public static WhatsAppCapabilities detect(Context context) {
        List<Target> list = new ArrayList<>();
        PackageManager pm = context.getPackageManager();
        String[] packages = {"com.whatsapp", "com.whatsapp.w4b"};
        String[] labels = {"WhatsApp Messenger", "WhatsApp Business"};
        boolean anyImport = false;
        for (int i = 0; i < packages.length; i++) {
            try {
                PackageInfo info = pm.getPackageInfo(packages[i], 0);
                boolean enabled = info.applicationInfo != null && info.applicationInfo.enabled;
                boolean importOk = false;
                try {
                    Intent intent = new Intent(
                            "com.whatsapp.intent.action.ENABLE_STICKER_PACK");
                    intent.setPackage(packages[i]);
                    importOk = pm.queryIntentActivities(intent, 0).size() > 0;
                } catch (RuntimeException ignored) {
                }
                String label = labels[i];
                try {
                    if (info.applicationInfo != null) {
                        label = pm.getApplicationLabel(info.applicationInfo).toString();
                    }
                } catch (RuntimeException ignored) {
                }
                long code = info.getLongVersionCode();
                list.add(new Target(packages[i], label,
                        info.versionName == null ? "N/D" : info.versionName,
                        code, enabled, importOk));
                // Un WhatsApp deshabilitado no es «compatible».
                anyImport |= importOk && enabled;
            } catch (PackageManager.NameNotFoundException ignored) {
            } catch (RuntimeException ignored) {
            }
        }
        StringBuilder text = new StringBuilder();
        if (list.isEmpty()) {
            text.append("WhatsApp no instalado.");
        } else {
            for (Target target : list) {
                if (text.length() > 0) text.append(" · ");
                text.append(target.label).append(" ").append(target.versionName);
                if (!target.enabled) text.append(" (deshabilitado)");
            }
            text.append("\nPacks WebP: ").append(anyImport ? "compatible" : "no detectado");
            text.append("\nSticker sonoro nativo: sin API pública; no verificable desde la app.");
            text.append("\nMejor ruta: MP4 → creador de stickers de WhatsApp Android "
                    + "(Beta/cuenta habilitada) o compartir el MP4 como vídeo.");
        }
        return new WhatsAppCapabilities(list, anyImport, !list.isEmpty(), text.toString());
    }
}
