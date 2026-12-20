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

# Android Credential Manager's Play services provider is discovered at runtime.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
