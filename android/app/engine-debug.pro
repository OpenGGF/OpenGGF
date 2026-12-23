# Retain the whole engine, including reflection-visible members. Shrink the verifier
# and Vorbis libraries to drop the LDAP provider and unused URL readers.
-keep class !org.bouncycastle.**,!de.jarnbjo.**,** { *; }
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
