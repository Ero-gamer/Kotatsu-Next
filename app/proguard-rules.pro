    -optimizationpasses 8
-dontobfuscate
-assumenosideeffects class kotlin.jvm.internal.Intrinsics {
	public static void checkExpressionValueIsNotNull(...);
	public static void checkNotNullExpressionValue(...);
	public static void checkReturnedValueIsNotNull(...);
	public static void checkFieldIsNotNull(...);
	public static void checkParameterIsNotNull(...);
	public static void checkNotNullParameter(...);
}

-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn com.google.j2objc.annotations.**
-dontwarn coil3.PlatformContext

-keep class org.koitharu.kotatsu.settings.NotificationSettingsLegacyFragment
-keep class org.koitharu.kotatsu.settings.about.changelog.ChangelogFragment

-keep class org.koitharu.kotatsu.core.exceptions.* { *; }
-keep class org.koitharu.kotatsu.core.prefs.ScreenshotsPolicy { *; }
-keep class org.koitharu.kotatsu.backups.ui.periodical.PeriodicalBackupSettingsFragment { *; }
-keep class org.jsoup.parser.Tag
# MMKV: native code registers/calls these by name (precaution; the AAR may also ship rules)
-keep class com.tencent.mmkv.** { *; }
-keep class org.jsoup.internal.StringUtil

# Preference screens are opened by the class name written in XML (android:fragment): nothing else references them
-keep class * extends androidx.fragment.app.Fragment { <init>(); }
# The crash dialog's sender is found through META-INF/services
-keep class org.koitharu.kotatsu.core.util.ClipboardReportSender* { *; }

-keep class org.acra.security.NoKeyStoreFactory { *; }
-keep class org.acra.config.DefaultRetryPolicy { *; }
-keep class org.acra.attachment.DefaultAttachmentProvider { *; }
-keep class org.acra.sender.JobSenderService

# Verbose/debug logging has no value in release builds; R8 drops the calls and their string building.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
