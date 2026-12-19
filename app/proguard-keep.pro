
# ML Kit (call translator) finds its components by reflection: keep their no-arg constructors,
# or R8 full mode removes them and the translator never starts.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }
