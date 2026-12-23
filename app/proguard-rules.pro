# Keep Room entities and converters if minification is enabled in release builds.
-keepclassmembers class * extends androidx.room.RoomDatabase {
    <methods>;
}
-keep @androidx.room.Entity class *
