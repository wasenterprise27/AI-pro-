# Release ProGuard / R8 Keep Rules for AI pro 001 (com.aistudio.contentgenai.vyrkzp)

-keepattributes SourceFile,LineNumberTable,*Annotation*,Signature,InnerClasses,EnclosingMethod
-renamesourcefileattribute SourceFile

# Kotlin & Serialization / Moshi Models
-keepclassmembers class * {
    @com.squareup.moshi.Json *;
}
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep class com.example.data.models.** { *; }
-keep class com.example.data.remote.** { *; }
-keep class com.example.monetization.** { *; }

# Room Entities & DAOs
-keep class com.example.data.local.** { *; }

# Google Play Billing Library
-keep class com.android.billingclient.api.** { *; }

# Google AdMob / Mobile Ads
-keep class com.google.android.gms.ads.** { *; }

# Credential Manager & Google Sign-In
-keep class androidx.credentials.** { *; }
-keep class com.google.android.libraries.identity.googleid.** { *; }

# Android Auto / Car App Library
-keep class com.example.MyCarAppService { *; }
-keep class com.example.MyCarAppSession { *; }
-keep class com.example.MyCarAppScreen { *; }
-keepclassmembers class com.example.BuildConfig {
    public static final *;
}
