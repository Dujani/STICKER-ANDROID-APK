package com.dujani.soundsticker;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/** Punto único de integración con WhatsApp / WhatsApp Business. */
public final class WhatsAppIntegrationManager {

    private WhatsAppIntegrationManager() {
    }

    public static String packageName(Context context) {
        if (context.getPackageManager().getLaunchIntentForPackage("com.whatsapp") != null) {
            return "com.whatsapp";
        }
        if (context.getPackageManager().getLaunchIntentForPackage("com.whatsapp.w4b") != null) {
            return "com.whatsapp.w4b";
        }
        return null;
    }

    public static void share(Activity activity, Intent intent, String title) {
        String pkg = packageName(activity);
        if (pkg != null) intent.setPackage(pkg);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(intent, title));
        } catch (ActivityNotFoundException e) {
            try {
                intent.setPackage(null);
                activity.startActivity(Intent.createChooser(intent, title));
            } catch (ActivityNotFoundException noApps) {
                Toast.makeText(activity, "No hay ninguna app para compartir",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    public static void shareOneWebp(Activity activity, StickerPackBuilder.Pack pack,
                                    StickerPackBuilder.StickerFile sticker) {
        Uri uri = StickerPackShare.stickerUris(pack, sticker);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.setClipData(ClipData.newRawUri(pack.name, uri));
        share(activity, intent, "Enviar sticker WebP");
    }

    public static void shareAllWebps(Activity activity, StickerPackBuilder.Pack pack) {
        List<Uri> uris = StickerPackShare.stickerUris(pack);
        Intent intent = new Intent(uris.size() == 1
                ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType("image/*");
        if (uris.size() == 1) {
            intent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM,
                    new ArrayList<>(uris));
        }
        ClipData clip = null;
        for (Uri uri : uris) {
            if (clip == null) clip = ClipData.newRawUri(pack.name, uri);
            else clip.addItem(new ClipData.Item(uri));
        }
        if (clip != null) intent.setClipData(clip);
        share(activity, intent, "Enviar stickers WebP");
    }

    public static void shareWastickers(Activity activity, StickerPackBuilder.Pack pack) {
        try {
            java.io.File file = StickerPackShare.write(activity, pack);
            Uri uri = StickerPackShare.uriFor(file);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(StickerPackShare.MIME);
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.setClipData(ClipData.newRawUri(pack.name, uri));
            share(activity, intent, "Enviar pack de stickers");
        } catch (Exception e) {
            Toast.makeText(activity, "No se pudo crear el pack: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    public static void addPackToWhatsApp(Activity activity, StickerPackBuilder.Pack pack) {
        String pkg = packageName(activity);
        if (pkg == null) {
            Toast.makeText(activity, "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent("com.whatsapp.intent.action.ENABLE_STICKER_PACK");
        intent.setPackage(pkg);
        intent.putExtra("sticker_pack_id", pack.id);
        intent.putExtra("sticker_pack_authority", StickerPackBuilder.AUTHORITY);
        intent.putExtra("sticker_pack_name", pack.name);
        if (activity instanceof MainActivity) {
            ((MainActivity) activity).pendingPackAnimated = pack.animated;
        }
        try {
            activity.startActivityForResult(intent, 2001);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "WhatsApp no acepta añadir packs en esta versión",
                    Toast.LENGTH_LONG).show();
        }
    }
}
