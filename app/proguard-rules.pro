# 1. Keep Shizuku Library Classes
-keep class rikka.shizuku.** { *; }
-keep interface rikka.shizuku.** { *; }

# 2. Keep UserService & its constructor (Prevent Reflection issues)
-keep class dedeadend.killmyapps.service.ShizukuUserService {
    public <init>();
    public *;
}

# 3. Keep AIDL Interface & Stub classes (Prevent Binder IPC Mismatch)
-keep interface dedeadend.killmyapps.IKillAppService { *; }
-keep class dedeadend.killmyapps.IKillAppService$* { *; }

# 4. Keep Room 3 database classes, generated implementation, DAO, and entity
-keep class * extends androidx.room3.RoomDatabase {
    <init>();
}
-keep class dedeadend.killmyapps.data.Database_Impl { *; }
-keep @androidx.room3.Entity class * { *; }
-keep @androidx.room3.Dao interface * { *; }
-keep @androidx.room3.Dao class * { *; }