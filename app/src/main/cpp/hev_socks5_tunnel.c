// Wrapper simple para hev-socks5-tunnel
// Este archivo es solo para mostrar dónde iría el código.
// La verdadera implementación completa requiere descargar hev-socks5-tunnel.
#include <jni.h>
#include <string.h>

// Stub: la función real está en la librería hev-socks5-tunnel completa.
// En esta versión simplificada usamos VpnService sin tun2socks real.
JNIEXPORT jint JNICALL
Java_cu_todusvpn_Tun2SocksBridge_start(JNIEnv *env, jobject thiz, jstring config) {
    // Stub - no hace nada real
    return 0;
}

JNIEXPORT jint JNICALL
Java_cu_todusvpn_Tun2SocksBridge_stop(JNIEnv *env, jobject thiz) {
    // Stub - no hace nada real
    return 0;
}
