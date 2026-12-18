# ML Kit finds these classes by name and calls their empty constructor. Its own rules predate
# R8's strict mode, which no longer keeps constructors unless told to.
-keep class * implements com.google.firebase.components.ComponentRegistrar { <init>(); }

# Glance tells widgets apart by class. Without this R8 merges the two into one, and an update
# draws the small widget in place of the medium one.
-keep class * extends androidx.glance.appwidget.GlanceAppWidget
