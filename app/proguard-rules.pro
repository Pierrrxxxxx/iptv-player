# Project-specific ProGuard/R8 rules.
# Media3's DefaultMediaSourceFactory loads HLS/DASH source factories via reflection.
-keep class androidx.media3.exoplayer.hls.HlsMediaSource$Factory { *; }
-keep class androidx.media3.exoplayer.dash.DashMediaSource$Factory { *; }
