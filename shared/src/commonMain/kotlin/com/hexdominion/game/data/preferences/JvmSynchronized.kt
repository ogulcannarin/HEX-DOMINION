@file:OptIn(ExperimentalMultiplatform::class)

package com.hexdominion.game.data.preferences

/** JVM-synchronized on Android. On iOS it is a no-op: NSUserDefaults and atomic file writes are thread-safe on their own. */
@OptionalExpectation
@Target(AnnotationTarget.FUNCTION)
expect annotation class JvmSynchronized()
