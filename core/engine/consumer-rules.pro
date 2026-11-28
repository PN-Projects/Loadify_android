# youtubedl-android (library README): the library resolves its own classes and its zip/commons
# helpers reflectively when extracting the embedded Python/FFmpeg payloads.
-keep class com.yausername.** { *; }
-keep class org.apache.commons.compress.archivers.zip.** { *; }

# jackson-databind is only used by the library's ObjectMapper field; its optional integrations
# (java.beans, JDK 7 nio/sql types, etc.) are absent on Android.
-dontwarn java.beans.**
-dontwarn java.nio.file.**
-dontwarn org.w3c.dom.bootstrap.**
-dontwarn com.fasterxml.jackson.databind.ext.**

# Apache Commons Compress (pulled in by youtubedl-android) references optional zstd and XZ codecs.
# youtubedl-android only extracts zip payloads, so those codecs are never loaded.
-dontwarn com.github.luben.zstd.**
-dontwarn org.tukaani.xz.**
