# Convert the engine classfiles in one pass and keep reflection-visible members.
# Retain the entire debug surface except the unused algorithms and JCA services
# of the lightweight Ed25519 library. The app never installs a global provider.
-keep class !org.bouncycastle.**,** { *; }
-dontoptimize
-dontobfuscate
-keepattributes *

# The shared JAR still contains desktop hosts and optional tools. The minimum-API
# portability check owns the inventory of their unresolved JDK references.
-dontwarn org.lwjgl.**
-dontwarn java.beans.**
-dontwarn java.lang.ProcessHandle**
-dontwarn java.lang.Thread$Builder$OfVirtual
-dontwarn java.lang.invoke.MethodHandleProxies
-dontwarn java.lang.management.**
-dontwarn java.net.UnixDomainSocketAddress
-dontwarn java.net.http.**
-dontwarn javax.naming.**
-dontwarn javax.sound.sampled.**
-dontwarn com.sun.management.ThreadMXBean

# Compile-time annotations in Jimfs and Guava. No runtime method references these types.
-dontwarn com.google.auto.service.AutoService
-dontwarn javax.annotation.ParametersAreNonnullByDefault
-dontwarn javax.lang.model.element.Modifier
