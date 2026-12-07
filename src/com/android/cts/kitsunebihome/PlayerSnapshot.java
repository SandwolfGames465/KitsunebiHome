package com.android.cts.kitsunebihome;

import org.videolan.libvlc.MediaPlayer;
import org.videolan.libvlc.interfaces.IMedia;

/** Detached native snapshot. Constructed only on the VLC worker, published only on main. */
final class PlayerSnapshot {
  boolean playing, seekable, displayed, hasVideo, rotated;
  long time, length, read = -1, demux = -1, statsAt = -1;
  float position = -1;
  int audio = -1, video = -1, spu = -1;
  IMedia.Track[] tracks;
  IMedia.VideoTrack cachedVideo;
  CaptionController.Track[] captions = new CaptionController.Track[0];
  String title = "", artist = "", album = "", art = "", diagnostics = "";
  static PlayerSnapshot read(MediaPlayer p) {
    PlayerSnapshot o = new PlayerSnapshot(); IMedia m = null;
    try {
      o.playing = p.isPlaying(); o.time = p.getTime(); o.position = p.getPosition();
      o.length = p.getLength(); o.seekable = p.isSeekable();
      o.audio = p.getAudioTrack(); o.video = p.getVideoTrack(); o.spu = p.getSpuTrack();
      MediaPlayer.TrackDescription[] cc = p.getSpuTracks();
      o.captions = new CaptionController.Track[cc == null ? 0 : cc.length];
      for (int i = 0; i < o.captions.length; i++) o.captions[i] = new CaptionController.Track(cc[i].id, cc[i].name);
      IMedia.VideoTrack v = p.getCurrentVideoTrack(); o.cachedVideo = v;
      o.rotated = v != null && v.orientation >= IMedia.VideoTrack.Orientation.LeftTop;
      m = p.getMedia();
      if (m != null) {
        o.tracks = FormatMetadata.freshTracks(m);
        if (o.audio != p.getAudioTrack()) o.audio = -1;
        if (o.video != p.getVideoTrack()) o.video = -1;
        if (o.tracks != null) for (IMedia.Track t : o.tracks) if (t instanceof IMedia.VideoTrack) o.hasVideo = true;
        IMedia.Stats st = m.getStats();
        long statsAt = android.os.SystemClock.elapsedRealtime();
        if (st != null) {
          o.statsAt = statsAt;
          o.displayed = st.displayedPictures > 0;
          o.read = LiveBufferCounters.unsigned(st.readBytes); o.demux = LiveBufferCounters.unsigned(st.demuxReadBytes);
          o.diagnostics = "Read " + st.readBytes + " bytes, video decoded " + st.decodedVideo + ", displayed " + st.displayedPictures + ", lost " + st.lostPictures + ", audio decoded " + st.decodedAudio;
        }
        o.title = MusicChannel.clean(m.getMeta(IMedia.Meta.Title)); o.artist = MusicChannel.clean(m.getMeta(IMedia.Meta.Artist));
        o.album = MusicChannel.clean(m.getMeta(IMedia.Meta.Album)); o.art = MusicChannel.clean(m.getMeta(IMedia.Meta.ArtworkURL));
      }
    } catch (RuntimeException ignored) { } finally { if (m != null) m.release(); }
    return o;
  }
}
