# Project-specific ProGuard/R8 rules.
# Media3's DefaultMediaSourceFactory loads HLS/DASH source factories via reflection.
-keep class androidx.media3.exoplayer.hls.HlsMediaSource$Factory { *; }
-keep class androidx.media3.exoplayer.dash.DashMediaSource$Factory { *; }

# Nama class exception server ditampilkan di UI dan Logcat; jangan sampai diobfuscate R8.
-keepnames class com.example.iptvplayer.ServerException
-keepnames class com.example.iptvplayer.ServerUnauthorizedException
