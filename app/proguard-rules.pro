# Giữ lại các model/entity nếu dùng Gson hoặc Serialization
-keep class website.lamnd.docforgepdf.core.data.** { *; }

# Giữ lại thông tin debug dòng code để dễ đọc crash log
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# ONNX Runtime & OpenCV native bindings
-keep class ai.onnxruntime.** { *; }
-keep class org.opencv.** { *; }

# Bỏ qua cảnh báo thiếu class từ androidx.window (màn hình gập / sidecar)
-dontwarn androidx.window.extensions.**
-dontwarn androidx.window.sidecar.**

# Bỏ qua cảnh báo thiếu thư viện JPEG2000 tùy chọn của PDFBox-Android
-dontwarn com.gemalto.jp2.JP2Decoder
-dontwarn com.gemalto.jp2.JP2Encoder
