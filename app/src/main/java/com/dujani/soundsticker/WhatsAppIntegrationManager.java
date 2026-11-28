package com.dujani.soundsticker;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Parcelable;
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

    /** Comparte con cualquier app, sin limitar el paquete a WhatsApp. */
    public static void shareAny(Activity activity, Intent intent, String title) {
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            Intent chooser = Intent.createChooser(intent, title);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "No hay ninguna app para compartir",
                    Toast.LENGTH_LONG).show();
        }
    }

    public static void shareZipAny(Activity activity, java.io.File zip) {
        if (zip == null || !zip.isFile()) return;
        Uri uri = StickerPackShare.uriFor(zip);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, zip.getName());
        intent.setClipData(ClipData.newRawUri(zip.getName(), uri));
        shareAny(activity, intent, "Compartir ZIP de stickers");
    }

    public static void shareStkAny(Activity activity, java.io.File stk) {
        if (stk == null || !stk.isFile()) return;
        Uri uri = StickerPackShare.uriFor(stk);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, stk.getName());
        intent.setClipData(ClipData.newRawUri(stk.getName(), uri));
        shareAny(activity, intent, "Compartir .stk de stickers");
    }

    public static void shareWebpsAny(Activity activity, StickerPackBuilder.Pack pack,
                                     List<StickerPackBuilder.StickerFile> stickers) {
        if (stickers == null || stickers.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (StickerPackBuilder.StickerFile sticker : stickers) {
            uris.add(StickerPackShare.stickerUris(pack, sticker));
        }
        Intent intent = new Intent(uris.size() == 1
                ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType("image/webp");
        if (uris.size() == 1) intent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        else intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        ClipData clip = null;
        for (Uri uri : uris) {
            if (clip == null) clip = ClipData.newRawUri(pack.name, uri);
            else clip.addItem(new ClipData.Item(uri));
        }
        if (clip != null) intent.setClipData(clip);
        shareAny(activity, intent, "Compartir stickers WebP");
    }

    public static void share(Activity activity, Intent intent, String title) {
        String pkg = packageName(activity);
        if (pkg != null) intent.setPackage(pkg);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        grantUris(activity, intent, pkg);
        try {
            Intent chooser = Intent.createChooser(intent, title);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            activity.startActivity(chooser);
        } catch (ActivityNotFoundException e) {
            try {
                intent.setPackage(null);
                String type = intent.getType();
                intent.setType(type != null && type.startsWith("image/")
                        ? "image/*" : "*/*");
                grantUris(activity, intent, null);
                Intent chooser = Intent.createChooser(intent, title);
                chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                activity.startActivity(chooser);
            } catch (ActivityNotFoundException noApps) {
                Toast.makeText(activity, "No hay ninguna app para compartir",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    private static void grantUris(Activity activity, Intent intent, String pkg) {
        List<Uri> uris = new ArrayList<>();
        Parcelable single = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (single instanceof Uri) uris.add((Uri) single);
        ArrayList<Parcelable> multiple = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        if (multiple != null) {
            for (Parcelable parcelable : multiple) {
                if (parcelable instanceof Uri) uris.add((Uri) parcelable);
            }
        }
        ClipData clip = intent.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri uri = clip.getItemAt(i).getUri();
                if (uri != null) uris.add(uri);
            }
        }
        if (pkg == null || uris.isEmpty()) return;
        for (Uri uri : uris) {
            try {
                activity.grantUriPermission(pkg, uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
        }
    }

    public static void shareOneWebp(Activity activity, StickerPackBuilder.Pack pack,
                                    StickerPackBuilder.StickerFile sticker) {
        Uri uri = StickerPackShare.stickerUris(pack, sticker);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("image/webp");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, sticker.fileName);
        intent.setClipData(ClipData.newRawUri(pack.name, uri));
        share(activity, intent, "Enviar sticker WebP");
    }

    public static void shareWebps(Activity activity, StickerPackBuilder.Pack pack,
                                  List<StickerPackBuilder.StickerFile> stickers) {
        List<Uri> uris = new ArrayList<>();
        for (StickerPackBuilder.StickerFile sticker : stickers) {
            uris.add(StickerPackShare.stickerUris(pack, sticker));
        }
        Intent intent = new Intent(uris.size() == 1
                ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType("image/webp");
        if (uris.size() == 1) {
            intent.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(uris));
        }
        ClipData clip = null;
        for (Uri uri : uris) {
            if (clip == null) clip = ClipData.newRawUri(pack.name, uri);
            else clip.addItem(new ClipData.Item(uri));
        }
        if (clip != null) intent.setClipData(clip);
        share(activity, intent, "Enviar stickers WebP seleccionados");
    }

    public static void shareAllWebps(Activity activity, StickerPackBuilder.Pack pack) {
        List<Uri> uris = StickerPackShare.stickerUris(pack);
        Intent intent = new Intent(uris.size() == 1
                ? Intent.ACTION_SEND : Intent.ACTION_SEND_MULTIPLE);
        intent.setType("image/webp");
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
            intent.setType("application/octet-stream");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.putExtra(Intent.EXTRA_TITLE, file.getName());
            intent.setClipData(ClipData.newRawUri(pack.name, uri));
            share(activity, intent, "Enviar pack de stickers");
        } catch (Exception e) {
            Toast.makeText(activity, "No se pudo crear el pack: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    public static void shareStk(Activity activity, java.io.File stk) {
        if (stk == null || !stk.isFile()) {
            Toast.makeText(activity, "No se pudo crear el archivo .stk", Toast.LENGTH_LONG).show();
            return;
        }
        Uri uri = StickerPackShare.uriFor(stk);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/octet-stream");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, stk.getName());
        intent.putExtra(Intent.EXTRA_SUBJECT, stk.getName());
        intent.setClipData(ClipData.newRawUri(stk.getName(), uri));
        share(activity, intent, "Enviar .stk de stickers");
    }

    public static void shareSoundFiles(Activity activity, MediaItem item) {
        if (item == null || item.file == null || item.audioFile == null) return;
        Uri webp = StickerPackShare.uriFor(item.file);
        Uri ogg = StickerPackShare.uriFor(item.audioFile);
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType("*/*");
        ArrayList<Uri> uris = new ArrayList<>();
        uris.add(webp);
        uris.add(ogg);
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        ClipData clip = ClipData.newRawUri(item.name, webp);
        clip.addItem(new ClipData.Item(ogg));
        intent.setClipData(clip);
        share(activity, intent, "Enviar WebP + Ogg");
    }

    public static void shareZip(Activity activity, java.io.File zip) {
        if (zip == null || !zip.isFile()) {
            Toast.makeText(activity, "No se pudo crear el ZIP", Toast.LENGTH_LONG).show();
            return;
        }
        Uri uri = StickerPackShare.uriFor(zip);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, zip.getName());
        intent.putExtra(Intent.EXTRA_SUBJECT, zip.getName());
        intent.setClipData(ClipData.newRawUri(zip.getName(), uri));
        share(activity, intent, "Enviar ZIP de stickers");
    }

    public static void shareVideo(Activity activity, MediaItem item) {
        if (item == null || item.file == null || !item.file.isFile()) {
            Toast.makeText(activity, "El vídeo no existe", Toast.LENGTH_LONG).show();
            return;
        }
        Uri uri = StickerPackShare.uriFor(item.file);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("video/mp4");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.putExtra(Intent.EXTRA_TITLE, item.name);
        intent.setClipData(ClipData.newRawUri(item.name, uri));
        share(activity, intent, "Enviar vídeo con audio");
    }

    public static void openWhatsApp(Activity activity) {
        String pkg = packageName(activity);
        if (pkg == null) {
            Toast.makeText(activity, "WhatsApp no está instalado", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = activity.getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent != null) activity.startActivity(intent);
    }

    public static void shareText(Activity activity, String text, String title) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        share(activity, intent, title);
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
