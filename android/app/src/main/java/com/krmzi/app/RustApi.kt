package com.krmzi.app

/**
 * JNI bridge to libotium_core.so.
 * Package and object name must remain `com.krmzi.app.RustApi` to match the compiled JNI symbols.
 */
object RustApi {
    init {
        System.loadLibrary("otium_core")
    }

    external fun request(url: String): String
    external fun open(url: String, range: String): String
    external fun read(handle: Long, size: Int): ByteArray
    external fun close(handle: Long)
    external fun trimMemory()
    external fun clearMemoryCache()
}
