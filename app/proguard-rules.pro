# The app is open source, so obfuscation hides nothing; it only makes crash reports from release
# builds unreadable. Shrinking and optimization still happen, which is where the size savings are.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
