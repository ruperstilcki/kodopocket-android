# App-specific R8 rules. kotlinx.serialization and AndroidX ship their own.

# ML Kit lists its parts in the manifest (MlKitComponentDiscoveryService) and creates them by
# reflection. R8 full mode keeps a class named in a rule, but not its constructor; without this the
# scanner crashes in release builds only.
-keep class * implements com.google.firebase.components.ComponentRegistrar { public <init>(); }
