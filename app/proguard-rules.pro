# AstraNG 混淆规则
-keep class wrok.astra.vpn.core.V2RayBridge { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
-dontwarn org.json.**
