/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.editcopy

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import me.zhanghai.android.files.app.application
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream

enum class PdfProtection {
    NONE,
    /** It cannot be opened without a password. */
    PASSWORD,
    /** It opens for anyone, but only the owner may do everything with it. */
    RESTRICTED,
    /** Encrypted, with neither a password to open it nor any restriction. */
    ENCRYPTED_OPEN
}

object PdfPasswords {
    /** [work] receives what does not fit into memory. */
    @Throws(IOException::class)
    fun inspect(source: File, work: File): PdfProtection =
        try {
            load(source, "", work).use {
                when {
                    !it.isEncrypted -> PdfProtection.NONE
                    it.currentAccessPermission.isOwnerPermission -> PdfProtection.ENCRYPTED_OPEN
                    else -> PdfProtection.RESTRICTED
                }
            }
        } catch (e: InvalidPasswordException) {
            PdfProtection.PASSWORD
        }

    /**
     * Writes a copy of [source], which has no protection, that needs [password] to be opened.
     *
     * @throws IllegalArgumentException when PDF does not allow a character of the password.
     */
    @Throws(IOException::class)
    fun protect(
        source: File,
        password: String,
        target: File,
        work: File,
        checkCancelled: () -> Unit
    ) {
        load(source, "", work).use { document ->
            val policy = StandardProtectionPolicy(password, password, AccessPermission())
            policy.setEncryptionKeyLength(256)
            policy.setPreferAES(true)
            document.protect(policy)
            document.saveTo(target, checkCancelled)
        }
    }

    /**
     * Writes a copy of [source] without protection.
     *
     * @return false when [isOwnerRequired] and [password] is not the owner's.
     * @throws InvalidPasswordException when [password] is wrong.
     */
    @Throws(IOException::class)
    fun unlock(
        source: File,
        password: String,
        isOwnerRequired: Boolean,
        target: File,
        work: File,
        checkCancelled: () -> Unit
    ): Boolean =
        load(source, password, work).use { document ->
            if (isOwnerRequired && !document.currentAccessPermission.isOwnerPermission) {
                return@use false
            }
            document.setAllSecurityToBeRemoved(true)
            document.saveTo(target, checkCancelled)
            true
        }

    private fun load(file: File, password: String, work: File): PDDocument {
        PDFBoxResourceLoader.init(application)
        return PDDocument.load(
            file, password, MemoryUsageSetting.setupTempFileOnly().setTempDir(work)
        )
    }

    private fun PDDocument.saveTo(target: File, checkCancelled: () -> Unit) {
        target.outputStream().buffered().use {
            checkCancelled()
            save(CancellableOutputStream(it, checkCancelled))
        }
    }

    private class CancellableOutputStream(
        stream: OutputStream,
        private val checkCancelled: () -> Unit
    ) : FilterOutputStream(stream) {
        override fun write(b: Int) {
            checkCancelled()
            out.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            checkCancelled()
            out.write(b, off, len)
        }
    }
}
