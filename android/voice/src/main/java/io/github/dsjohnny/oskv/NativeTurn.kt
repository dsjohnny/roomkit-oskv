package io.github.dsjohnny.oskv

/** OSKV's Rust GestureTurn. A zero turn invalidates the previous session. */
internal object NativeTurn {
    init { System.loadLibrary("oskv_turn") }

    external fun begin(turn: Long)
    external fun claim(turn: Long, request: Long, observed: Long, current: Long): Boolean
}
