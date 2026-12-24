# Kotlinx serialization models in :core:model are serialized by name.
-keepclassmembers class app.openpay.wallet.model.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,allowobfuscation,allowshrinking class kotlinx.serialization.** *
-dontwarn org.bouncycastle.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
