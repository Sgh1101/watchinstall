# Wear Data Layer 와 Compose 는 consumer rules 를 제공한다.
# 여기서는 설치 세션 관련 클래스가 이름 변경되지 않도록 유지한다.
-keep class com.sgh1101.watchinstall.wear.InstallStatusReceiver { *; }
-keep class com.sgh1101.watchinstall.wear.InstallListenerService { *; }
-keep class com.sgh1101.watchinstall.wear.WearMainActivity { *; }
-dontwarn com.google.android.gms.**

# Wearable Data Layer 공개 API 는 이름이 바뀌면 안 된다 (R8 이 내부 클래스까지 난독화하는 것을 막는다)
-keep class com.google.android.gms.wearable.** { *; }
-keep interface com.google.android.gms.wearable.** { *; }
-keep class com.google.android.gms.tasks.** { *; }
-keep class com.google.android.gms.common.api.** { *; }
-keep class com.google.android.gms.internal.wearable.** { *; }
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
