# R8 (release). Compose, ML Kit, CameraX e kotlinx-serialization trazem
# consumer rules próprias; aqui só o específico deste app.

# Stack traces legíveis em relato de erro do operador.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# DTOs de rede/update via kotlinx-serialization (reflection mínima).
-keepclassmembers class com.example.network.** { *; }
-keepclassmembers class com.example.update.** { *; }
-keep class kotlinx.serialization.** { *; }

# Receiver do PackageInstaller é referenciado pelo manifesto.
-keep class com.example.update.UpdateInstallReceiver { *; }

# Sem @JavascriptInterface: nada do WebView precisa ser preservado.

# OkHttp referencia provedores TLS opcionais (Conscrypt/OpenJSSE/BouncyCastle)
# que não vêm no APK; sem dontwarn o R8 reprova o release (missing_rules.txt).
-dontwarn org.bouncycastle.jsse.BCSSLParameters
-dontwarn org.bouncycastle.jsse.BCSSLSocket
-dontwarn org.bouncycastle.jsse.provider.BouncyCastleJsseProvider
-dontwarn org.conscrypt.Conscrypt$Version
-dontwarn org.conscrypt.Conscrypt
-dontwarn org.conscrypt.ConscryptHostnameVerifier
-dontwarn org.openjsse.javax.net.ssl.SSLParameters
-dontwarn org.openjsse.javax.net.ssl.SSLSocket
-dontwarn org.openjsse.net.ssl.OpenJSSE
