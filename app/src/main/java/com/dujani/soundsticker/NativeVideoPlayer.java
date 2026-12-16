/*
 * Laboratorio de Stickers (SoundStickerStudio)
 * Copyright (c) 2026 Dujani. Todos los derechos reservados.
 *
 * Sin licencia de uso, copia, modificación ni redistribución sin el
 * permiso previo y por escrito de su autor. Véase el archivo LICENSE.
 */

package com.dujani.soundsticker;

import android.content.Context;
import android.net.Uri;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.common.util.UnstableApi;
import androidx.annotation.OptIn;

/**
 * Reproductor nativo basado en ExoPlayer/Media3.
 *
 * Usa un TextureView propio en lugar de VideoView para poder reproducir
 * contenedores y códecs que el reproductor del sistema no abre (MKV, WebM,
 * VP9, AV1, HEVC, audio AAC/Opus/Vorbis, etc.) siempre que el teléfono
 * tenga el decodificador disponible.
 */
public class NativeVideoPlayer extends FrameLayout {

    public interface Listener {
        void onPrepared(int width, int height);

        void onCompletion();

        void onError(String message);
    }

    private final ExoPlayer player;
    private final SurfaceView surfaceView;
    private Listener listener;
    private Uri currentUri;
    private boolean prepared;
    private boolean preparedNotified;
    private boolean necesitaRepreparar;
    private boolean pendingPlay;
    private long pendingSeekMs = -1;
    private int videoWidth;
    private int videoHeight;
    /** Rotación que el decodificador no aplicó (23): 0/90/180/270. */
    private int rotacionSinAplicar;

