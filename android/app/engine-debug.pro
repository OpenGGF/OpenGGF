# Convert classfiles in one pass. Merging intermediate DEX loses record metadata.
-dontshrink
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
