# Defensive ProGuard / R8 rules for JEqu release builds
-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod,SourceFile,LineNumberTable

# Kotlinx Serialization
-keepattributes RuntimeVisibleAnnotations,AnnotationDefault
-keepclassmembers class kotlinx.serialization.json.** { *; }
-keep,includedescriptorclasses class com.jequ.equaliser.audio.dsp.**$$serializer { *; }
-keepclassmembers class com.jequ.equaliser.audio.dsp.** { *; }
-keep,includedescriptorclasses class com.jequ.equaliser.data.repository.**$$serializer { *; }
-keepclassmembers class com.jequ.equaliser.data.repository.** { *; }
-keepclassmembers class com.jequ.equaliser.MainActivityKt$* { *; }

# Room entities, DAOs, and database
-keep class com.jequ.equaliser.data.database.** { *; }

# Foreground service, broadcast receivers, and system AudioEffect classes
-keep class com.jequ.equaliser.platform.service.** { *; }
-keep class android.media.audiofx.** { *; }

# Media3 ExoPlayer AudioProcessor
-keep class androidx.media3.** { *; }
