# AstraNG 混淆规则
-keep class com.astrang.app.core.V2RayBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn org.json.**
