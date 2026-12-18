# MediaPipe ищет свои классы из машинного кода по именам (в т. ч. Guava, Flogger, protobuf):
# классы com.google.* не трогаем и ничего не переименовываем. Сжимается только остальное.
-keep class com.google.** { *; }
-keep interface com.google.** { *; }
-dontobfuscate
-dontwarn com.google.**
-dontwarn javax.annotation.**
-dontwarn javax.lang.model.**
-dontwarn autovalue.shaded.**
-dontwarn org.checkerframework.**
