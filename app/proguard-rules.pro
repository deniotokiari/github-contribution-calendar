# Crashlytics: readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable

# Strip debug logging in release builds.
-assumenosideeffects class android.util.Log {
    public static *** d(...);
}
