# Keep line numbers for crash diagnostics
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Shizuku API & UserService (instantiated reflectively inside privileged shell process)
-keep class rikka.shizuku.** { *; }
-keep class com.example.shizuku.ShizukuShellService { *; }
-keep class com.example.IShellService { *; }
-keep class com.example.IShellService$Stub { *; }
-keep class com.example.IShellService$Stub$Proxy { *; }
-keep class com.example.shizuku.ShizukuWireCodec { *; }
