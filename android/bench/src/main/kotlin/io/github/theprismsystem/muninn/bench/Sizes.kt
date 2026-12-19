package io.github.theprismsystem.muninn.bench

private const val MB_SHIFT = 20
private const val GB_SHIFT = 30
private const val GB = 1L shl GB_SHIFT

/** A size limit as people write it: whole gigabytes when it is some, else megabytes. */
internal fun limitText(bytes: Long): String =
    if (bytes >= GB && bytes % GB == 0L) "${bytes shr GB_SHIFT} GB" else "${bytes shr MB_SHIFT} MB"

internal fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
