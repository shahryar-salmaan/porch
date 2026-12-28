# kotlinx.serialization keeps generated serializers for @Serializable classes.
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-keepclassmembers @kotlinx.serialization.Serializable class com.porch.app.** {
    *** Companion;
    *** INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.porch.app.**$$serializer { *; }
-keepclasseswithmembers class com.porch.app.** {
    kotlinx.serialization.KSerializer serializer(...);
}
# Ktor / OkHttp optional dependencies
-dontwarn org.slf4j.**
-dontwarn java.lang.management.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn io.ktor.**
# WebRTC (voice calls): its native part looks these up by name.
-keep class org.webrtc.** { *; }
# WebRTC's C++ side looks these up by name; without them the finished app closed at the start of every call (seen on the test phone, 26 Dec 2026)
-keep class org.jni_zero.** { *; }
-dontwarn org.jni_zero.**
-dontwarn org.webrtc.**

# Android Credential Manager's Play services provider is discovered at runtime.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
