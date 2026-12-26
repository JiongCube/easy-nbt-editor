# Keep Shizuku's reflection-accessed entry points.
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }

# LevelDB (org.iq80.leveldb) is driven through its public interfaces.
-keep class org.iq80.leveldb.** { *; }

# kotlinx.serialization generated serializers.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers class com.easynbt.core.** {
    *** Companion;
}
-keepclasseswithmembers class com.easynbt.core.** {
    kotlinx.serialization.KSerializer serializer(...);
}
