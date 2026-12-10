# Keep Android entry point & Kotlin serialization / JSON runtime metadata
-keep class com.mgss.haunteddorm.MainActivity { *; }
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
