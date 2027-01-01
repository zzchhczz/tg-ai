# TDLib JNI looks up TdApi classes and fields by name — never strip or rename them.
-keep class org.drinkless.tdlib.** { *; }
-keepclassmembers class org.drinkless.tdlib.** { *; }
-dontwarn org.drinkless.tdlib.**

# ZXing core is used only to render the login QR bitmap.
-dontwarn com.google.zxing.**
