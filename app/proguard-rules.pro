# jtokkit loads its vocabulary files from the jar at runtime.
-keep class com.knuddels.jtokkit.** { *; }
-dontwarn com.knuddels.jtokkit.**

# R8 full mode renames/removes more aggressively than the default; Credential Manager's
# sign-in result is type-checked by class name at runtime (GoogleIdTokenCredential.createFrom),
# which breaks under full mode unless these stay intact.
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }
-dontwarn androidx.credentials.**

# Pro licensing: no reflection here (plain SharedPreferences + java.security), so no -keep
# is needed for License.kt / ProLimits.kt — listed for anyone reading this file later.
