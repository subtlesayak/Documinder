package org.documinder.android.security

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants

internal class MemoryDescriptor(private val context: Context) {
    fun open(bytes: ByteArray): ParcelFileDescriptor = try {
        context.getSystemService(StorageManager::class.java).openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            object : ProxyFileDescriptorCallback() {
                override fun onGetSize(): Long = bytes.size.toLong()

                override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                    if (offset < 0) throw ErrnoException("read", OsConstants.EINVAL)
                    if (offset >= bytes.size) return 0
                    val take = minOf(size, bytes.size - offset.toInt())
                    bytes.copyInto(data, endIndex = offset.toInt() + take, startIndex = offset.toInt())
                    return take
                }

                override fun onRelease() { bytes.fill(0) }
            },
            handler
        )
    } catch (error: Exception) {
        bytes.fill(0)
        throw error
    }

    private companion object {
        val handler: Handler by lazy {
            Handler(HandlerThread("vault-file-reader").apply { start() }.looper)
        }
    }
}
