# Keep Shizuku's reflection-accessed entry points.
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }

# LevelDB (org.iq80.leveldb) is driven through its public interfaces.
-keep class org.iq80.leveldb.** { *; }

# kotlinx.serialization generated serializers.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# core 模块是纯逻辑（NBT / LevelDB / 结构编辑）+ kotlinx.serialization 数据类。
# R8 会把 @Serializable 类的构造函数判定为"未使用"而移除，导致反序列化时
# NoSuchMethodError（启动加载 items.json 等即崩溃）。该模块混淆收益低、风险高，
# 因此整体保留，避免序列化器与数据类被破坏。
-keep class com.easynbt.core.** { *; }
-dontwarn com.easynbt.core.**
