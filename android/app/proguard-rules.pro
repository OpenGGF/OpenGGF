# Framework entry points and the GL driver installed by AndroidWindow.
-keep class com.openggf.android.** extends android.app.Activity { *; }
-keep class com.openggf.android.** extends android.app.Application { *; }
-keep class com.openggf.android.** extends android.view.View { *; }
-keep class com.openggf.android.AndroidGlDriver { *; }

# Providers listed in the packaged META-INF/services descriptors.
-keep class * implements com.openggf.level.resources.AuthoredLevelDecoder { public <init>(); }
-keep class com.fasterxml.jackson.core.JsonFactory { public <init>(); }
-keep class com.fasterxml.jackson.databind.ObjectMapper { public <init>(); }
-keep class com.fasterxml.jackson.dataformat.yaml.YAMLFactory { public <init>(); }
-keep class com.fasterxml.jackson.dataformat.yaml.YAMLMapper { public <init>(); }

# Bridges installed by the Android engine packager.
-keep class com.openggf.platform.android.AndroidCompat { *; }
-keep class com.openggf.game.session.EngineCallerInspectionBootstrap { *; }
-keep class com.openggf.util.EngineCallerAccess { *; }
-keep class com.openggf.platform.IndexedRecords { *; }
-keep class com.fasterxml.jackson.databind.jdk14.JDK14Util$RecordAccessor { *; }

# The engine checks managed caller frames and uses binary class names for rewind policy.
# Dead engine code can still be removed, while live frames preserve their declaring class.
-keep,allowshrinking class com.openggf.** { <methods>; }

# The registration publisher resolves this private constructor by its engine types.
-keepclassmembers class com.openggf.level.RegisteredLevelPlacements {
    private <init>(java.lang.String, java.lang.String, java.util.Map, java.util.function.Consumer, com.openggf.level.RegisteredLevelPlacements, com.openggf.level.objects.ObjectPlacementEncoding);
}

# Rewind reads native object fields and invokes recreation constructors reflectively.
-keepclassmembers class * extends com.openggf.level.objects.AbstractObjectInstance {
    <fields>;
    <init>(...);
}

# PackageRecords.java supplies META-INF/proguard/openggf-records.pro in the engine
# JAR. Its generated rules retain the names, accessors and constructors in the record index.
-keepattributes Signature,InnerClasses,EnclosingMethod,*Annotation*
# Jackson resolves generic collection shapes by reading TypeReference's superclass signature.
-keep,allowshrinking,allowobfuscation class com.fasterxml.jackson.core.type.TypeReference
-keep,allowshrinking,allowobfuscation class * extends com.fasterxml.jackson.core.type.TypeReference
-keep @interface com.fasterxml.jackson.annotation.** { *; }
-keep @interface com.fasterxml.jackson.databind.annotation.** { *; }
-keep @com.fasterxml.jackson.** class * { *; }
-keepclasseswithmembers,includedescriptorclasses class * {
    @com.fasterxml.jackson.** <fields>;
}
-keepclasseswithmembers,includedescriptorclasses class * {
    @com.fasterxml.jackson.** <methods>;
}
-keep class com.openggf.configuration.SonicConfiguration { *; }
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Missing optional desktop APIs in the shared engine and its dependencies.
-dontwarn org.lwjgl.**
-dontwarn java.awt.**
-dontwarn javax.swing.**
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
