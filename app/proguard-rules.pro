-keepattributes *Annotation*,Signature,InnerClasses,EnclosingMethod
# Serialization supplies its own consumer rules. Kotpass and its Java XML bridge
# are called directly, so R8 can safely shrink and rename them.
# Bouncy Castle's provider loads algorithms by class name; retain those classes.
-keep class org.bouncycastle.** { *; }
-dontwarn org.bouncycastle.**
