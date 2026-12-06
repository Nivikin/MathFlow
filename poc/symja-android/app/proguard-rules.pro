# These exact missing types are optional desktop-only code paths (image export, management beans,
# compiler-model utilities and OSGi). The supported Android CAS path is exercised on-device.
-dontwarn edu.umd.cs.findbugs.annotations.NonNull
-dontwarn java.awt.Color
-dontwarn java.awt.Toolkit
-dontwarn java.awt.image.BufferedImage
-dontwarn java.awt.image.DataBuffer
-dontwarn java.awt.image.DataBufferByte
-dontwarn java.awt.image.RenderedImage
-dontwarn java.awt.image.WritableRaster
-dontwarn java.lang.management.ManagementFactory
-dontwarn java.lang.management.MemoryMXBean
-dontwarn java.lang.management.MemoryUsage
-dontwarn java.lang.management.ThreadMXBean
-dontwarn javax.annotation.concurrent.NotThreadSafe
-dontwarn javax.imageio.ImageIO
-dontwarn javax.lang.model.SourceVersion
-dontwarn javax.lang.model.element.Element
-dontwarn javax.lang.model.element.Modifier
-dontwarn javax.lang.model.type.TypeMirror
-dontwarn javax.lang.model.type.TypeVisitor
-dontwarn javax.lang.model.util.SimpleTypeVisitor8
-dontwarn org.osgi.framework.Bundle
-dontwarn org.osgi.framework.BundleContext
-dontwarn org.osgi.framework.FrameworkUtil
-dontwarn org.osgi.framework.ServiceReference
-dontwarn org.osgi.framework.wiring.BundleRevision
-keep class org.apfloat.internal.** { *; }
# Apfloat selects numeric builder implementations through Class.forName/property metadata.
# Kotlin Intrinsics is shared across the app and instrumentation class loaders. Keep its ABI stable
# so the AndroidX runner (outside the app's R8 program) can call its parameter-check methods.
-keep class kotlin.** { *; }
# The separately compiled instrumentation APK calls this typed adapter API by its Kotlin/JVM ABI.
-keep class com.mathflow.** { *; }
