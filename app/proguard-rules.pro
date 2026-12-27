# Sonora Audio — ProGuard/R8 rules.
#
# NOTE (honest build status): the delivered APK is built with the
# manual pipeline (aapt2 + kotlinc + d8, debug signer) and R8 is NOT
# run, so these rules are not exercised by the shipped build. They are
# kept ready and correct for a future Gradle release build
# (sonora-audio-android, GitHub Actions route) and document what must
# survive shrinking if minification is ever enabled.

# --- Media3 / ExoPlayer ---
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# --- JSON DTO mapping (org.json, reflection-free but keep DTO users) ---
-keep class com.sonora.audio.data.DtoMappers { *; }
-keep class com.sonora.audio.data.BackupLogic { *; }
-keep class org.json.** { *; }

# --- OkHttp / Okio ---
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
-dontwarn okhttp3.**
-dontwarn okio.**

# --- App model + persistence layer (hand-written SQLite, no Room) ---
-keep class com.sonora.audio.data.** { *; }
-keep class com.sonora.audio.remote.** { *; }
-keep class com.sonora.audio.player.** { *; }

# --- Playback service entry points ---
-keep class com.sonora.audio.player.PlaybackService { *; }
-keep class com.sonora.audio.MainActivity { *; }
