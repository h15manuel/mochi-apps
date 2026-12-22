package com.mochi.player;

import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import androidx.media3.common.C;
import androidx.media3.common.Player;

/** Celular: los botones de los audífonos, el reloj y la ventana flotante manejan el video. */
final class Sesion extends MediaSession.Callback {
    private final PlayerActivity a;
    private final MediaSession s;
    private String puesto;

    Sesion(PlayerActivity a) {
        this.a = a;
        s = new MediaSession(a, "MochiPlayer");
        s.setCallback(this, a.h);
    }

    void actualizar() {
        if (a.player == null || a.url == null) { if (s.isActive()) s.setActive(false); puesto = null; return; }
        long dur = a.live ? -1 : a.player.getDuration();
        String k = a.title + "|" + dur;
        if (!k.equals(puesto)) {
            puesto = k;
            MediaMetadata.Builder m = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, a.title);
            if (dur > 0 && dur != C.TIME_UNSET) m.putLong(MediaMetadata.METADATA_KEY_DURATION, dur);
            s.setMetadata(m.build());
        }
        long ac = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE;
        if (!a.live) ac |= PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_FAST_FORWARD | PlaybackState.ACTION_REWIND;
        if (a.hayEnLista(1)) ac |= PlaybackState.ACTION_SKIP_TO_NEXT;
        if (a.hayEnLista(-1)) ac |= PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        int st = a.player.getPlaybackState() == Player.STATE_BUFFERING ? PlaybackState.STATE_BUFFERING : a.player.isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        s.setPlaybackState(new PlaybackState.Builder().setActions(ac).setState(st, a.player.getCurrentPosition(), a.player.isPlaying() ? a.player.getPlaybackParameters().speed : 0f).build());
        if (!s.isActive()) s.setActive(true);
    }

    @Override public void onPlay() { if (a.player != null && a.visible) { if (a.failed) a.retryNow(); else a.player.setPlayWhenReady(true); } }
    @Override public void onPause() { if (a.player != null) a.player.setPlayWhenReady(false); }
    @Override public void onStop() { onPause(); }
    @Override public void onSkipToNext() { if (a.player != null && a.visible && a.hayEnLista(1)) a.saltoLista(1); }
    @Override public void onSkipToPrevious() { if (a.player != null && a.visible && a.hayEnLista(-1)) a.saltoLista(-1); }
    @Override public void onFastForward() { a.seekBy(10000); }
    @Override public void onRewind() { a.seekBy(-10000); }
    @Override public void onSeekTo(long p) { if (a.player != null) a.player.seekTo(p); }

    void cerrar() { s.setActive(false); s.release(); }
}
