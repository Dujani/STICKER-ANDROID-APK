/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.util.Log;

/**
 * Sólo para builds de depuración: permite probar la importación de un pack
 * desde Termux sin depender de la interfaz.
 *
 * adb shell am broadcast -a com.dujani.soundsticker.TEST_IMPORT \
 *     --es url https://.../pack.wastickers
 */
public class ImportTestReceiver extends BroadcastReceiver {

    public static final String PREFS = "import_test";
    private static final String TAG = "SoundStickerStudio";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!BuildConfig.DEBUG
                || (context.getApplicationInfo().flags
                        & ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            return;
        }
        String stkPack = intent.getStringExtra("stk_pack");
        if (stkPack != null && !stkPack.isEmpty()) {
            final PendingResult pendingStk = goAsync();
            new Thread(() -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, stkPack);
                    if (pack == null) throw new IllegalStateException("Pack no existe");
                    java.io.File stk = UniversalZip.writeStk(context, pack, null, null, null);
                    result(context, "STK " + stk.getAbsolutePath() + " bytes=" + stk.length());
                } catch (Exception e) {
                    result(context, "STK ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingStk.finish();
                }
            }, "stk-test").start();
            return;
        }
        String viewZip = intent.getStringExtra("view_zip");
        if (viewZip != null && !viewZip.isEmpty()) {
            try {
                java.io.File file = new java.io.File(viewZip);
                android.net.Uri uri = StickerPackShare.uriFor(context, file);
                android.content.Intent view = new android.content.Intent(
                        android.content.Intent.ACTION_VIEW);
                String viewType = intent.getStringExtra("view_type");
                view.setDataAndType(uri, viewType == null || viewType.isEmpty()
                        ? "application/octet-stream" : viewType);
                view.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                        | android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(view);
                result(context, "VIEW_ZIP " + uri);
            } catch (Exception e) {
                result(context, "VIEW_ZIP ERROR " + e.getClass().getSimpleName() + ": "
                        + (e.getMessage() == null ? "" : e.getMessage()));
            }
            return;
        }
        String unknownPath = intent.getStringExtra("unknown_path");
        if (unknownPath != null && !unknownPath.isEmpty()) {
            final PendingResult pendingUnknown = goAsync();
            new Thread(() -> {
                try {
                    MediaImporter.Result result = MediaImporter.importUnknown(
                            context, android.net.Uri.fromFile(new java.io.File(unknownPath)),
                            "prueba");
                    result(context, "UNKNOWN zip=" + (result.zip != null)
                            + " pack=" + (result.pack == null ? "none" : result.pack.id)
                            + " media=" + (result.media == null ? "none" : result.media.file));
                } catch (Exception e) {
                    result(context, "UNKNOWN ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingUnknown.finish();
                }
            }, "unknown-test").start();
            return;
        }
        String subsetPack = intent.getStringExtra("subset_pack");
        if (subsetPack != null && !subsetPack.isEmpty()) {
            final PendingResult pendingSubset = goAsync();
            new Thread(() -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, subsetPack);
                    if (pack == null || pack.stickers.isEmpty()) {
                        throw new IllegalStateException("Pack no existe");
                    }
                    String spec = intent.getStringExtra("subset_indices");
                    java.util.List<StickerPackBuilder.StickerFile> chosen = new java.util.ArrayList<>();
                    if (spec == null || spec.isEmpty()) {
                        chosen.add(pack.stickers.get(0));
                    } else {
                        for (String part : spec.split(",")) {
                            try {
                                int index = Integer.parseInt(part.trim());
                                if (index >= 0 && index < pack.stickers.size()) {
                                    chosen.add(pack.stickers.get(index));
                                }
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                    StickerPackBuilder.Pack subset = StickerPackBuilder.buildSubset(
                            context, pack, chosen);
                    PackValidator.Result validation = PackValidator.validate(context, subset);
                    result(context, "SUBSET " + subset.id + " stickers="
                            + subset.stickers.size() + " " + validation.ok + " "
                            + validation.message);
                } catch (Exception e) {
                    result(context, "SUBSET ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingSubset.finish();
                }
            }, "subset-test").start();
            return;
        }
        String soundZipPack = intent.getStringExtra("sound_zip");
        if (soundZipPack != null && !soundZipPack.isEmpty()) {
            final PendingResult pendingSound = goAsync();
            new Thread(() -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, soundZipPack);
                    if (pack == null || pack.stickers.isEmpty()) {
                        throw new IllegalStateException("Pack no existe");
                    }
                    String mediaPath = intent.getStringExtra("sound_media");
                    java.io.File media = mediaPath == null || mediaPath.isEmpty()
                            ? null : new java.io.File(mediaPath);
                    java.io.File ogg = new java.io.File(context.getCacheDir(),
                            "sound_test_" + System.currentTimeMillis() + ".ogg");
                    SoundStickerWriter.SoundSticker sound = null;
                    if (media != null && OpusEncoder.encode(media, ogg, 10_000_000L)
                            && OggOpusValidator.validar(ogg).valido) {
                        java.io.File webp = new java.io.File(
                                StickerPackBuilder.dir(context, pack.id),
                                pack.stickers.get(0).fileName);
                        sound = SoundStickerWriter.create(context, webp, ogg,
                                pack.id, pack.name, pack.publisher);
                    }
                    java.io.File zip = UniversalZip.write(context, pack, media,
                            media == null ? null : media.getName(), sound);
                    result(context, "SOUND ZIP " + zip.getAbsolutePath()
                            + " bytes=" + zip.length()
                            + " ogg=" + (sound == null ? "none" : sound.ogg.length())
                            + " sha=" + (sound == null ? "none" : sound.sha256));
                } catch (Exception e) {
                    result(context, "SOUND ZIP ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingSound.finish();
                }
            }, "sound-zip-test").start();
            return;
        }
        String opusInput = intent.getStringExtra("opus_input");
        if (opusInput != null && !opusInput.isEmpty()) {
            final PendingResult pendingOpus = goAsync();
            new Thread(() -> {
                try {
                    java.io.File input = new java.io.File(opusInput);
                    java.io.File output = new java.io.File(context.getFilesDir(),
                            "test_sound_" + System.currentTimeMillis() + ".ogg");
                    boolean ok = OpusEncoder.encode(input, output, 10_000_000L);
                    result(context, "OPUS " + ok + " " + output.getAbsolutePath()
                            + " bytes=" + output.length());
                } catch (Exception e) {
                    result(context, "OPUS ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingOpus.finish();
                }
            }, "opus-test").start();
            return;
        }
        String zipPack = intent.getStringExtra("zip_pack");
        if (zipPack != null && !zipPack.isEmpty()) {
            final PendingResult pendingZip = goAsync();
            new Thread(() -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, zipPack);
                    if (pack == null) throw new IllegalStateException("Pack no existe");
                    String mediaPath = intent.getStringExtra("zip_media");
                    java.io.File media = mediaPath == null || mediaPath.isEmpty()
                            ? null : new java.io.File(mediaPath);
                    java.io.File zip = UniversalZip.write(context, pack, media,
                            media == null ? null : media.getName());
                    result(context, "ZIP " + zip.getAbsolutePath() + " bytes=" + zip.length());
                } catch (Exception e) {
                    result(context, "ZIP ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingZip.finish();
                }
            }, "zip-test").start();
            return;
        }
        String zipPath = intent.getStringExtra("zip_path");
        if (zipPath != null && !zipPath.isEmpty()) {
            final PendingResult pendingImportZip = goAsync();
            new Thread(() -> {
                try {
                    UniversalZip.Content content = UniversalZip.read(
                            context, new java.io.File(zipPath), zipPath);
                    result(context, "ZIP READ pack="
                            + (content.pack == null ? "none" : content.pack.id
                            + " stickers=" + content.pack.stickers.size())
                            + " media=" + content.media.size());
                } catch (Exception e) {
                    result(context, "ZIP READ ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingImportZip.finish();
                }
            }, "zip-read-test").start();
            return;
        }
        String validatePack = intent.getStringExtra("validate_pack");
        if (validatePack != null && !validatePack.isEmpty()) {
            StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, validatePack);
            PackValidator.Result validation = PackValidator.validate(context, pack);
            result(context, (validation.ok ? "VALID " : "INVALID ") + validation.message);
            return;
        }
        String singlePack = intent.getStringExtra("single_pack");
        if (singlePack != null && !singlePack.isEmpty()) {
            final PendingResult pendingSingle = goAsync();
            new Thread(() -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, singlePack);
                    if (pack == null || pack.stickers.isEmpty()) {
                        throw new IllegalStateException("Pack no existe o vacío");
                    }
                    int index = Math.max(0, intent.getIntExtra("sticker_index", 0));
                    index = Math.min(index, pack.stickers.size() - 1);
                    StickerPackBuilder.Pack single = StickerPackBuilder.buildSingle(
                            context, pack, pack.stickers.get(index));
                    PackValidator.Result validation = PackValidator.validate(context, single);
                    result(context, "SINGLE " + single.id + " " + validation.ok + " "
                            + validation.message);
                } catch (Exception e) {
                    result(context, "SINGLE ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingSingle.finish();
                }
            }, "single-test").start();
            return;
        }
        String uploadPack = intent.getStringExtra("upload_pack");
        if (uploadPack != null && !uploadPack.isEmpty()) {
            final PendingResult pendingUpload = goAsync();
            new Thread(() -> {
                try {
                    StickerPackBuilder.Pack pack = StickerPackBuilder.load(context, uploadPack);
                    if (pack == null) throw new IllegalStateException("Pack no existe");
                    java.io.File file = StickerPackShare.write(context, pack);
                    String publicUrl = PackUploader.upload(file);
                    result(context, "UPLOAD " + publicUrl + " bytes=" + file.length()
                            + " link=" + PackUploader.appLink(publicUrl));
                } catch (Exception e) {
                    result(context, "UPLOAD ERROR " + e.getClass().getSimpleName() + ": "
                            + (e.getMessage() == null ? "" : e.getMessage()));
                } finally {
                    pendingUpload.finish();
                }
            }, "upload-test").start();
            return;
        }
        String url = intent.getStringExtra("url");
        if (url == null || url.isEmpty()) {
            result(context, "ERROR sin url");
            return;
        }
        final PendingResult pending = goAsync();
        new Thread(() -> {
            try {
                StickerPackBuilder.Pack pack = PackImporter.importFromUrl(context, url);
                result(context, "OK " + pack.id + " stickers=" + pack.stickers.size()
                        + " animated=" + pack.animated + " name=" + pack.name);
            } catch (Exception e) {
                Log.e(TAG, "import test error", e);
                result(context, "ERROR " + e.getClass().getSimpleName() + ": "
                        + (e.getMessage() == null ? "" : e.getMessage()));
            } finally {
                pending.finish();
            }
        }, "import-test").start();
    }

    private static void result(Context context, String value) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        // El resultado durable es el archivo de abajo, escrito y
        // sincronizado a disco; las preferencias quedan como espejo.
        prefs.edit().putString("result", value)
                .putLong("time", System.currentTimeMillis()).apply();
        try {
            java.io.FileOutputStream out = new java.io.FileOutputStream(
                    new java.io.File(context.getFilesDir(), "import_test.txt"));
            out.write(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            out.flush();
            out.getFD().sync();
            out.close();
        } catch (Exception ignored) {
        }
        Log.i(TAG, "import test: " + value);
    }
}
