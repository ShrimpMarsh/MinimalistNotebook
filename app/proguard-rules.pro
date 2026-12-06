# ============================================================
# ProGuard / R8 保留规则 — MinimalistNotebook
# ============================================================

# ---- Gson 必备 ----
# 保留泛型签名（Gson 反序列化 List<T> 等需要）
-keepattributes Signature
-keepattributes *Annotation*
-keepattributes EnclosingMethod
-keepattributes InnerClasses

# 防止 Gson 内部类被混淆
-keep class com.google.gson.** { *; }
-keep class com.google.gson.reflect.TypeToken { *; }
-keep class * extends com.google.gson.reflect.TypeToken

# ---- 网络请求相关 Data Class ----
# 保留所有被 Gson 序列化/反序列化的数据类（包括嵌套类）
-keep class com.example.minimalistnotebook.data.remote.** {
    <fields>;
    <init>(...);
}

# ---- Room ----
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }

# ---- Retrofit ----
# (未使用 Retrofit，保留规则已移除)

# ---- ViewModel ----
-keep class com.example.minimalistnotebook.ui.WordViewModel { *; }

# ---- ML Kit ----
-keep class com.google.mlkit.** { *; }

# ---- DataStore ----
-dontwarn androidx.datastore.**

# ---- Kotlin Coroutines ----
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}

# ---- 移除 Log 输出（release 用，可选） ----
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}