# Add project specific ProGuard rules here.
# By default, the flags in this file are appended to flags specified
# in Android SDK tools.

# Keep data classes for Room
-keep class com.music.noidea.data.local.entity.** { *; }
-keep class com.music.noidea.domain.model.** { *; }

# Keep ExoPlayer classes
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Hilt rules
-keep class dagger.hilt.** { *; }
-keep class javax.inject.** { *; }
-keep class * extends dagger.hilt.android.internal.managers.ViewComponentManager$FragmentContextWrapper { *; }
-keep,allowobfuscation,allowshrinking class com.music.noidea.di.** { *; }
-keep,allowobfuscation,allowshrinking class com.music.noidea.ReviveApplication { *; }
-keep,allowobfuscation,allowshrinking class com.music.noidea.MainActivity { *; }
-keep,allowobfuscation,allowshrinking class com.music.noidea.service.** { *; }
-keep,allowobfuscation,allowshrinking class com.music.noidea.data.repository.** { *; }
-keep,allowobfuscation,allowshrinking class com.music.noidea.data.datasource.** { *; }

# Keep Hilt generated classes
-keep class **_HiltComponents { *; }
-keep class **_HiltModules { *; }
-keep @dagger.hilt.android.lifecycle.HiltViewModel class * { *; }
-keep class * extends androidx.lifecycle.ViewModel { *; }

# Kotlin serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.music.noidea.presentation.navigation.**$$serializer { *; }
-keepclassmembers class com.music.noidea.presentation.navigation.** {
    *** Companion;
}
-keepclasseswithmembers class com.music.noidea.presentation.navigation.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Coil
-keep class coil.** { *; }
-keep interface coil.** { *; }
-keep class * extends coil.ImageLoader { *; }

# Palette
-keep class androidx.palette.** { *; }

# Keep all Compose related classes
-keep class androidx.compose.** { *; }
-dontwarn androidx.compose.**

# Room
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep all ViewModels
-keep class com.music.noidea.presentation.screen.**ViewModel { *; }
-keep class com.music.noidea.presentation.navigation.SharedMusicViewModel { *; }

# Crash log: keep readable file names, line numbers, and class/method names of the app's own code,
# so the error log shows e.g. "MusicService.kt : line 318" even in the minified release build.
-keepattributes SourceFile,LineNumberTable
-keepnames class com.music.noidea.** { *; }
