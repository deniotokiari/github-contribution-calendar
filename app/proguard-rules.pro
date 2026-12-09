# Crashlytics: readable stack traces in crash reports.
-keepattributes SourceFile,LineNumberTable

# Strip debug logging in release builds.
-assumenosideeffects class android.util.Log {
    public static *** d(...);
}

# Glance saves the GlanceAppWidget class name (getCanonicalName) in its own DataStore, and
# GlanceAppWidgetManager.getGlanceIds(AppWidget::class.java) looks widgets up by that name.
# Without this rule R8 can give AppWidget a different short name in each release, so after an
# app update the lookup can miss the saved widgets until they get onUpdate again. The receiver
# keeps its name because the manifest names it.
-keepnames class * extends androidx.glance.appwidget.GlanceAppWidget
