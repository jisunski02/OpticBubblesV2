@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dev.jaysonguillen.opticbubbles.network

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSMutableDictionary
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Secrets go in the iOS Keychain, available after the first unlock and never copied to another device or a backup. Each secret is one
 * "generic password" item named by the key.
 */
class KeychainSecretStorage(private val service: String = "dev.jaysonguillen.opticbubbles") : SecretStorage {
    override fun get(key: String): String? = memScoped {
        val query = dictionary(
            kSecClass to kSecClassGenericPassword, kSecAttrService to service, kSecAttrAccount to key,
            kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne,
        )
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        CFRelease(query)
        if (status != errSecSuccess) return null
        val data = CFBridgingRelease(result.value) as? NSData ?: return null
        NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
    }

    override fun put(key: String, value: String) {
        remove(key)
        val data = NSString.create(string = value).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val item = dictionary(
            kSecClass to kSecClassGenericPassword, kSecAttrService to service, kSecAttrAccount to key,
            kSecValueData to data, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        )
        val status = SecItemAdd(item, null)
        CFRelease(item)
        check(status == errSecSuccess) { "The Keychain refused to keep the secret (status $status)." }
    }

    override fun remove(key: String) {
        val query = dictionary(kSecClass to kSecClassGenericPassword, kSecAttrService to service, kSecAttrAccount to key)
        SecItemDelete(query)
        CFRelease(query)
    }

    /** A Core Foundation dictionary from pairs of keys and values (Core Foundation constants, Strings and NSData all bridge). */
    private fun dictionary(vararg pairs: Pair<Any?, Any?>): CFDictionaryRef? {
        val dictionary = NSMutableDictionary()
        for ((key, value) in pairs) {
            dictionary.setObject(bridged(value), forKey = bridged(key) as platform.Foundation.NSCopyingProtocol)
        }
        return CFBridgingRetain(dictionary)?.reinterpret()
    }

    /** Core Foundation constants are not ours to release, so each is retained first and the bridge's release balances it. */
    private fun bridged(value: Any?): Any? = when (value) {
        is kotlinx.cinterop.CPointer<*> -> CFBridgingRelease(CFRetain(value))
        else -> value
    }
}