    @OptIn(markerClass = UnstableApi.class)
    public NativeVideoPlayer(Context context) {
        super(context);
        surfaceView = new SurfaceView(context);
        addView(surfaceView, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        player = new ExoPlayer.Builder(context).build();
        // La vista previa del fragmento debe mostrar el instante exacto
        // elegido al arrastrar INICIO/FIN, no solo el fotograma clave
        // cercano; el controlador limita la frecuencia de búsqueda.
        player.setSeekParameters(SeekParameters.EXACT);
        surfaceView.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
                attachSurface(holder);
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format,
                                       int width, int height) {
                attachSurface(holder);
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                try {
                    player.clearVideoSurface();
                } catch (RuntimeException ignored) {
                }
            }
        });

        player.addListener(new Player.Listener() {
            @Override
            public void onVideoSizeChanged(VideoSize size) {
                rotacionSinAplicar = ((size.unappliedRotationDegrees % 360)
                        + 360) % 360;
                // Con 90/270 el tamaño visible es el intercambiado: la
                // caja de ENTREGA debe ser vertical, no apaisada.
                if (rotacionSinAplicar == 90 || rotacionSinAplicar == 270) {
                    videoWidth = size.height;
                    videoHeight = size.width;
                } else {
                    videoWidth = size.width;
                    videoHeight = size.height;
                }
                aplicarRotacionSuperficie();
                notifyPreparedIfPossible();
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    prepared = true;
                    if (pendingSeekMs >= 0) {
                        player.seekTo(pendingSeekMs);
                        pendingSeekMs = -1;
                    }
                    if (pendingPlay) {
                        pendingPlay = false;
                        player.play();
                    }
                    notifyPreparedIfPossible();
                } else if (state == Player.STATE_ENDED) {
                    if (listener != null) listener.onCompletion();
                }
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                prepared = false;
                // Tras un error ExoPlayer no reanuda con play(): hay que
                // volver a preparar el mismo medio en el próximo start().
                necesitaRepreparar = true;
                pendingPlay = false;
                if (listener != null) listener.onError(error.getErrorCodeName());
            }
        });
    }

    /**
     * Gira la superficie cuando el decodificador no aplicó la rotación
     * del contenedor (vídeos verticales con rotación 90°): sin esto se
     * veían girados y con la proporción cambiada en ENTREGA.
     */
    private void aplicarRotacionSuperficie() {
        surfaceView.setRotation(rotacionSinAplicar);
        requestLayout();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top,
                            int right, int bottom) {
        int ancho = right - left;
        int alto = bottom - top;
        if (rotacionSinAplicar == 90 || rotacionSinAplicar == 270) {
            // La superficie se mide intercambiada y se centra; al
            // girarla 90° ocupa exactamente la caja visible.
            int x = (ancho - alto) / 2;
            int y = (alto - ancho) / 2;
            surfaceView.layout(x, y, x + alto, y + ancho);
        } else {
            surfaceView.layout(0, 0, ancho, alto);
        }
    }

    private void attachSurface(SurfaceHolder holder) {
        try {
            player.setVideoSurface(holder.getSurface());
        } catch (RuntimeException ignored) {
        }
    }

    private void notifyPreparedIfPossible() {
        if (!prepared || preparedNotified || listener == null) return;
        // Si aún no hay tamaño de vídeo, esperamos un instante; si es solo
        // audio, se avisa igualmente con tamaño 0.
        if (videoWidth <= 0 && player.getPlaybackState() == Player.STATE_READY
                && player.getCurrentTracks().isEmpty()) {
            preparedNotified = true;
            listener.onPrepared(0, 0);
            return;
        }
        if (videoWidth > 0 && videoHeight > 0) {
            preparedNotified = true;
            listener.onPrepared(videoWidth, videoHeight);
        }
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public void setVideoURI(Uri uri) {
        currentUri = uri;
        necesitaRepreparar = false;
        prepared = false;
        preparedNotified = false;
        pendingPlay = false;
        pendingSeekMs = -1;
        videoWidth = 0;
        videoHeight = 0;
        rotacionSinAplicar = 0;
        aplicarRotacionSuperficie();
        if (uri == null) {
            player.stop();
            player.clearMediaItems();
            return;
        }
        player.setMediaItem(MediaItem.fromUri(uri));
        player.prepare();
    }

    /** Volumen 0..1 (vista previa muda de FOTOGRAMAS). */
    public void setVolume(float volume) {
        try {
            player.setVolume(Math.max(0f, Math.min(1f, volume)));
        } catch (RuntimeException ignored) {
        }
    }

    public void start() {
        if (necesitaRepreparar && currentUri != null) {
            // Re-preparar tras error: mismo URI, seek pendiente conservado
            // y reproducción al quedar listo. Sin esto REPRODUCIR quedaba
            // pegado en PAUSA sin reproducir.
            necesitaRepreparar = false;
            prepared = false;
            preparedNotified = false;
            pendingPlay = true;
            player.setMediaItem(MediaItem.fromUri(currentUri));
            player.prepare();
            return;
        }
        if (!prepared) {
            pendingPlay = true;
            return;
        }
        player.play();
    }

    public void pause() {
        pendingPlay = false;
        player.pause();
    }

    public void stopPlayback() {
        necesitaRepreparar = false;
        pendingPlay = false;
        pendingSeekMs = -1;
        prepared = false;
        preparedNotified = false;
        currentUri = null;
        player.stop();
        player.clearMediaItems();
    }

    public void seekTo(int positionMs) {
        if (!prepared) {
            pendingSeekMs = Math.max(0, positionMs);
            return;
        }
        player.seekTo(Math.max(0, positionMs));
    }

    public int getCurrentPosition() {
        long position = player.getCurrentPosition();
        if (position < 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, position);
    }

    public int getDuration() {
        long duration = player.getDuration();
        if (duration <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, duration);
    }

    public boolean isPlaying() {
        return player.isPlaying();
    }

    public int getVideoWidth() {
        return videoWidth;
    }

    public int getVideoHeight() {
        return videoHeight;
    }

    public Uri getCurrentUri() {
        return currentUri;
    }

    public boolean isPrepared() {
        return prepared;
    }

    @Override
    protected void onDetachedFromWindow() {
        // Android 17: sin vista en pantalla no debe seguir sonando
        // audio en segundo plano (la superficie ya se limpia al
        // destruirse, pero ExoPlayer seguía reproduciendo el audio).
        pause();
        super.onDetachedFromWindow();
    }

    public void release() {
        try {
            player.release();
        } catch (RuntimeException ignored) {
        }
    }
}
