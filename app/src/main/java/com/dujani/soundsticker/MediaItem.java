package com.dujani.soundsticker;

import java.io.File;

/** VÍDEO/audio importado desde un ZIP o desde un archivo compartido. */
public class MediaItem {
    public File file;
    public String name;
    public String mime;
    public long durationMs;
    public boolean hasAudio;
    public File audioFile;
    public boolean soundSticker;

    public MediaItem(File file, String name, String mime, long durationMs, boolean hasAudio) {
        this.file = file;
        this.name = name;
        this.mime = mime;
        this.durationMs = durationMs;
        this.hasAudio = hasAudio;
    }

    public MediaItem(File webp, File audio, String name, long durationMs) {
        this.file = webp;
        this.audioFile = audio;
        this.name = name;
        this.mime = "application/x-whatsapp-sound-sticker";
        this.durationMs = durationMs;
        this.hasAudio = true;
        this.soundSticker = true;
    }
}
