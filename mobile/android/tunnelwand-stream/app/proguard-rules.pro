# R8 rules for the TunnelWand release build.
# Libraries ship their own consumer rules; this file covers the gaps they
# leave in our code. Each rule fixes a failure seen in a minified build.
# scripts/check_r8_release.py checks the R8 output against these rules and
# CI runs it. See docs/reference/android.md, "Release build (R8)".

# 1. Keep every @Serializable class in our code, in any package (names may
# be obfuscated); the library rules then keep its Companion and serializer().
# Retrofit reads a suspend method's response type from its generic signature.
# When the app ignored a response (AuthApi.renameDevice, RecoveryApi.approve)
# R8 removed the DTO, the type became Object and the call failed before
# reaching the desktop.
-keep,allowobfuscation @kotlinx.serialization.Serializable class com.tunnelwand.**

# 2. Navigation looks up a route's serializer by reflection: INSTANCE and
# serializer() for objects. The library keeps them only if code reads
# INSTANCE, so routes used only as composable<ServerOptionsRoute>() lost them
# and the app crashed on launch ("Serializer for class ... is not found").
# Rule 1 makes the library rules keep them too; this rule says it directly.
-keepclassmembers @kotlinx.serialization.Serializable class com.tunnelwand.** {
    public static ** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# 3. Retrofit builds service interfaces with a Proxy, and its own rule keeps
# an interface only while one of its methods is called. MediaApi is injected
# but never called, so R8 assumed no instance could exist and
# retrofit.create(MediaApi::class.java) threw ClassCastException on Home.
# Matching the retrofit2.http annotations covers interfaces in any package.
-keepclasseswithmembers,allowobfuscation interface * {
    @retrofit2.http.* <methods>;
}
