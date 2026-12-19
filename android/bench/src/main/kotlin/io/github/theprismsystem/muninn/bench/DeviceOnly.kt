package io.github.theprismsystem.muninn.bench

/**
 * Marks a thin adapter over Android APIs that only runs on a device. Kover leaves these
 * classes out of coverage, so one must hold no logic beyond calling the platform; anything
 * that decides goes in a tested class.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class DeviceOnly
