# libadb-android: Conscrypt 클래스와 메서드를 리플렉션으로 찾는다 (OpenSSLProvider, exportKeyingMaterial)
-keep class io.github.muntashirakon.** { *; }
-keep class org.conscrypt.** { *; }
-dontwarn org.conscrypt.**

# BouncyCastle: 알고리즘 구현을 이름으로 찾아 쓴다
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**

-dontwarn javax.naming.**

# Wearable Data Layer (블루투스로 시계 도우미 앱에 APK 보내기) 공개 API 보존
-keep class com.google.android.gms.wearable.** { *; }
-keep interface com.google.android.gms.wearable.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keep class com.google.android.gms.internal.wearable.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
