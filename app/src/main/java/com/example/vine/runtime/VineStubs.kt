package com.example.vine.runtime

/** Gives every screen of a clone its own placeholder activity inside the clone's process. */
object VineStubs {
    const val OPAQUE = 24
    const val TRANSLUCENT = 4

    /** [exact] is false for the shared overflow stub, where screen matching must not be used. */
    class Stub(val name: String, val exact: Boolean)

    private const val PREFIX = "com.example.vine.VineStub"
    private val byClass = HashMap<String, String>()

    /** Records the stub a screen really opened in (the launcher, or one restored by Android). */
    @Synchronized
    fun remember(cls: String, stub: String) {
        if (!stub.endsWith("_X") && stub !in byClass.values) byClass.putIfAbsent(cls, stub)
    }

    @Synchronized
    fun pick(slot: Int, cls: String, translucent: Boolean): Stub {
        byClass[cls]?.let { return Stub(it, true) }
        val tag = if (translucent) "T" else ""
        val count = if (translucent) TRANSLUCENT else OPAQUE
        val free = (0 until count).map { "$PREFIX${slot}_$tag$it" }.firstOrNull { it !in byClass.values }
            ?: return Stub("$PREFIX${slot}_X", false)
        byClass[cls] = free
        return Stub(free, true)
    }
}
