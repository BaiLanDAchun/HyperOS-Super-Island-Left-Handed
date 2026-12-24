# LSPosed loads this class by name from META-INF/xposed/java_init.list.
-keep class com.bailan.islandright.xposed.IslandRightModule { *; }

# Xposed API/service classes are accessed through the LSPosed framework and
# library entry points.
-keep class io.github.libxposed.** { *; }
-dontwarn io.github.libxposed.**

# Keep the manifest components' names stable for the system settings entry.
-keep class com.bailan.islandright.MainActivity { *; }
-keep class com.bailan.islandright.IslandRightApp { *; }
