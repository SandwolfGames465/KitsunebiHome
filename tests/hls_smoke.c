/* Host-only public HLS smoke test. This does not exercise Android surfaces or codecs. */
#include <vlc/vlc.h>
#include <stdio.h>
#include <time.h>
#include <pthread.h>
static pthread_mutex_t mutex = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t cond = PTHREAD_COND_INITIALIZER;
static int result;
static libvlc_media_t *media;
static libvlc_media_stats_t stats;
static void event(const libvlc_event_t *e, void *opaque) {
  (void) opaque;
  if (e->type == libvlc_MediaPlayerPlaying) fprintf(stderr, "Playing event received\n");
  int next = 0;
  if (e->type == libvlc_MediaPlayerEncounteredError) next = -1;
  else if (e->type == libvlc_MediaPlayerTimeChanged && libvlc_media_get_stats(media, &stats) && stats.i_decoded_video > 0) next = 1;
  if (next) { pthread_mutex_lock(&mutex); result = next; pthread_cond_signal(&cond); pthread_mutex_unlock(&mutex); }
}
int main(int argc, char **argv) {
  const char *args[] = {"--no-xlib", "--aout=dummy", "--vout=dummy", "--avcodec-hw=none", "--network-caching=1500", "--quiet"};
  libvlc_instance_t *vlc = libvlc_new(6, args);
  if (!vlc) return 3;
  media = libvlc_media_new_location(vlc, argc > 1 ? argv[1] : "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8");
  libvlc_media_add_option(media, ":network-caching=1500");
    char agent[256], refer[512];
  snprintf(agent, sizeof(agent), ":http-user-agent=%s", argc > 2 ? argv[2] : "KitsunebiHome/0.2");
  libvlc_media_add_option(media, agent);
  if (argc > 3) { snprintf(refer, sizeof(refer), ":http-referrer=%s", argv[3]); libvlc_media_add_option(media, refer); }
  libvlc_media_player_t *player = libvlc_media_player_new_from_media(media);
  libvlc_event_manager_t *events = libvlc_media_player_event_manager(player);
  libvlc_event_attach(events, libvlc_MediaPlayerPlaying, event, NULL);
  libvlc_event_attach(events, libvlc_MediaPlayerTimeChanged, event, NULL);
  libvlc_event_attach(events, libvlc_MediaPlayerEncounteredError, event, NULL);
  struct timespec deadline; clock_gettime(CLOCK_REALTIME, &deadline); deadline.tv_sec += 40;
  int start = libvlc_media_player_play(player);
  pthread_mutex_lock(&mutex);
  while (!result && start == 0) { if (pthread_cond_timedwait(&cond, &mutex, &deadline) != 0) break; }
  int ok = result == 1; pthread_mutex_unlock(&mutex);
  libvlc_media_player_stop(player);
  printf("VLC %s; start=%d; result=%s; decodedVideo=%d; displayedFrames=%d; readBytes=%d\n",
      libvlc_get_version(), start, ok ? "decoded" : result == -1 ? "error" : "timeout", stats.i_decoded_video, stats.i_displayed_pictures, stats.i_read_bytes);
  libvlc_media_player_release(player); libvlc_media_release(media); libvlc_release(vlc);
  return ok ? 0 : 1;
}
