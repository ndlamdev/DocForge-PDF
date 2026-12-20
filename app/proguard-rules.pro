# Giữ lại các model/entity nếu dùng Gson hoặc Serialization
-keep class website.lamnd.docforgepdf.core.data.** { *; }

# Giữ lại thông tin debug dòng code để dễ đọc crash log
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
