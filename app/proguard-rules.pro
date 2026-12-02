# kotlinx.serialization: mantém os serializers gerados das classes do backup.
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}

# SDK da Anthropic (gerar fichas com IA): os modelos são lidos e escritos pelo Jackson por reflexão.
-keep class com.anthropic.** { *; }
-keep class com.fasterxml.jackson.** { *; }
-keepattributes Signature, EnclosingMethod, *Annotation*
-dontwarn com.fasterxml.jackson.**
-dontwarn java.beans.**
-dontwarn org.w3c.dom.bootstrap.**
-dontwarn org.slf4j.**
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn org.jetbrains.annotations.**

# Partes do SDK que o app não usa (rastreamento OpenTelemetry e esquema por reflexão, que dependem de APIs Java
# ausentes no Android). Sugeridas pelo R8 em missing_rules.txt.
-dontwarn com.google.auto.value.AutoValue
-dontwarn java.lang.reflect.AnnotatedParameterizedType
-dontwarn java.lang.reflect.AnnotatedType
